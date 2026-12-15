package app.oyster.terminal.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.oyster.terminal.Settings
import app.oyster.terminal.session.TerminalService
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

/**
 * Connects the on-screen [TerminalView] to the sessions in [TerminalService] and to the
 * extra-keys row. One per activity.
 */
class TerminalController(private val context: Context, private val settings: Settings) :
    TerminalViewClient, TerminalSessionClient {

    var view: TerminalView? = null
    var service: TerminalService? = null

    /** Sticky modifiers from the extra-keys row; they apply to the next key, then release. */
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)

    fun applyFontSize() {
        val px = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, settings.fontSizeSp.toFloat(), context.resources.displayMetrics,
        ).toInt()
        view?.setTextSize(px)
    }

    fun showKeyboard() {
        val v = view ?: return
        v.requestFocus()
        val imm = context.getSystemService(InputMethodManager::class.java)
        if (!imm.showSoftInput(v, 0)) {
            // Focus can land a frame later inside Compose; try once more after layout.
            v.post { v.requestFocus(); imm.showSoftInput(v, 0) }
        }
    }

    fun hideKeyboard() {
        val v = view ?: return
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0)
    }

    /** Sends a special key (arrows, Esc, Tab...) as if typed on a hardware keyboard. */
    fun sendKey(keyCode: Int) {
        val v = view ?: return
        var meta = 0
        if (ctrl) meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (alt) meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        ctrl = false
        alt = false
        val now = SystemClock.uptimeMillis()
        v.onKeyDown(keyCode, KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        v.onKeyUp(keyCode, KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta))
    }

    /** Types a character; a pending Ctrl/Alt from the extra keys applies to it. */
    fun sendText(text: String) {
        val v = view ?: return
        text.codePoints().forEach { v.inputCodePoint(0, it, false, false) }
    }

    // ---- TerminalViewClient ------------------------------------------------------------------

    override fun onScale(scale: Float): Float {
        if (scale < 0.9f || scale > 1.1f) {
            val next = settings.fontSizeSp + if (scale > 1f) 1 else -1
            settings.fontSizeSp = next.coerceIn(Settings.MIN_FONT_SP, Settings.MAX_FONT_SP)
            applyFontSize()
            return 1.0f
        }
        return scale
    }

    override fun onSingleTapUp(e: MotionEvent?) {
        // A tap inside the command being typed moves the cursor there.
        if (e != null) view?.moveCursorToTap(e)
        showKeyboard()
    }
    override fun shouldBackButtonBeMappedToEscape() = false
    // Many keyboards ignore "no text field" input and hold each word back as a suggestion
    // until space is pressed. Asking for character input makes every key reach the
    // terminal as soon as it is typed.
    override fun shouldEnforceCharBasedInput() = true
    override fun shouldUseCtrlSpaceWorkaround() = false
    override fun isTerminalViewSelected() = true
    override fun copyModeChanged(copyMode: Boolean) {}

    override fun onKeyDown(keyCode: Int, e: KeyEvent?, session: TerminalSession): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ENTER && !session.isRunning) {
            service?.dismissFinished(session)
            return true
        }
        return false
    }

    override fun onKeyUp(keyCode: Int, e: KeyEvent?) = false
    override fun onLongPress(event: MotionEvent?) = false

    override fun readControlKey(): Boolean = ctrl.also { if (it) ctrl = false }
    override fun readAltKey(): Boolean = alt.also { if (it) alt = false }
    override fun readShiftKey() = false
    override fun readFnKey() = false

    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession): Boolean {
        if (!session.isRunning && (codePoint == '\r'.code || codePoint == '\n'.code)) {
            service?.dismissFinished(session)
            return true
        }
        return false
    }

    private var foreground = false

    /** The cursor blinks while the app is on screen; the timer stops in the background. */
    fun setForeground(visible: Boolean) {
        foreground = visible
        updateBlinker()
    }

    override fun onEmulatorSet() = updateBlinker()

    private fun updateBlinker() {
        val v = view ?: return
        v.setTerminalCursorBlinkerRate(BLINK_MS)
        v.setTerminalCursorBlinkerState(foreground, false)
    }

    // ---- TerminalSessionClient (events forwarded by the service) ------------------------------

    override fun onTextChanged(changedSession: TerminalSession) {
        val v = view ?: return
        if (v.currentSession === changedSession) v.onScreenUpdated()
    }

    // Tabs follow titles and endings through OysterSession's own state.
    override fun onTitleChanged(changedSession: TerminalSession) {}

    override fun onSessionFinished(finishedSession: TerminalSession) = onTextChanged(finishedSession)

    override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
        if (text.isNullOrEmpty()) return
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Terminal", text))
        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }

    override fun onPasteTextFromClipboard(session: TerminalSession?) {
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip ?: return
        val text = clip.getItemAt(0)?.coerceToText(context)?.toString() ?: return
        session?.emulator?.paste(text)
    }

    override fun onBell(session: TerminalSession) {
        if (settings.bellVibrates) view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    override fun onColorsChanged(session: TerminalSession) { view?.invalidate() }
    override fun onTerminalCursorStateChange(state: Boolean) {}
    override fun setTerminalShellPid(session: TerminalSession, pid: Int) {}
    override fun getTerminalCursorStyle(): Int? = null

    override fun logError(tag: String?, message: String?) { Log.e(tag, message ?: "") }
    override fun logWarn(tag: String?, message: String?) { Log.w(tag, message ?: "") }
    override fun logInfo(tag: String?, message: String?) {}
    override fun logDebug(tag: String?, message: String?) {}
    override fun logVerbose(tag: String?, message: String?) {}
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) { Log.e(tag, message, e) }
    override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag, "error", e) }
    override fun hasLogLevelDebug() = false
    override fun hasLogLevelVerbose() = false

    private companion object {
        const val BLINK_MS = 530
    }
}
