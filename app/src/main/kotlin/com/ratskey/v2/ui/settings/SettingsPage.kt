package com.ratskey.v2.ui.settings

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.widget.LinearLayout
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome

/** Feature-owned page state with only settings view/prefs primitives shared. */
internal abstract class SettingsPage(
    protected val activity: Activity,
    protected val chrome: SettingsChrome,
    protected val body: LinearLayout,
) {
    protected val prefs = activity.getSharedPreferences("keyboard_preferences", Context.MODE_PRIVATE)

    abstract fun render()
    open fun resume() = Unit
    open fun pause() = Unit
    open fun windowFocused() = Unit

    protected fun label(res: Int) = activity.getString(res)

    protected fun button(label: String, action: () -> Unit) = chrome.button(label, action = action).apply {
        background = chrome.ripple(chrome.tokens.contentSurface, 0)
    }

    protected fun toggle(key: String, label: String, default: Boolean) =
        chrome.toggle(label, prefs.getBoolean(key, default)) {
            prefs.edit().putBoolean(key, it).apply()
        }
}

/** Account for edge-to-edge system bars without double-adding the original page padding. */
internal fun View.applySettingsInsets(
    chrome: SettingsChrome,
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
    includeIme: Boolean = false,
) {
    if (Build.VERSION.SDK_INT >= 30) {
        setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val keyboard = if (includeIme) insets.getInsets(WindowInsets.Type.ime()).bottom else 0
            view.setPadding(
                chrome.dp(left) + bars.left,
                chrome.dp(top) + bars.top,
                chrome.dp(right) + bars.right,
                chrome.dp(bottom) + maxOf(bars.bottom, keyboard),
            )
            insets
        }
    }
}
