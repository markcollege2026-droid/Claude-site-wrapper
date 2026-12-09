package app.claudewrapper.locked.downloads

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import app.claudewrapper.locked.R
import app.claudewrapper.locked.WrapperApplication
import app.claudewrapper.locked.policy.ClaudeAllowlist
import app.claudewrapper.locked.policy.DownloadPolicy
import app.claudewrapper.locked.policy.FilenameSanitizer
import app.claudewrapper.locked.policy.ParsedUrl
import app.claudewrapper.locked.policy.UrlSanitizer
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Off-main, size-capped, policy-revalidated downloads (F-10). `DownloadManager` is never used.
 *
 * - HTTPS: manual redirect loop (<=5 hops) revalidated by [DownloadPolicy.evaluateRedirectHop];
 *   cookies forwarded only when the hop stays on the exact same canonical host; `identity` encoding
 *   so Content-Length and streamed byte counts measure the real payload; active MIME types refused.
 * - `data:`: base64 only, safe MIME only, <= [DownloadPolicy.maxDataUrlChars] chars, decoded off-main.
 * - `blob:`: same-origin verified first-party page only; read in <=64 KiB slices via bounded O(1)
 *   `evaluateJavascript` slot polling (NO `addJavascriptInterface`, NO whole-blob base64), cancelled
 *   if primary navigates ([navigationGenerationProvider] changes) or per-chunk timeout expires.
 * - Writes go to `.part` files under `files/tmp-downloads/`, fsync + rename to `files/completed/<name>`;
 *   `.part` files are deleted on every failure/cancel. Sharing uses a non-exported `FileProvider`.
 */
