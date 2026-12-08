package app.claudewrapper.locked.web

import android.app.Activity
import android.content.DialogInterface
import android.net.Uri
import android.os.SystemClock
import android.text.InputFilter
import android.text.InputType
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import app.claudewrapper.locked.R
import app.claudewrapper.locked.policy.JsDialogPolicy

/**
 * Guarded WebChromeClient (F-15):
 * - Rate-limited JS dialogs titled only with canonical verified host; bounded message/prompt length.
 * - Every suppressed, cancelled, dismissed, paused, or destroyed dialog completes `JsResult.cancel()`.
 * - WebView permissions (mic/camera/midi/protected-media) and geolocation prompts are always denied.
 * - Console messages are never mirrored to logs (F-08).
 */
open class GuardedWebChromeClient(
    private val activity: Activity,
    private val allowFileUploads: Boolean,
    private val verifiedDialogHost: (String) -> Boolean,
    private val onShowFileChooser: ((ValueCallback<Array<Uri>>?, FileChooserParams?) -> Boolean)?,
    private val onNotice: (String) -> Unit,
    private val dialogPolicy: JsDialogPolicy = JsDialogPolicy(),
) : WebChromeClient() {

    private var activeDialog: AlertDialog? = null
    private var activeResult: JsResult? = null
    private var activePrompt: JsPromptResult? = null
    private var resultCompleted = false
    private var lastSuppressionNoticeMs = -30_000L
    private var consoleCount = 0L

    override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult): Boolean =
        handleSimple(view?.url ?: url, message, result, Mode.ALERT)

    override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult): Boolean =
        handleSimple(view?.url ?: url, message, result, Mode.CONFIRM)

    override fun onJsBeforeUnload(view: WebView?, url: String?, message: String?, result: JsResult): Boolean =
        handleSimple(view?.url ?: url, message, result, Mode.BEFORE_UNLOAD)

    override fun onJsPrompt(
        view: WebView?,
        url: String?,
        message: String?,
        defaultValue: String?,
        result: JsPromptResult,
    ): Boolean {
        val pageUrl = view?.url ?: url
        return when (val d = dialogPolicy.evaluate(pageUrl, message, SystemClock.elapsedRealtime(), verifiedDialogHost)) {
            is JsDialogPolicy.Decision.Cancel -> {
                result.cancel()
                notifySuppressed(pageUrl)
                true
            }
            is JsDialogPolicy.Decision.Show -> {
                cancelPendingDialog()
                activeResult = result
                activePrompt = result
                resultCompleted = false
                val input = EditText(activity).apply {
                    hint = activity.getString(R.string.js_dialog_prompt_hint)
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    filters = arrayOf(InputFilter.LengthFilter(MAX_PROMPT_CHARS))
                    setText((defaultValue ?: "").take(MAX_PROMPT_CHARS))
                }
                val dialog = AlertDialog.Builder(activity)
                    .setTitle(activity.getString(R.string.js_dialog_title, d.canonicalHost))
                    .setMessage(d.boundedMessage)
                    .setView(input)
                    .setPositiveButton(R.string.js_dialog_ok) { _, _ ->
                        completeOnce { result.confirm(input.text?.toString()?.take(MAX_PROMPT_CHARS) ?: "") }
                    }
                    .setNegativeButton(R.string.js_dialog_cancel) { _, _ -> completeOnce { result.cancel() } }
                    .setOnCancelListener { completeOnce { result.cancel() } }
                    .create()
                attachLifecycle(dialog, result)
                dialog.show()
                true
            }
        }
    }

    private enum class Mode { ALERT, CONFIRM, BEFORE_UNLOAD }

    private fun handleSimple(pageUrl: String?, message: String?, result: JsResult, mode: Mode): Boolean {
        return when (val d = dialogPolicy.evaluate(pageUrl, message, SystemClock.elapsedRealtime(), verifiedDialogHost)) {
            is JsDialogPolicy.Decision.Cancel -> {
                result.cancel()
                notifySuppressed(pageUrl)
                true
            }
            is JsDialogPolicy.Decision.Show -> {
                cancelPendingDialog()
                activeResult = result
                activePrompt = null
                resultCompleted = false
                val builder = AlertDialog.Builder(activity)
                    .setTitle(activity.getString(R.string.js_dialog_title, d.canonicalHost))
                    .setMessage(d.boundedMessage)
                    .setPositiveButton(R.string.js_dialog_ok) { _, _ -> completeOnce { result.confirm() } }
                    .setOnCancelListener { completeOnce { result.cancel() } }
                if (mode == Mode.CONFIRM) {
                    builder.setNegativeButton(R.string.js_dialog_cancel) { _, _ -> completeOnce { result.cancel() } }
                }
                val dialog = builder.create()
                attachLifecycle(dialog, result)
                dialog.show()
                true
            }
        }
    }

    private fun attachLifecycle(dialog: AlertDialog, result: JsResult) {
        activeDialog = dialog
        dialog.setOnDismissListener(DialogInterface.OnDismissListener {
            completeOnce { result.cancel() }
            if (activeDialog === dialog) {
                activeDialog = null
                activeResult = null
                activePrompt = null
                dialogPolicy.onDialogFinished()
            }
        })
    }

    private fun completeOnce(block: () -> Unit) {
        if (resultCompleted) return
        resultCompleted = true
        runCatching { block() }
    }

    private fun notifySuppressed(pageUrl: String?) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastSuppressionNoticeMs < 30_000L) return
        lastSuppressionNoticeMs = now
        val host = (app.claudewrapper.locked.policy.ParsedUrl.parse(pageUrl) as? app.claudewrapper.locked.policy.ParsedUrl.Https)?.host
            ?: "page"
        onNotice(activity.getString(R.string.notice_js_dialog_suppressed, host))
    }

    fun onPageChanged() {
        cancelPendingDialog()
        dialogPolicy.onPageChanged()
    }

    /** Call from Activity onStop / WebView teardown so no renderer waits on a dead Activity. */
    fun cancelPendingDialog() {
        val res = activeResult
        val prompt = activePrompt
        completeOnce {
            prompt?.cancel()
            if (prompt == null) res?.cancel()
        }
        activeDialog?.dismiss()
        activeDialog = null
        activeResult = null
        activePrompt = null
        dialogPolicy.onTeardown()
    }

    override fun onPermissionRequest(request: PermissionRequest) {
        request.deny()
    }

    override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
        callback?.invoke(origin, false, false)
    }

    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
        consoleCount++
        return true
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?,
    ): Boolean {
        if (!allowFileUploads || onShowFileChooser == null) {
            filePathCallback?.onReceiveValue(null)
            return true
        }
        return onShowFileChooser.invoke(filePathCallback, fileChooserParams)
    }

    companion object {
        private const val MAX_PROMPT_CHARS = 1_000
    }
}
