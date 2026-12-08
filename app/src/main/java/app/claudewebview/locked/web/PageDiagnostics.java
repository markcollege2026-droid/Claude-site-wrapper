package app.claudewebview.locked.web;

import android.content.Context;
import android.webkit.WebView;

/**
 * Live-page diagnostics, runnable on the user's own device.
 *
 * <p>A reported layout problem ("the top of a dialog is visible at the bottom of the screen and
 * nothing brings the rest into view") depends on the exact device, WebView build and signed-in page
 * state, which CI cannot reproduce. This class is the in-app probe: its script runs in the page the
 * user is looking at and reports the geometry the page itself sees - viewport, document, everything
 * below the fold, every positioned/dialog-like element and every scroll container - plus what sits
 * at the exact screen positions the user is pointing at.</p>
 *
 * <p>Trigger: three quick presses of volume-up in the app (see MainActivity). The report is copied
 * to the clipboard so it can be pasted into a bug report.</p>
 *
 * <p>The script only reads geometry; it changes nothing, sends nothing, and is subject to the same
 * origin isolation as any other page script.</p>
 */
public final class PageDiagnostics {

    private PageDiagnostics() {
    }

    /**
     * Device and app facts that frame the page dump: what build of Android, what WebView, what
     * screen the layout was measured on.
     */
    public static String describeDevice(Context context, WebView webView) {
        StringBuilder out = new StringBuilder();
        try {
            out.append("app: ").append(context.getPackageName());
            android.content.pm.PackageInfo self =
                    context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            out.append(' ').append(self.versionName == null ? "?" : self.versionName).append('\n');
        } catch (Throwable t) {
            out.append("app: ? (").append(t).append(")\n");
        }
        out.append("device: ").append(android.os.Build.MANUFACTURER).append(' ')
                .append(android.os.Build.MODEL).append(", Android ")
                .append(android.os.Build.VERSION.RELEASE).append(" (SDK ")
                .append(android.os.Build.VERSION.SDK_INT).append(")\n");
        try {
            Object webviewPackage = WebView.getCurrentWebViewPackage();
            out.append("webview: ").append(webviewPackage).append('\n');
        } catch (Throwable t) {
            out.append("webview: unavailable (").append(t.getClass().getSimpleName()).append(")\n");
        }
        android.util.DisplayMetrics dm = context.getResources().getDisplayMetrics();
        out.append("screen: ").append(dm.widthPixels).append('x').append(dm.heightPixels)
                .append(" px, density ").append(dm.densityDpi).append('\n');
        if (webView != null) {
            int[] loc = new int[2];
            webView.getLocationOnScreen(loc);
            out.append("webview view: ").append(webView.getWidth()).append('x').append(webView.getHeight())
                    .append(" px at ").append(loc[0]).append(',').append(loc[1])
                    .append(", scale ").append(webView.getScale())
                    .append(", scrollY ").append(webView.getScrollY())
                    .append(", contentHeight ").append(webView.getContentHeight()).append('\n');
        }
        return out.toString();
    }

