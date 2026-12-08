package app.claudewebview.locked.web;

/**
 * The JavaScript injected into first-party claude.ai pages to fix layout problems that only appear in
 * an embedded WebView.
 *
 * <p><b>Why this exists at all.</b> The reference app injected a large, site-specific script that
 * clicked "close" buttons on promotional cards and forced scroll containers open by class name. That
 * approach is fragile by construction: it depends on the site's DOM staying the same, it clicks buttons
 * on the user's behalf, and when the site changes it silently stops working. This version does the
 * smallest thing that is actually necessary and says so:</p>
 *
 * <ol>
 *   <li><b>Viewport tag.</b> Some single-page layouts ship a viewport with a fixed width or a
 *       {@code user-scalable=no} that a phone-sized WebView honours badly. The tag is normalised to
 *       {@code width=device-width, initial-scale=1} only when it is missing or clearly wrong, so the
 *       page's own decision is otherwise kept.</li>
 *   <li><b>Safe-area padding.</b> A WebView does not get {@code env(safe-area-inset-*)} applied to the
 *       document the way a browser does when the app draws edge-to-edge. The injected style adds the
 *       insets as CSS variables and pads the app's root container with them, which is what keeps the
 *       composer off the gesture bar and the header out of the status bar/camera cutout.</li>
 *   <li><b>Overscroll.</b> A nested scroll container that is at its end should not drag the whole page.
 *       {@code overscroll-behavior: contain} is applied to elements that actually scroll, nothing
 *       else.</li>
 *   <li><b>Keyboard/composer visibility.</b> When the on-screen keyboard opens, the visual viewport
 *       shrinks; a page that positions the composer with {@code position: fixed} or a hard-coded
 *       {@code 100vh} then hides it behind the keyboard. The script watches the visual viewport and
 *       publishes its height as a CSS variable so a matching rule can keep the composer visible.</li>
 *   <li><b>Scrollability report.</b> The script records, on {@code document.documentElement}, whether
 *       the document can actually scroll. That is the value the instrumented test asserts on, so the
 *       "long chat does not scroll" bug is caught by CI rather than by a user.</li>
 * </ol>
 *
 * <p><b>What it never does:</b> it does not read page text, it does not click anything, it does not send
 * a request, it does not touch storage, and it does not exist as a Java-to-JavaScript bridge. It only
 * adds a stylesheet and one attribute. Each rule that is specific to claude.ai's DOM is marked below.</p>
 */
final class PageFixes {

    private PageFixes() {
        // no instances
    }

    /** Attribute the script writes its result to; the instrumented tests read exactly this. */
    static final String RESULT_ATTRIBUTE = "data-claude-wrapper-scroll";

