package com.ratskey.v2.ui.settings.dashboard

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Rect
import android.os.Build
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import com.ratskey.v2.R
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome

/** Two independent dummy editors, only one visible at a time. Never persist either field. */
internal class TestInputPanel(
    private val activity: Activity,
    private val chrome: SettingsChrome,
    parent: LinearLayout,
) {
    private enum class Mode { NORMAL, PASSWORD }

    private val card = chrome.card(parent)
    private val contents = chrome.column()
    private var mode = Mode.NORMAL
    private var expanded = false
    private val header: Button = chrome.button(activity.getString(R.string.settings_test_input)) {
        if (expanded) collapse() else show(mode)
    }
    private val normalButton = chrome.button(activity.getString(R.string.settings_test_normal)) { show(Mode.NORMAL) }
    private val passwordButton = chrome.button(activity.getString(R.string.settings_test_password)) { show(Mode.PASSWORD) }
    val normalEditor = editor(Mode.NORMAL)
    val passwordEditor = editor(Mode.PASSWORD)

    init {
        card.addView(header, LinearLayout.LayoutParams(-1, -2))
        card.addView(contents, LinearLayout.LayoutParams(-1, -2))
        contents.setPaddingRelative(chrome.dp(8), chrome.gap, chrome.dp(8), chrome.dp(8))
        contents.addView(chrome.row().apply {
            addView(normalButton, LinearLayout.LayoutParams(0, -2, 1f))
            addView(passwordButton, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = chrome.gap })
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = chrome.gap })
        contents.addView(normalEditor, LinearLayout.LayoutParams(-1, -2))
        contents.addView(passwordEditor, LinearLayout.LayoutParams(-1, -2))
        render()
    }

    private fun editor(mode: Mode) = EditText(activity).apply {
        id = if (mode == Mode.NORMAL) android.R.id.input else android.R.id.edit
        // The test panel is a transient sandbox, not a document or credentials form.
        isSaveEnabled = false
        isSaveFromParentEnabled = false
        if (Build.VERSION.SDK_INT >= 26) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        if (Build.VERSION.SDK_INT >= 30) importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
        hint = activity.getString(if (mode == Mode.NORMAL) R.string.settings_try_two_finger_swiping_here
            else R.string.settings_dummy_password_test)
        setTextColor(chrome.tokens.primaryText)
        setHintTextColor(chrome.tokens.mutedText)
        backgroundTintList = ColorStateList.valueOf(chrome.tokens.border)
        inputType = if (mode == Mode.NORMAL) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        if (mode == Mode.NORMAL) minLines = 2
        else imeOptions = imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        minHeight = chrome.dp(48)
    }

    private fun render() {
        contents.visibility = if (expanded) View.VISIBLE else View.GONE
        header.isSelected = expanded
        if (Build.VERSION.SDK_INT >= 30) {
            header.stateDescription = activity.getString(if (expanded) R.string.settings_test_expanded else R.string.settings_test_collapsed)
        }
        normalEditor.visibility = if (expanded && mode == Mode.NORMAL) View.VISIBLE else View.GONE
        passwordEditor.visibility = if (expanded && mode == Mode.PASSWORD) View.VISIBLE else View.GONE
        listOf(normalButton to Mode.NORMAL, passwordButton to Mode.PASSWORD).forEach { (button, target) ->
            val selected = mode == target
            button.isSelected = selected
            button.setTextColor(if (selected) chrome.tokens.highlightText else chrome.tokens.primaryText)
            button.background = chrome.ripple(
                if (selected) chrome.tokens.selectedSurface else chrome.tokens.contentSurface,
                stroke = if (selected) chrome.tokens.highlightText else null,
            )
        }
    }

    private fun show(target: Mode) {
        if (mode != target) {
            if (mode == Mode.PASSWORD) clearDummyPassword() else normalEditor.clearFocus()
            mode = target
        }
        expanded = true
        render()
        val editor = if (mode == Mode.NORMAL) normalEditor else passwordEditor
        // Reveal the field even on a small or keyboard-resized display without forcing focus.
        editor.post {
            if (editor.isShown) editor.requestRectangleOnScreen(Rect(0, 0, editor.width, editor.height), true)
        }
    }

    fun showEditor(editor: EditText) {
        when (editor) {
            normalEditor -> show(Mode.NORMAL)
            passwordEditor -> show(Mode.PASSWORD)
        }
    }

    private fun collapse() {
        val focused = if (normalEditor.isFocused) normalEditor else if (passwordEditor.isFocused) passwordEditor else null
        focused?.let {
            activity.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0)
            it.clearFocus()
        }
        clearDummyPassword()
        expanded = false
        render()
    }

    fun clearDummyPassword() {
        passwordEditor.clearFocus()
        passwordEditor.text?.clear()
    }
}