class DownloadCoordinator(
    private val activity: AppCompatActivity,
    private val app: WrapperApplication,
    private val primaryWebViewProvider: () -> WebView,
    private val verifiedSourceUrlProvider: () -> String?,
    private val navigationGenerationProvider: () -> Int,
    private val onNotice: (String) -> Unit,
    private val onSaved: (fileName: String, openAction: () -> Unit) -> Unit,
    private val policy: DownloadPolicy = DownloadPolicy(ClaudeAllowlist.policy),
) {
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "claude-download-io").apply { isDaemon = true }
    }
    private val permits = Semaphore(MAX_CONCURRENT_DOWNLOADS)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val closed = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)
    private val activeEpoch = java.util.concurrent.atomic.AtomicInteger(0)

    fun onDownloadRequested(
        rawUrl: String?,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long,
        suggestedName: String? = null,
    ) {
        if (closed.get() || !app.proxyBinding.isReady) {
            onNotice(activity.getString(R.string.notice_download_failed, "PROXY_NOT_READY"))
            return
        }
        val sourceUrl = verifiedSourceUrlProvider()
        val epoch = activeEpoch.get()
        val declaredLength = contentLength.takeIf { it >= 0L }
        when (val decision = policy.evaluateStart(rawUrl, sourceUrl, declaredLength, mimeType)) {
            is DownloadPolicy.Decision.Denied -> {
                onNotice(activity.getString(R.string.notice_download_failed, decision.reason))
            }
            is DownloadPolicy.Decision.HttpsAllowed -> {
                if (!permits.tryAcquire()) {
                    onNotice(activity.getString(R.string.notice_download_failed, "TOO_MANY_ACTIVE_DOWNLOADS"))
                    return
                }
                val plan = FilenameSanitizer.sanitize(
                    suggestedName, ParsedUrl.parse(decision.url), contentDisposition, mimeType,
                )
                onNotice(activity.getString(R.string.notice_download_started, plan.fileName))
                io.execute {
                    try {
                        val saved = downloadHttps(
                            startUrl = decision.url,
                            userAgent = userAgent,
                            initialDisposition = contentDisposition,
                            requestedMime = mimeType,
                            suggestedName = suggestedName,
                            epoch = epoch,
                        )
                        postSaved(saved)
                    } catch (e: DownloadAbort) {
                        postFailed(e.code)
                    } catch (_: IOException) {
                        postFailed("NETWORK_IO")
                    } catch (_: RuntimeException) {
                        postFailed("DOWNLOAD_ERROR")
                    } finally {
                        permits.release()
                    }
                }
            }
            is DownloadPolicy.Decision.DataAllowed -> {
                if (!permits.tryAcquire()) {
                    onNotice(activity.getString(R.string.notice_download_failed, "TOO_MANY_ACTIVE_DOWNLOADS"))
                    return
                }
                val raw = rawUrl ?: run { permits.release(); return }
                val plan = FilenameSanitizer.sanitize(suggestedName, null, contentDisposition, decision.mediaType)
                onNotice(activity.getString(R.string.notice_download_started, plan.fileName))
                io.execute {
                    try {
                        val saved = decodeDataOffMain(raw, plan, epoch)
                        postSaved(saved)
                    } catch (e: DownloadAbort) {
                        postFailed(e.code)
                    } catch (_: IllegalArgumentException) {
                        postFailed("BAD_BASE64")
                    } catch (_: IOException) {
                        postFailed("WRITE_IO")
                    } finally {
                        permits.release()
                    }
                }
            }
            is DownloadPolicy.Decision.BlobAllowed -> {
                if (!permits.tryAcquire()) {
                    onNotice(activity.getString(R.string.notice_download_failed, "TOO_MANY_ACTIVE_DOWNLOADS"))
                    return
                }
                val raw = rawUrl ?: run { permits.release(); return }
                val plan = FilenameSanitizer.sanitize(
                    suggestedName, null, contentDisposition,
                    mimeType?.takeIf { policy.isAllowedDownloadMime(it) } ?: "application/octet-stream",
                )
                if (mimeType != null && !policy.isAllowedDownloadMime(mimeType)) {
                    permits.release()
                    onNotice(activity.getString(R.string.notice_download_failed, "ACTIVE_MIME_BLOCKED"))
                    return
                }
                onNotice(activity.getString(R.string.notice_download_started, plan.fileName))
                val generation = navigationGenerationProvider()
                val expectedHost = (ParsedUrl.parse(sourceUrl) as? ParsedUrl.Https)?.host
                startChunkedBlobRead(raw, plan, decision, generation, expectedHost, epoch)
            }
        }
    }

    /**
     * Non-terminal cancellation (e.g. sign-out): bumps epoch so in-flight jobs abort & delete `.part`,
     * while later downloads in the same Activity remain permitted.
     */
    fun cancelActiveDownloads() {
        activeEpoch.incrementAndGet()
    }

    fun cancelAll() {
        if (closed.compareAndSet(false, true)) {
            activeEpoch.incrementAndGet()
            cancelled.set(true)
            mainHandler.removeCallbacksAndMessages(null)
            io.shutdownNow()
        }
    }

    // -----------------------------------------------------------------------------------------
    // HTTPS (off-main)
    // -----------------------------------------------------------------------------------------
    private fun downloadHttps(
        startUrl: String,
        userAgent: String?,
        initialDisposition: String?,
        requestedMime: String?,
        suggestedName: String?,
        epoch: Int,
    ): SavedFile {
        var current = startUrl
        val startHost = (ParsedUrl.parse(startUrl) as ParsedUrl.Https).host
        var hops = 0
        redirectLoop@ while (true) {
            checkLive(epoch)
            if (hops > MAX_REDIRECT_HOPS) throw DownloadAbort("TOO_MANY_REDIRECTS")
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Accept", "*/*")
                if (!userAgent.isNullOrBlank()) setRequestProperty("User-Agent", userAgent.take(300))
                val hopHost = (ParsedUrl.parse(current) as? ParsedUrl.Https)?.host
                if (hopHost == startHost && ClaudeAllowlist.policy.isFirstPartyAppHost(hopHost)) {
                    val cookie = CookieManager.getInstance().getCookie(current)
                    if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie.take(8_192))
                }
            }
            try {
                val status = conn.responseCode
                if (status in 300..399) {
                    val location = conn.getHeaderField("Location")
                    when (val next = policy.evaluateRedirectHop(location, current)) {
                        is DownloadPolicy.Decision.HttpsAllowed -> {
                            current = next.url
                            hops++
                            continue@redirectLoop
                        }
                        is DownloadPolicy.Decision.Denied -> throw DownloadAbort(next.reason)
                        else -> throw DownloadAbort("REDIRECT_SCHEME_REFUSED")
                    }
                }
                if (status !in 200..299) throw DownloadAbort("HTTP_$status")
                val length = conn.contentLengthLong
                if (length > policy.maxHttpsBytes) throw DownloadAbort("OVER_SIZE_CAP")
                val headerMime = conn.contentType?.takeIf { it.isNotBlank() } ?: requestedMime
                if (headerMime != null && !policy.isAllowedDownloadMime(headerMime)) {
                    throw DownloadAbort("ACTIVE_MIME_BLOCKED")
                }
                val disposition = conn.getHeaderField("Content-Disposition") ?: initialDisposition
                val plan = FilenameSanitizer.sanitize(
                    suggestedName,
                    ParsedUrl.parse(current),
                    disposition,
                    headerMime ?: "application/octet-stream",
                )
                val part = newPartFile()
                try {
                    conn.inputStream.use { input ->
                        FileOutputStream(part).use { out ->
                            val buf = ByteArray(COPY_BUFFER_BYTES)
                            var total = 0L
                            while (true) {
                                checkLive(epoch)
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > policy.maxHttpsBytes) throw DownloadAbort("OVER_SIZE_CAP")
                                out.write(buf, 0, n)
                            }
                            out.fd.sync()
                        }
                    }
                    return commitPart(part, plan)
                } catch (t: Throwable) {
                    part.delete()
                    throw t
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun decodeDataOffMain(raw: String, plan: FilenameSanitizer.Plan, epoch: Int): SavedFile {
        checkLive(epoch)
        if (raw.length > policy.maxDataUrlChars + 256) throw DownloadAbort("OVER_DATA_CAP")
        val comma = raw.indexOf(',')
        if (comma <= 0) throw DownloadAbort("MALFORMED_DATA_URL")
        val payload = raw.substring(comma + 1)
        if (payload.length > policy.maxDataUrlChars) throw DownloadAbort("OVER_DATA_CAP")
        val bytes = Base64.getDecoder().decode(payload)
        val part = newPartFile()
        try {
            FileOutputStream(part).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            return commitPart(part, plan)
        } catch (t: Throwable) {
            part.delete()
            throw t
        }
    }

    // -----------------------------------------------------------------------------------------
    // Same-origin blob (bounded slices; O(1) slot polling on main, file writes on IO thread)
    // -----------------------------------------------------------------------------------------
    private fun startChunkedBlobRead(
        rawBlobUrl: String,
        plan: FilenameSanitizer.Plan,
        allowance: DownloadPolicy.Decision.BlobAllowed,
        generation: Int,
        expectedHost: String?,
        epoch: Int,
    ) {
        val token = "c${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val slot = "__claudeDl_$token"
        val part = newPartFile()
        var out: FileOutputStream? = null
        var totalSize = -1L
        var offset = 0L
        var written = 0L
        var activePoll: Runnable? = null

        fun cleanup(deletePart: Boolean, code: String?) {
            activePoll?.let { mainHandler.removeCallbacks(it) }
            activePoll = null
            // cleanup() may run on the IO thread after a write failure; WebView calls hop to UI thread.
            mainHandler.post {
                if (navigationGenerationProvider() == generation && !closed.get()) {
                    runCatching {
                        primaryWebViewProvider().evaluateJavascript("delete window.${slot};true") { }
                    }
                }
            }
            io.execute {
                runCatching { out?.close() }
                if (deletePart) part.delete()
                permits.release()
                if (code != null) postFailed(code)
            }
        }

        fun requestSlice() {
            if (closed.get() || cancelled.get() || activeEpoch.get() != epoch) {
                cleanup(true, "CANCELLED")
                return
            }
            if (navigationGenerationProvider() != generation) {
                cleanup(true, "PAGE_NAVIGATED")
                return
            }
            val sourceHost = (ParsedUrl.parse(verifiedSourceUrlProvider()) as? ParsedUrl.Https)?.host
            if (sourceHost == null || sourceHost != expectedHost || !ClaudeAllowlist.policy.isFirstPartyAppHost(sourceHost)) {
                cleanup(true, "SOURCE_ORIGIN_CHANGED")
                return
            }
            val end = if (totalSize >= 0) minOf(totalSize, offset + allowance.chunkBytes) else offset + allowance.chunkBytes
            val quotedUrl = JSONObject.quote(rawBlobUrl)
            // Starts async fetch/slice; writes ONLY into window[slot]; returns immediately (no Promise).
            val script = """
                (function(){
                  var k=${JSONObject.quote(slot)}, u=$quotedUrl, off=$offset, end=$end, init=${totalSize < 0};
                  window[k]={state:'pending'};
                  var p = window.__claudeDlBlob_${token} ? Promise.resolve(window.__claudeDlBlob_${token}) : fetch(u,{credentials:'same-origin'}).then(function(r){
                    if(!r.ok) throw new Error('HTTP_'+r.status); return r.blob();
                  });
                  p.then(function(b){
                    window.__claudeDlBlob_${token}=b;
                    if(b.size>${allowance.maxBytes}) { window[k]={state:'error',code:'OVER_BLOB_CAP'}; return; }
                    var stop=Math.min(end,b.size);
                    var fr=new FileReader();
                    fr.onloadend=function(){
                      var s=String(fr.result||''); var i=s.indexOf(',');
                      window[k]={state:'ready',size:b.size,type:b.type||'',b64:i>=0?s.slice(i+1):''};
                    };
                    fr.onerror=function(){window[k]={state:'error',code:'FILEREADER'};};
                    fr.readAsDataURL(b.slice(off,stop));
                  }).catch(function(e){window[k]={state:'error',code:String(e&&e.message||'FETCH').slice(0,32)};});
                  return true;
                })();
            """.trimIndent()

            val startedAt = SystemClock.elapsedRealtime()
            lateinit var poll: Runnable
            poll = object : Runnable {
                override fun run() {
                    activePoll = null
                    if (closed.get() || activeEpoch.get() != epoch || navigationGenerationProvider() != generation) {
                        cleanup(true, "CANCELLED_OR_NAVIGATED")
                        return
                    }
                    if (SystemClock.elapsedRealtime() - startedAt > CHUNK_TIMEOUT_MS) {
                        cleanup(true, "CHUNK_TIMEOUT")
                        return
                    }
                    val readScript = "(function(){var s=window[${JSONObject.quote(slot)}];" +
                        "if(!s||s.state==='pending')return 'pending';" +
                        "var j=JSON.stringify(s);window[${JSONObject.quote(slot)}]={state:'pending'};return j;})()"
                    primaryWebViewProvider().evaluateJavascript(readScript) { rawResult ->
                        if (closed.get() || activeEpoch.get() != epoch || navigationGenerationProvider() != generation) {
                            cleanup(true, "CANCELLED_OR_NAVIGATED")
                            return@evaluateJavascript
                        }
                        val decoded = unquoteJsString(rawResult)
                        if (decoded == null || decoded == "pending") {
                            activePoll = poll
                            mainHandler.postDelayed(poll, POLL_INTERVAL_MS)
                            return@evaluateJavascript
                        }
                        val json = runCatching { JSONObject(decoded) }.getOrNull()
                        when (json?.optString("state")) {
                            "ready" -> {
                                val size = json.optLong("size", -1L)
                                val type = json.optString("type").ifBlank { plan.mimeType }
                                if (size < 0L || size > allowance.maxBytes || !policy.isAllowedDownloadMime(type)) {
                                    cleanup(true, "BLOB_CAP_OR_MIME")
                                    return@evaluateJavascript
                                }
                                if (totalSize < 0) totalSize = size
                                val b64 = json.optString("b64")
                                // 64 KiB raw -> <= 87,380 base64 chars; hard-cap decoded slice defensively.
                                if (b64.length > allowance.chunkBytes * 2) {
                                    cleanup(true, "CHUNK_TOO_LARGE")
                                    return@evaluateJavascript
                                }
                                val bytes = try {
                                    Base64.getDecoder().decode(b64)
                                } catch (_: IllegalArgumentException) {
                                    cleanup(true, "BAD_BASE64")
                                    return@evaluateJavascript
                                }
                                io.execute {
                                    try {
                                        checkLive(epoch)
                                        if (out == null) out = FileOutputStream(part)
                                        written += bytes.size
                                        if (written > allowance.maxBytes || written > totalSize) {
                                            throw DownloadAbort("OVER_BLOB_CAP")
                                        }
                                        out!!.write(bytes)
                                        offset += bytes.size
                                        if (offset >= totalSize || bytes.isEmpty()) {
                                            out!!.fd.sync()
                                            out!!.close()
                                            out = null
                                            val finalPlan = FilenameSanitizer.sanitize(
                                                plan.fileName, null, null, type,
                                            )
                                            val saved = commitPart(part, finalPlan)
                                            cleanup(deletePart = false, code = null)
                                            postSaved(saved)
                                        } else {
                                            mainHandler.post { requestSlice() }
                                        }
                                    } catch (e: DownloadAbort) {
                                        cleanup(true, e.code)
                                    } catch (_: IOException) {
                                        cleanup(true, "WRITE_IO")
                                    }
                                }
                            }
                            "error" -> cleanup(true, "BLOB_READ_FAILED")
                            else -> {
                                activePoll = poll
                                mainHandler.postDelayed(poll, POLL_INTERVAL_MS)
                            }
                        }
                    }
                }
            }

            primaryWebViewProvider().evaluateJavascript(script) { ok ->
                if (ok != "true") cleanup(true, "BLOB_START_FAILED") else poll.run()
            }
        }

        requestSlice()
    }

    // -----------------------------------------------------------------------------------------
    // Storage & result delivery
    // -----------------------------------------------------------------------------------------
    private data class SavedFile(val file: File, val plan: FilenameSanitizer.Plan)

    private class DownloadAbort(val code: String) : Exception(code)

    private fun checkLive(epoch: Int) {
        if (closed.get() || cancelled.get() || activeEpoch.get() != epoch || Thread.currentThread().isInterrupted) {
            throw DownloadAbort("CANCELLED")
        }
    }

    private fun newPartFile(): File {
        val dir = File(activity.filesDir, "tmp-downloads").apply { mkdirs() }
        // Opportunistic cleanup of stale parts older than 24h from prior process deaths.
        dir.listFiles()?.orEmpty()?.forEach { f ->
            if (f.name.endsWith(".part") && System.currentTimeMillis() - f.lastModified() > STALE_PART_MS) {
                f.delete()
            }
        }
        return File(dir, "${UUID.randomUUID()}.part")
    }

    private fun commitPart(part: File, plan: FilenameSanitizer.Plan): SavedFile {
        val dir = File(activity.filesDir, "completed").apply { mkdirs() }
        val existing = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
        val unique = uniqueFileName(existing, plan.fileName)
        val target = File(dir, unique)
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = false)
            part.delete()
        }
        return SavedFile(target, plan.copy(fileName = unique))
    }

    private fun postSaved(saved: SavedFile) {
        if (closed.get()) return
        mainHandler.post {
            if (closed.get()) return@post
            onSaved(saved.plan.fileName) { openWithProvider(saved) }
        }
    }

    private fun postFailed(code: String) {
        if (closed.get() || code == "CANCELLED") return
        mainHandler.post {
            if (!closed.get()) onNotice(activity.getString(R.string.notice_download_failed, code.take(48)))
        }
    }

    private fun openWithProvider(saved: SavedFile) {
        val authority = "${activity.packageName}.files"
        val uri = FileProvider.getUriForFile(activity, authority, saved.file)
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, saved.plan.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            activity.startActivity(Intent.createChooser(view, activity.getString(R.string.notice_open_download, saved.plan.fileName)))
        } catch (_: ActivityNotFoundException) {
            onNotice(activity.getString(R.string.notice_download_saved, saved.plan.fileName))
        }
    }

    companion object {
        private const val MAX_CONCURRENT_DOWNLOADS = 2
        private const val MAX_REDIRECT_HOPS = 5
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 20_000
        private const val COPY_BUFFER_BYTES = 16 * 1024
        private const val CHUNK_TIMEOUT_MS = 10_000L
        private const val POLL_INTERVAL_MS = 50L
        private const val STALE_PART_MS = 24L * 60 * 60 * 1_000

        /** Collision-safe suffixing that never exceeds [FilenameSanitizer.MAX_NAME_BYTES]. */
        fun uniqueFileName(existing: Set<String>, desired: String): String {
            if (desired !in existing) return desired
            val dot = desired.lastIndexOf('.')
            val hasExt = dot > 0 && desired.length - dot <= 12
            val stem = if (hasExt) desired.substring(0, dot) else desired
            val ext = if (hasExt) desired.substring(dot) else ""
            for (i in 1..99) {
                val suffix = " ($i)"
                val maxStemBytes = FilenameSanitizer.MAX_NAME_BYTES -
                    ext.toByteArray(Charsets.UTF_8).size - suffix.toByteArray(Charsets.UTF_8).size
                val clipped = clipUtf8(stem, maxStemBytes)
                val candidate = "$clipped$suffix$ext"
                if (candidate !in existing) return candidate
            }
            val rand = UUID.randomUUID().toString().take(8)
            val maxStemBytes = FilenameSanitizer.MAX_NAME_BYTES - ext.toByteArray(Charsets.UTF_8).size - 9
            return "${clipUtf8(stem, maxStemBytes)}-$rand$ext"
        }

        private fun clipUtf8(s: String, maxBytes: Int): String {
            if (maxBytes <= 0) return "f"
            val sb = StringBuilder()
            var used = 0
            for (ch in s) {
                val b = ch.toString().toByteArray(Charsets.UTF_8).size
                if (used + b > maxBytes) break
                sb.append(ch)
                used += b
            }
            return sb.toString().ifEmpty { "f" }
        }

        internal fun unquoteJsString(raw: String?): String? {
            if (raw.isNullOrEmpty() || raw == "null") return null
            return runCatching {
                val arr = org.json.JSONArray("[$raw]")
                if (arr.length() == 0 || arr.isNull(0)) null else arr.getString(0)
            }.getOrNull()
        }
    }
}