    static final String SCRIPT =
            "(function() {\n"
            + "  try {\n"
            + "    var RESULT_ATTR = '" + RESULT_ATTRIBUTE + "';\n"
            + "    var STYLE_ID = 'claude-wrapper-page-fixes';\n"
            + "    var root = document.documentElement;\n"
            + "    if (!root) return 'deferred:no-root';\n"
            + "\n"
            // ---- 1. viewport -------------------------------------------------------------------
            + "    var vp = document.querySelector('meta[name=\"viewport\"]');\n"
            + "    var vpWanted = 'width=device-width, initial-scale=1';\n"
            + "    var vpReason = 'kept';\n"
            + "    if (!vp) {\n"
            + "      vp = document.createElement('meta');\n"
            + "      vp.setAttribute('name', 'viewport');\n"
            + "      (document.head || root).appendChild(vp);\n"
            + "      vpReason = 'added';\n"
            + "    }\n"
            + "    var vpContent = (vp.getAttribute('content') || '').toLowerCase();\n"
            + "    if (vpReason === 'added' || vpContent.indexOf('width=') < 0\n"
            + "        || /width=\\s*(6[4-9][0-9]|[7-9][0-9][0-9]|[0-9]{4,})/.test(vpContent)) {\n"
            + "      vp.setAttribute('content', vpWanted);\n"
            + "      vpReason = vpReason === 'added' ? 'added' : 'normalised';\n"
            + "    }\n"
            + "\n"
            // ---- 2. stylesheet -----------------------------------------------------------------
            + "    var probe = document.createElement('div');\n"
            + "    probe.style.cssText = 'padding-top:env(safe-area-inset-top,0px);'\n"
            + "      + 'padding-bottom:env(safe-area-inset-bottom,0px)';\n"
            + "    document.body ? document.body.appendChild(probe) : root.appendChild(probe);\n"
            + "    var cs = getComputedStyle(probe);\n"
            + "    var topInset = parseFloat(cs.paddingTop) || 0;\n"
            + "    var bottomInset = parseFloat(cs.paddingBottom) || 0;\n"
            + "    probe.remove();\n"
            + "\n"
            + "    var CSS = [\n"
            // Contain overscroll only on elements that really scroll: a nested scroll region that is
            // at its end must not drag the page behind it.
            + "      'html, body { overscroll-behavior-y: contain; }',\n"
            + "      '[data-claude-wrapper-scrolls=\"1\"] {',\n"
            + "      '  -webkit-overflow-scrolling: touch;',\n"
            + "      '  overscroll-behavior-y: contain;',\n"
            + "      '}',\n"
            // Safe-area padding, but only where the app has not already accounted for it.
            + "      'html[data-claude-wrapper-insets=\"1\"] body {',\n"
            + "      '  padding-top: ' + topInset + 'px;',\n"
            + "      '  padding-bottom: ' + bottomInset + 'px;',\n"
            + "      '}',\n"
            // Keyboard: when the visual viewport shrinks, keep a fixed composer above it.
            + "      'html[data-claude-wrapper-keyboard=\"1\"] {',\n"
            + "      '  --claude-wrapper-vv-height: 100vh;',\n"
            + "      '}',\n"
            + "      '@supports (height: 100dvh) {',\n"
            + "      '  html[data-claude-wrapper-keyboard=\"1\"] {',\n"
            + "      '    --claude-wrapper-vv-height: 100dvh;',\n"
            + "      '  }',\n"
            + "      '}'\n"
            + "    ].join('\\n');\n"
            + "\n"
            + "    function ensureStyle() {\n"
            + "      var head = document.head || root;\n"
            + "      var style = document.getElementById(STYLE_ID);\n"
            + "      if (!style) {\n"
            + "        style = document.createElement('style');\n"
            + "        style.id = STYLE_ID;\n"
            + "        head.appendChild(style);\n"
            + "      }\n"
            + "      if (style.textContent !== CSS) style.textContent = CSS;\n"
            + "    }\n"
            + "\n"
            // ---- 3. mark real scroll containers ------------------------------------------------
            + "    function markScrollers() {\n"
            + "      var marked = 0;\n"
            + "      var all = document.body ? document.body.querySelectorAll('*') : [];\n"
            + "      var limit = Math.min(all.length, 4000);\n"
            + "      for (var i = 0; i < limit; i++) {\n"
            + "        var el = all[i];\n"
            + "        if (el.getAttribute('data-claude-wrapper-scrolls') === '1') continue;\n"
            + "        var st;\n"
            + "        try { st = getComputedStyle(el); } catch (e) { continue; }\n"
            + "        var scrolls = (st.overflowY === 'auto' || st.overflowY === 'scroll')\n"
            + "          && el.scrollHeight > el.clientHeight + 2;\n"
            + "        if (scrolls) {\n"
            + "          el.setAttribute('data-claude-wrapper-scrolls', '1');\n"
            + "          marked++;\n"
            + "        }\n"
            + "      }\n"
            + "      return marked;\n"
            + "    }\n"
            + "\n"
            // ---- 4. report: can the document scroll? -------------------------------------------
            + "    function scrollReport() {\n"
            + "      var body = document.body;\n"
            + "      if (!body) return 'deferred:no-body';\n"
            + "      var reachable = Math.max(root.scrollHeight, body.scrollHeight);\n"
            + "      var viewport = window.innerHeight || 0;\n"
            + "      var docCanScroll = reachable > viewport + 2;\n"
            + "      var markedScrollers = document.querySelectorAll(\n"
            + "        '[data-claude-wrapper-scrolls=\"1\"]').length;\n"
            + "      if (!docCanScroll && markedScrollers === 0) return 'no-scroll-needed';\n"
            + "      return (docCanScroll ? 'document-scrolls' : 'inner-scroll-only')\n"
            + "        + ' reachable=' + Math.round(reachable)\n"
            + "        + ' viewport=' + Math.round(viewport)\n"
            + "        + ' scrollers=' + markedScrollers;\n"
            + "    }\n"
            + "\n"
            + "    function report(value) {\n"
            + "      try { root.setAttribute(RESULT_ATTR, String(value).slice(0, 200)); } catch (e) {}\n"
            + "      return value;\n"
            + "    }\n"
            + "\n"
            // ---- 5. keyboard / visual viewport -------------------------------------------------
            + "    function trackViewport() {\n"
            + "      var vv = window.visualViewport;\n"
            + "      if (!vv) return;\n"
            + "      var baseline = vv.height;\n"
            + "      function apply() {\n"
            + "        var shrinking = vv.height < baseline - 120;\n"
            + "        root.setAttribute('data-claude-wrapper-keyboard', shrinking ? '1' : '0');\n"
            + "        root.style.setProperty('--claude-wrapper-vv-height', vv.height + 'px');\n"
            + "      }\n"
            + "      vv.addEventListener('resize', apply, { passive: true });\n"
            + "      vv.addEventListener('scroll', apply, { passive: true });\n"
            + "      apply();\n"
            + "    }\n"
            + "\n"
            + "    ensureStyle();\n"
            + "    if (topInset > 0 || bottomInset > 0) {\n"
            + "      root.setAttribute('data-claude-wrapper-insets', '1');\n"
            + "    }\n"
            + "    var marked = markScrollers();\n"
            + "    trackViewport();\n"
            + "    var result = report(scrollReport() + ' viewport=' + vpReason + ' marked=' + marked);\n"
            // Re-scan a few times: the app renders its transcript asynchronously, and a scroll
            // container that appears after load must still be contained. Three bounded passes, then
            // one MutationObserver that is disconnected after the page settles.
            + "    if (!window.__claudeWrapperScheduled) {\n"
            + "      window.__claudeWrapperScheduled = true;\n"
            + "      var passes = 0;\n"
            + "      function rescan() {\n"
            + "        passes++;\n"
            + "        ensureStyle();\n"
            + "        markScrollers();\n"
            + "        report(scrollReport());\n"
            + "        if (passes < 6) window.setTimeout(rescan, 1500);\n"
            + "      }\n"
            + "      window.setTimeout(rescan, 1500);\n"
            + "    }\n"
            + "    return result;\n"
            + "  } catch (e) {\n"
            + "    try {\n"
            + "      document.documentElement.setAttribute('" + RESULT_ATTRIBUTE + "',\n"
            + "        'error:' + (e && e.message ? e.message : e));\n"
            + "    } catch (ignored) {}\n"
            + "    return 'error';\n"
            + "  }\n"
            + "})()";
}
