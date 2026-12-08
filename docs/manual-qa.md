# Manual QA checklist

Everything CI cannot prove. Run this on a **physical device** (and once on a small-screen phone, once on
a tablet, once with a hardware keyboard) before calling a build shippable. Record the device, the Android
version, the WebView version (`chrome://version` via Diagnostics is not available — use Settings → Apps →
Android System WebView) and the APK's SHA-256.

Use **your own account**. Never paste a password, cookie or token into this file, into an issue, or into a
commit.

Legend: ☐ = not yet run. Mark ☑ only with a date, a device and a note.

## 0. Install

- ☐ Fresh install from `app-debug.apk` (`adb install -r`) succeeds.
- ☐ Upgrade install over the previous build succeeds and keeps the session.
- ☐ First launch shows the "Establishing a secure connection" overlay for at most ~2 s, then the site.
- ☐ If the device's WebView lacks `PROXY_OVERRIDE`, the overlay says so in plain language and the app
  does **not** load the site anyway.

## 1. Reachability

- ☐ `claude.ai` loads past Cloudflare's challenge when the user answers it.
- ☐ The challenge widget's iframe is rendered and interactive (not a blank rectangle, not refused).
- ☐ Pull-to-refresh works at the top of the page and does nothing mid-scroll.
- ☐ Airplane mode → a clear "no network" overlay with a Retry action; Retry works after reconnecting.
- ☐ Process death (Developer options → Don't keep activities) → relaunch restores the site and the guard
  is installed again before anything loads.

## 2. The bug this app exists to fix

- ☐ A long conversation scrolls to the last message, and back up to the first.
- ☐ New messages auto-scroll into view without a manual nudge.
- ☐ The page can be scrolled while a response is streaming.
- ☐ The composer stays above the keyboard; the last message is reachable with the keyboard up.
- ☐ Keyboard opens on tap in the composer and closes on the system back gesture without leaving the page.
- ☐ Landscape: the page is scrollable, nothing is clipped under the notch/cutout.
- ☐ Tablet / wide window: the layout is centred, not stretched, and still scrollable.
- ☐ Hardware keyboard: Enter sends, Shift+Enter inserts a newline, Ctrl+V pastes.

## 3. Login

- ☐ Email/password login completes in-app.
- ☐ The in-app auth window shows the **host** it is on and has a working Cancel.
- ☐ Google sign-in: either completes in the auth window, or shows the provider's own refusal — record
  which, with a screenshot (this is blocker B2).
- ☐ Apple sign-in: same as above.
- ☐ Cancelling the auth window leaves the main page on claude.ai and does not log you out.
- ☐ Back from the auth window returns to the main page, not to a blank screen.
- ☐ Magic-link / email-code flow (if offered) returns to the app instead of dead-ending in a browser.

## 4. Session

- ☐ Kill the app from Recents, relaunch: still signed in.
- ☐ Reboot the device: still signed in.
- ☐ Overflow menu → Clear site data → signed out, history gone, and login is required.
- ☐ No third-party cookie the site needs is dropped: attachments and avatar images still load.

## 5. Attachments and downloads

- ☐ Attach a photo from the picker: uploads and appears in the conversation.
- ☐ Attach a PDF (multi-select): all selected files upload.
- ☐ Cancel the picker: nothing is uploaded, no error toast.
- ☐ Download a generated file: it lands in Downloads and opens from the notification.
- ☐ Share a file *out* of the app: the share sheet appears and the target app receives it.
- ☐ A `content://` URI from another app cannot be handed to the site by an in-page link.

## 6. Refusals (the security half)

- ☐ Navigate to `https://example.com` from Diagnostics → the refusal is counted and the page does not
  change.
- ☐ Open a link to `docs.claude.com`: it opens in the system browser (hand-off), not in the WebView.
- ☐ A `javascript:` link in a page does nothing.
- ☐ An `intent://` link does nothing (no app launch, no Play Store).
- ☐ A look-alike (`https://claude.ai.evil.com/`) cannot be reached even by typing it in Diagnostics.
- ☐ Diagnostics → Diagnostics report shows non-zero refusal counters matching what you just did.

## 7. Rotation, backgrounding and other lifecycle

- ☐ Rotating does not reload the page or lose the draft in the composer.
- ☐ Backgrounding for 10 minutes then returning keeps the session and the scroll position.
- ☐ Opening the camera from a photo picker and returning does not blank the WebView (renderer gone →
  the app replaces the WebView; verify it recovers rather than showing a grey rectangle).
- ☐ A low-memory kill while backgrounded recovers on return.

## 8. Sign-off

| Field | Value |
| --- | --- |
| APK SHA-256 | |
| Device / Android / WebView version | |
| Tester | |
| Date | |
| Unchecked items and why | |
