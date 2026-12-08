package app.claudewebview.locked;

import android.app.UiAutomation;
import android.content.res.Resources;
import android.os.ParcelFileDescriptor;
import android.util.DisplayMetrics;
import android.util.Log;
import android.webkit.WebView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import app.claudewebview.locked.web.PageDiagnostics;

/**
 * Reproduces a user-reported layout problem: on a small screen (480x640), the top edge of a dialog
 * card is visible at the very bottom of the main page and nothing the user does brings the rest of
 * it into view.
 *
 * <p>This test is a diagnosis harness, not an assertion suite: it drives the real app on the real
 * site with <em>real</em> touch events injected through the shell (the same input pipeline a finger
 * uses), screenshots every phase into /data/local/tmp, and logs the geometry of everything below
 * the fold, every positioned/dialog-ish element and every scroll container. The workflow that runs
 * it pulls the screenshots and logcat out as evidence, so the failure mode can be identified from
 * CI without a physical device.</p>
 *
 * <p>Phases: initial state - real touch swipe (does the page scroll at all?) - tap "Connect more
 * apps" (the row right above the cut-off card on the reported screen) - swipe again inside whatever
 * opened.</p>
 */
@RunWith(AndroidJUnit4.class)
public class ScreenDiagnosisTest {

    private static final String TAG = "ClaudeWebViewLocked";
    private static final long LOAD_TIMEOUT_MS = 75_000L;
    private static final long SETTLE_MS = 9_000L;

    @Test
    public void reproduceBottomDialogOnSmallScreen() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            Resources res =
                    InstrumentationRegistry.getInstrumentation().getTargetContext().getResources();
            DisplayMetrics dm = res.getDisplayMetrics();
            log("device px=" + dm.widthPixels + "x" + dm.heightPixels
                    + " density=" + dm.densityDpi + " densityF=" + dm.density);
            try {
                log("webview package: " + WebView.getCurrentWebViewPackage());
            } catch (Throwable t) {
                log("webview package unavailable: " + t);
            }

            if (!waitForSite(scenario)) {
                log("page never loaded; nothing to diagnose (offline emulator?)");
                return;
            }
            Thread.sleep(SETTLE_MS); // let the site's JavaScript finish hydrating

            eval(scenario, PageDiagnostics.script(), "state-1 initial");
            shell("screencap -p /data/local/tmp/ui-01-initial.png");

            // Real touch scroll attempt, exactly like a finger swipe up.
            int w = dm.widthPixels;
            int h = dm.heightPixels;
            swipeUp(w, h, 0.80f, 0.20f);
            Thread.sleep(1500);
            eval(scenario, DUMP_SCROLL, "state-2 after first swipe");
            shell("screencap -p /data/local/tmp/ui-02-after-swipe1.png");

            swipeUp(w, h, 0.85f, 0.10f);
            Thread.sleep(1500);
            eval(scenario, DUMP_SCROLL, "state-3 after second swipe");
            shell("screencap -p /data/local/tmp/ui-03-after-swipe2.png");

