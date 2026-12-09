package app.claudewrapper.locked.uploads

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import app.claudewrapper.locked.R

/**
 * Modern system document picker for chat attachments (F-11, F-20).
 *
 * - `ACTION_OPEN_DOCUMENT` + `CATEGORY_OPENABLE`: read-only `content://` grants scoped to chosen docs.
 * - Capture intents are never enabled; max 10 items; `file://` / non-content results are rejected.
 * - Exactly-once callback completion, including cancel, picker absence, and Activity destroy.
 */
class FileUploadLauncher(
    private val activity: ComponentActivity,
    private val onNotice: (String) -> Unit,
) {
    private var pending: ValueCallback<Array<Uri>>? = null

    private val picker: ActivityResultLauncher<Intent> =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = takePending() ?: return@registerForActivityResult
            val data = result.data
            if (result.resultCode != Activity.RESULT_OK || data == null) {
                callback.onReceiveValue(null)
                return@registerForActivityResult
            }
            val uris = mutableListOf<Uri>()
            data.data?.let { uris.add(it) }
            data.clipData?.let { clip ->
                for (i in 0 until clip.itemCount.coerceAtMost(MAX_ITEMS)) {
                    clip.getItemAt(i).uri?.let { uris.add(it) }
                }
            }
            val valid = uris.distinct().take(MAX_ITEMS).filter { uri ->
                uri.scheme == "content" && (data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
            }
            if (uris.isNotEmpty() && valid.isEmpty()) {
                onNotice(activity.getString(R.string.notice_upload_rejected))
            }
            callback.onReceiveValue(valid.toTypedArray().takeIf { it.isNotEmpty() })
        }

    /** Returns true (request consumed) always, completing [filePathCallback] immediately if refused. */
    fun launch(
        filePathCallback: ValueCallback<Array<Uri>>?,
        params: FileChooserParams?,
    ): Boolean {
        if (filePathCallback == null) return true
        val previous = takePending()
        previous?.onReceiveValue(null)

        if (params?.isCaptureEnabled == true) {
            filePathCallback.onReceiveValue(null)
            return true
        }
        val mimeTypes = sanitizeAcceptTypes(params?.acceptTypes).ifEmpty { DEFAULT_ACCEPT_TYPES }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (mimeTypes.size == 1) mimeTypes[0] else "*/*"
            if (mimeTypes.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
            putExtra(
                Intent.EXTRA_ALLOW_MULTIPLE,
                params?.mode == FileChooserParams.MODE_OPEN_MULTIPLE,
            )
        }
        pending = filePathCallback
        try {
            picker.launch(intent)
        } catch (_: ActivityNotFoundException) {
            takePending()?.onReceiveValue(null)
            onNotice(activity.getString(R.string.notice_picker_unavailable))
        } catch (_: RuntimeException) {
            takePending()?.onReceiveValue(null)
            onNotice(activity.getString(R.string.notice_picker_unavailable))
        }
        return true
    }

    fun onDestroy() {
        takePending()?.onReceiveValue(null)
    }

    @Synchronized
    private fun takePending(): ValueCallback<Array<Uri>>? {
        val p = pending
        pending = null
        return p
    }

    companion object {
        private const val MAX_ITEMS = 10
        private val MIME_RE = Regex("^[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+*-]{1,70}$")
        private val BLOCKED_UPLOAD_MIMES = setOf("text/html", "application/xhtml+xml", "image/svg+xml")
        private val DEFAULT_ACCEPT_TYPES = arrayOf(
            "image/*", "application/pdf", "text/plain", "text/markdown", "text/csv",
            "application/json", "application/zip", "application/octet-stream",
        )

        internal fun sanitizeAcceptTypes(raw: Array<out String>?): Array<String> =
            raw.orEmpty()
                .flatMap { it.split(',') }
                .map { it.trim().lowercase() }
                .filter { MIME_RE.matches(it) && it !in BLOCKED_UPLOAD_MIMES }
                .distinct()
                .take(12)
                .toTypedArray()
    }
}
