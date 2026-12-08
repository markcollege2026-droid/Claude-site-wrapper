package app.claudewrapper.locked.debug

import android.webkit.WebView
import app.claudewrapper.locked.BuildConfig
import app.claudewrapper.locked.downloads.DownloadCoordinator

/**
 * Debug-only, read-only viewport/scroll geometry summary (F-08, F-17).
 *
 * - Compiled to a no-op notice in release (`BuildConfig.DEBUG == false`).
 * - Never reads `innerText`, `textContent`, input values, `location.href`, query strings, or cookies.
 * - O(1): viewport + visualViewport numbers and up to 8 scrollable element tag/counts only.
 */
object DebugGeometryProbe {
    private const val SCRIPT = """
        (function(){
          var vv=window.visualViewport;
          var de=document.documentElement;
          var n=0, movedCandidates=0;
          var els=document.querySelectorAll('main,div,section');
          for(var i=0;i<els.length && n<64;i++){
            var e=els[i];
            if(e.scrollHeight>e.clientHeight+4 && e.clientHeight>40){
              n++;
              var st=getComputedStyle(e);
              if(st.overflowY==='auto'||st.overflowY==='scroll') movedCandidates++;
            }
          }
          return JSON.stringify({
            innerW:window.innerWidth,innerH:window.innerHeight,
            vvW:vv?Math.round(vv.width):0,vvH:vv?Math.round(vv.height):0,
            vvOffsetTop:vv?Math.round(vv.offsetTop):0,
            docClientH:de?de.clientHeight:0,docScrollH:de?de.scrollHeight:0,
            docScrolled:(window.scrollY||0)>2,
            scrollableSampled:n,scrollableWithAutoOrScroll:movedCandidates
          });
        })();
    """

    fun summarize(webView: WebView, onResult: (String) -> Unit) {
        if (!BuildConfig.DEBUG) {
            onResult("{\"disabled\":true}")
            return
        }
        webView.evaluateJavascript(SCRIPT.trimIndent()) { raw ->
            onResult(DownloadCoordinator.unquoteJsString(raw)?.take(600) ?: "{\"unavailable\":true}")
        }
    }
}