            // Back to the top, then tap the "Connect more apps" row the reported screen shows
            // immediately above the cut-off card.
            eval(scenario, "window.scrollTo(0, 0); 'ok'", null);
            Thread.sleep(900);
            String found = evalOnce(scenario, FINDER);
            log("connect-row: " + found);
            if (found != null && found.matches("-?\\d+(,-?\\d+){7,}.*")) {
                String[] parts = found.split(",");
                final float cssX = Float.parseFloat(parts[0]);
                final float cssY = Float.parseFloat(parts[1]);
                final float innerW = Float.parseFloat(parts[6]);
                final AtomicReference<float[]> tap = new AtomicReference<>();
                scenario.onActivity(activity -> {
                    WebView webView = activity.findViewById(R.id.claude_webview);
                    if (webView == null || innerW <= 0) {
                        return;
                    }
                    int[] loc = new int[2];
                    webView.getLocationOnScreen(loc);
                    float scale = webView.getWidth() / innerW;
                    tap.set(new float[]{loc[0] + cssX * scale, loc[1] + cssY * scale});
                });
                float[] t = tap.get();
                if (t != null) {
                    log("tapping connect row at device " + Math.round(t[0]) + "," + Math.round(t[1]));
                    shell("input tap " + Math.round(t[0]) + " " + Math.round(t[1]));
                    Thread.sleep(4000);
                    eval(scenario, PageDiagnostics.script(), "state-4 after tapping connect row");
                    shell("screencap -p /data/local/tmp/ui-04-after-connect-tap.png");

                    // If a sheet/dialog opened, try to swipe its content up with a real touch.
                    swipeUp(w, h, 0.90f, 0.45f);
                    Thread.sleep(1500);
                    eval(scenario, DUMP_SCROLL, "state-5 after swipe inside dialog");
                    shell("screencap -p /data/local/tmp/ui-05-after-dialog-swipe.png");
                }
            } else {
                log("connect row not found; skipping tap phases");
            }
            log("diagnosis complete");
        }
    }

    private static void swipeUp(int w, int h, float fromF, float toF) throws Exception {
        int y0 = Math.round(h * fromF);
        int y1 = Math.round(h * toF);
        shell("input swipe " + (w / 2) + " " + y0 + " " + (w / 2) + " " + y1 + " 400");
    }

    private static boolean waitForSite(ActivityScenario<MainActivity> scenario) throws Exception {
        long deadline = System.currentTimeMillis() + LOAD_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            final AtomicReference<String> url = new AtomicReference<>();
            scenario.onActivity(activity -> {
                WebView webView = activity.findViewById(R.id.claude_webview);
                if (webView != null) {
                    url.set(webView.getUrl());
                }
            });
            String u = url.get();
            if (u != null && u.startsWith("https://claude.ai/")) {
                log("loaded " + u);
                long progressDeadline = System.currentTimeMillis() + 30_000L;
                while (System.currentTimeMillis() < progressDeadline) {
                    final AtomicReference<Integer> progress = new AtomicReference<>(0);
                    scenario.onActivity(activity -> {
                        WebView webView = activity.findViewById(R.id.claude_webview);
                        if (webView != null) {
                            progress.set(webView.getProgress());
                        }
                    });
                    if (progress.get() >= 100) {
                        return true;
                    }
                    Thread.sleep(400);
                }
                return true;
            }
            Thread.sleep(600);
        }
        return false;
    }

    private static void eval(ActivityScenario<MainActivity> scenario, String js, String label)
            throws Exception {
        String out = evalOnce(scenario, js);
        if (label != null && out != null) {
            log("[" + label + "]\n" + out);
        }
    }

    private static String evalOnce(ActivityScenario<MainActivity> scenario, String js)
            throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> out = new AtomicReference<>();
        scenario.onActivity(activity -> {
            WebView webView = activity.findViewById(R.id.claude_webview);
            if (webView == null) {
                out.set(null);
                latch.countDown();
                return;
            }
            webView.evaluateJavascript(js, value -> {
                out.set(value);
                latch.countDown();
            });
        });
        if (!latch.await(25, TimeUnit.SECONDS)) {
            Log.w(TAG, "diagnosis eval timeout");
            return null;
        }
        return PageDiagnostics.unquote(out.get());
    }

    /** Runs a shell command on the device (as the shell user) and waits for it to finish. */
    private static String shell(String cmd) throws Exception {
        UiAutomation ua = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        ParcelFileDescriptor pfd = ua.executeShellCommand(cmd);
        StringBuilder sb = new StringBuilder();
        InputStream in = new FileInputStream(pfd.getFileDescriptor());
        try {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                sb.append(new String(buf, 0, n, "UTF-8"));
            }
        } finally {
            closeQuietly(in);
            closeQuietly(pfd);
        }
        return sb.toString();
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void log(String s) {
        if (s == null) {
            s = "null";
        }
        for (int i = 0; i < s.length(); i += 3000) {
            Log.i(TAG, "diagnosis " + s.substring(i, Math.min(s.length(), i + 3000)));
        }
    }

    /** Short re-check after each swipe: did the document actually move? */
    private static final String DUMP_SCROLL = """
            (function(){
              try {
                var vh = window.innerHeight, vw = window.innerWidth;
                var he = getComputedStyle(document.documentElement), be = getComputedStyle(document.body);
                var p1 = document.elementFromPoint(Math.round(vw / 2), vh - 6);
                var p2 = document.elementFromPoint(Math.round(vw / 2), Math.round(vh / 2));
                return 'viewport ' + vw + 'x' + vh
                  + ' scrollY=' + window.scrollY
                  + ' doc ' + document.documentElement.scrollHeight
                  + ' client ' + document.documentElement.clientHeight
                  + ' overflow html=' + he.overflow + '/' + he.overflowY
                  + ' body=' + be.overflow + '/' + be.overflowY
                  + ' bodyPos=' + be.position
                  + ' atBottomCenter=' + (p1 ? p1.tagName.toLowerCase()
                    + (p1.id ? '#' + p1.id : '') + ':' + (p1.innerText || '').trim().slice(0, 30) : 'null')
                  + ' atCenter=' + (p2 ? p2.tagName.toLowerCase() : 'null');
              } catch (err) {
                return 'ERR ' + (err && err.message ? err.message : err);
              }
            })()
            """;

    /** Locates the innermost element whose visible text is "Connect more apps". */
    private static final String FINDER = """
            (function(){
              try {
                var all = document.querySelectorAll('a,button,div,li,span,[role=button]');
                var best = null, bestA = 1e12, bestTxt = '';
                for (var i = 0; i < all.length; i++) {
                  var el = all[i];
                  var t = el.innerText || '';
                  if (!t || t.length > 80) continue;
                  if (t.toLowerCase().indexOf('connect more apps') < 0) continue;
                  var r = el.getBoundingClientRect();
                  var a = r.width * r.height;
                  if (a > 0 && a < bestA) { best = el; bestA = a; bestTxt = t.trim(); }
                }
                if (!best) return 'NOT_FOUND';
                var r = best.getBoundingClientRect();
                return [Math.round(r.left + r.width / 2), Math.round(r.top + r.height / 2),
                  Math.round(r.left), Math.round(r.top), Math.round(r.width), Math.round(r.height),
                  window.innerWidth, window.innerHeight, bestTxt.slice(0, 40)].join(',');
              } catch (err) {
                return 'ERR ' + (err && err.message ? err.message : err);
              }
            })()
            """;
}