    /** Geometry dump for the page currently shown. Returns a multi-line plain-text report. */
    public static String script() {
        return "(function(){\n" +
                "  try {\n" +
                "    var L = [];\n" +
                "    var vh = window.innerHeight, vw = window.innerWidth;\n" +
                "    L.push('url ' + location.href);\n" +
                "    L.push('title ' + document.title);\n" +
                "    L.push('viewport ' + vw + 'x' + vh + ' scrollY=' + window.scrollY\n" +
                "      + ' dpr=' + window.devicePixelRatio\n" +
                "      + ' vvScale=' + (window.visualViewport ? window.visualViewport.scale : 'none'));\n" +
                "    L.push('doc ' + document.documentElement.scrollHeight\n" +
                "      + ' body ' + document.body.scrollHeight\n" +
                "      + ' client ' + document.documentElement.clientHeight\n" +
                "      + ' vv ' + (window.visualViewport\n" +
                "        ? Math.round(window.visualViewport.width) + 'x'\n" +
                "          + Math.round(window.visualViewport.height)\n" +
                "          + ' offY=' + Math.round(window.visualViewport.offsetTop)\n" +
                "        : 'none'));\n" +
                "    var he = getComputedStyle(document.documentElement), be = getComputedStyle(document.body);\n" +
                "    L.push('layoutGuard ' + (document.documentElement.getAttribute('data-claude-layout-guard') || 'none'));\n" +
                "    L.push('overflow html=' + he.overflow + '/' + he.overflowY\n" +
                "      + ' body=' + be.overflow + '/' + be.overflowY\n" +
                "      + ' bodyPos=' + be.position + ' bodyTransform=' + be.transform.slice(0, 60));\n" +
                "    function tag(el) {\n" +
                "      var s = el.tagName.toLowerCase();\n" +
                "      if (el.id) s += '#' + el.id;\n" +
                "      var c = el.className;\n" +
                "      if (c && c.toString) c = c.toString();\n" +
                "      if (c && c.length) s += '.' + c.trim().split(/\\s+/).slice(0, 4).join('.');\n" +
                "      var role = el.getAttribute('role');\n" +
                "      if (role) s += '[role=' + role + ']';\n" +
                "      var ds = el.getAttribute('data-state');\n" +
                "      if (ds) s += '[data-state=' + ds + ']';\n" +
                "      return s;\n" +
                "    }\n" +
                "    function fmt(r) {\n" +
                "      return '[' + Math.round(r.left) + ',' + Math.round(r.top)\n" +
                "        + ' ' + Math.round(r.width) + 'x' + Math.round(r.height) + ']';\n" +
                "    }\n" +
                "    var p1 = document.elementFromPoint(Math.round(vw / 2), vh - 6);\n" +
                "    L.push('atBottomCenter: ' + (p1\n" +
                "      ? tag(p1) + ' rect=' + fmt(p1.getBoundingClientRect())\n" +
                "        + ' text=' + (p1.innerText || '').trim().slice(0, 40)\n" +
                "      : 'null'));\n" +
                "    var p2 = document.elementFromPoint(Math.round(vw / 2), Math.round(vh / 2));\n" +
                "    L.push('atCenter: ' + (p2 ? tag(p2) : 'null'));\n" +
                "    var all = document.querySelectorAll('body *');\n" +
                "    L.push('elementCount ' + all.length);\n" +
                "    var below = [];\n" +
                "    for (var i = 0; i < all.length && below.length < 30; i++) {\n" +
                "      var el = all[i], r;\n" +
                "      try { r = el.getBoundingClientRect(); } catch (e) { continue; }\n" +
                "      if (r.height > 10 && r.width > 30 && r.top > vh - 80) {\n" +
                "        below.push(tag(el) + ' rect=' + fmt(r)\n" +
                "          + ' pos=' + getComputedStyle(el).position\n" +
                "          + ' text=' + (el.innerText || '').trim().slice(0, 40));\n" +
                "      }\n" +
                "    }\n" +
                "    L.push('BELOW-FOLD:');\n" +
                "    L.push(below.join('\\n'));\n" +
                "    var positioned = [];\n" +
                "    for (var j = 0; j < all.length && positioned.length < 25; j++) {\n" +
                "      var el2 = all[j], st;\n" +
                "      try { st = getComputedStyle(el2); } catch (e) { continue; }\n" +
                "      if (st.position === 'fixed' || st.position === 'sticky') {\n" +
                "        var r2 = el2.getBoundingClientRect();\n" +
                "        if (r2.width > 60 && r2.height > 60) {\n" +
                "          positioned.push(tag(el2) + ' rect=' + fmt(r2)\n" +
                "            + ' pos=' + st.position + ' z=' + st.zIndex\n" +
                "            + ' transform=' + st.transform.slice(0, 60)\n" +
                "            + ' disp=' + st.display + ' vis=' + st.visibility + ' op=' + st.opacity);\n" +
                "        }\n" +
                "      }\n" +
                "    }\n" +
                "    L.push('FIXED-OR-STICKY:');\n" +
                "    L.push(positioned.join('\\n'));\n" +
                "    var cand = [];\n" +
                "    var nodes = document.querySelectorAll(\n" +
                "      '[role=dialog],[role=alertdialog],[aria-modal=true],[data-state],dialog');\n" +
                "    for (var q = 0; q < nodes.length; q++) {\n" +
                "      var dn = nodes[q], ds = getComputedStyle(dn), dr = dn.getBoundingClientRect();\n" +
                "      cand.push(tag(dn) + ' rect=' + fmt(dr) + ' pos=' + ds.position\n" +
                "        + ' transform=' + ds.transform.slice(0, 80)\n" +
                "        + ' disp=' + ds.display + ' vis=' + ds.visibility + ' op=' + ds.opacity);\n" +
                "    }\n" +
                "    for (var k = 0; k < all.length && cand.length < 50; k++) {\n" +
                "      var el3 = all[k];\n" +
                "      var cl = el3.className;\n" +
                "      if (cl && cl.toString) cl = cl.toString();\n" +
                "      if (!cl || !cl.length) continue;\n" +
                "      var hit = cl.indexOf('modal') >= 0 || cl.indexOf('dialog') >= 0\n" +
                "        || cl.indexOf('sheet') >= 0 || cl.indexOf('drawer') >= 0\n" +
                "        || cl.indexOf('overlay') >= 0 || cl.indexOf('popover') >= 0\n" +
                "        || cl.indexOf('cmdk') >= 0;\n" +
                "      if (!hit) continue;\n" +
                "      var st3 = getComputedStyle(el3), r3 = el3.getBoundingClientRect();\n" +
                "      if (r3.width > 30 || r3.height > 20) {\n" +
                "        cand.push('C ' + tag(el3) + ' rect=' + fmt(r3) + ' pos=' + st3.position\n" +
                "          + ' transform=' + st3.transform.slice(0, 80)\n" +
                "          + ' disp=' + st3.display + ' vis=' + st3.visibility + ' op=' + st3.opacity);\n" +
                "      }\n" +
                "    }\n" +
                "    L.push('DIALOG-CANDIDATES:');\n" +
                "    L.push(cand.join('\\n'));\n" +
                "    var sc = [];\n" +
                "    for (var m = 0; m < all.length && sc.length < 20; m++) {\n" +
                "      var el4 = all[m], st4;\n" +
                "      try { st4 = getComputedStyle(el4); } catch (e) { continue; }\n" +
                "      if ((st4.overflowY === 'auto' || st4.overflowY === 'scroll')\n" +
                "        && el4.scrollHeight > el4.clientHeight + 40) {\n" +
                "        sc.push(tag(el4) + ' rect=' + fmt(el4.getBoundingClientRect())\n" +
                "          + ' sh=' + el4.scrollHeight + ' ch=' + el4.clientHeight\n" +
                "          + ' top=' + el4.scrollTop);\n" +
                "      }\n" +
                "    }\n" +
                "    L.push('SCROLLABLES:');\n" +
                "    L.push(sc.join('\\n'));\n" +
                "    return L.join('\\n');\n" +
                "  } catch (err) {\n" +
                "    return 'ERR ' + (err && err.message ? err.message : err);\n" +
                "  }\n" +
                "})()\n";
    }    /**
     * evaluateJavascript hands back a JSON-encoded string; undo that encoding so the report the
     * user reads is plain text. Anything that is not a JSON string is returned unchanged.
     */
    public static String unquote(String s) {
        if (s == null || s.length() < 2 || s.charAt(0) != '"' || s.charAt(s.length() - 1) != '"') {
            return s;
        }
        String body = s.substring(1, s.length() - 1);
        StringBuilder out = new StringBuilder(body.length());
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c != '\\' || i + 1 >= body.length()) {
                out.append(c);
                continue;
            }
            char d = body.charAt(++i);
            switch (d) {
                case 'n': out.append('\n'); break;
                case 't': out.append('\t'); break;
                case 'r': out.append('\r'); break;
                case 'b': out.append('\b'); break;
                case 'f': out.append('\f'); break;
                case '/': out.append('/'); break;
                case '"': out.append('"'); break;
                case '\\': out.append('\\'); break;
                case 'u':
                    if (i + 4 < body.length()) {
                        try {
                            out.append((char) Integer.parseInt(body.substring(i + 1, i + 5), 16));
                            i += 4;
                        } catch (NumberFormatException e) {
                            out.append('u');
                        }
                    } else {
                        out.append('u');
                    }
                    break;
                default: out.append(d); break;
            }
        }
        return out.toString();
    }
}
