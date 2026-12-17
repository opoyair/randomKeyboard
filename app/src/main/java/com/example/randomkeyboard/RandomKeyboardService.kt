package com.example.randomkeyboard

import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo

/**
 * Input method that shows a freshly shuffled layout each time it opens.
 *
 * Privacy: typed text is passed straight to the target app and never stored,
 * logged or sent anywhere. The app requests no permissions (no INTERNET).
 */
class RandomKeyboardService : InputMethodService(), RandomKeyboardView.Listener {

    private var keyboard: RandomKeyboardView? = null

    override fun onCreate() {
        super.onCreate()
        // Keep the keyboard out of screenshots and screen recordings.
        window.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onCreateInputView(): View =
        RandomKeyboardView(this, this).also { keyboard = it }

    // No full-screen "extract" view in landscape; the app's own field stays visible.
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // `restarting` = same field, text changed by the app: keep the layout stable while typing.
        if (!restarting) keyboard?.reset(modeFor(info))
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        keyboard?.clearState()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        keyboard = null
        super.onDestroy()
    }

    override fun onText(text: CharSequence) {
        currentInputConnection?.commitText(text, 1)
    }

    // A key event handles both a selection and surrogate pairs (emoji) correctly.
    override fun onDelete() = sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)

    override fun onEnter() {
        val ic = currentInputConnection ?: return
        val options = currentInputEditorInfo?.imeOptions ?: 0
        val action = options and EditorInfo.IME_MASK_ACTION
        val hasAction = (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0 &&
            action != EditorInfo.IME_ACTION_NONE &&
            action != EditorInfo.IME_ACTION_UNSPECIFIED
        if (hasAction) ic.performEditorAction(action) else sendKeyChar('\n')
    }

    private fun modeFor(info: EditorInfo): RandomKeyboardView.Mode =
        when (info.inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE -> RandomKeyboardView.Mode.NUMPAD
            else -> RandomKeyboardView.Mode.LETTERS
        }
}
