package com.ratskey.v2.ui.settings.dashboard

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.PopupWindow
import android.widget.LinearLayout
import android.widget.ScrollView
import com.ratskey.v2.R
import com.ratskey.v2.ui.settings.SettingsCategoryActivity
import com.ratskey.v2.ui.settings.applySettingsInsets
import com.ratskey.v2.ui.FieldConfigurationActivity
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome
import com.ratskey.v2.ui.settings.designsystem.SettingsGlyph
import com.ratskey.v2.ui.settings.designsystem.SettingsIcon
import com.ratskey.v2.ui.settings.designsystem.SettingsTokens
import com.ratskey.v2.ui.settings.system.KeyboardSetupState
import com.ratskey.v2.ui.settings.system.KeyboardSetupStatus

/** Dashboard owns navigation and the test panel. Feature pages own detailed preferences. */
open class SettingsDashboardActivity : Activity() {
    private lateinit var chrome: SettingsChrome
    private lateinit var statusCard: LinearLayout
    private lateinit var testPanel: TestInputPanel
    private var modeMenu: PopupWindow? = null
    private val prefs by lazy { getSharedPreferences("keyboard_preferences", MODE_PRIVATE) }
    private var shownStatus: KeyboardSetupState? = null
    private val status by lazy { KeyboardSetupStatus(this, ::renderStatus) }

    override fun onCreate(state: Bundle?) {
        SettingsChrome.applyActivityTheme(this)
        super.onCreate(state)
        SettingsChrome.applySystemBars(this)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        chrome = SettingsChrome(this)
        val root = chrome.column().apply {
            setPadding(chrome.dp(16), chrome.dp(12), chrome.dp(16), chrome.dp(12))
            setBackgroundColor(chrome.tokens.background)
            isFocusableInTouchMode = true
        }
        val panel = chrome.column().apply {
            setPadding(0, chrome.dp(4), 0, chrome.dp(8))
            setBackgroundColor(chrome.tokens.background)
            isFocusableInTouchMode = true
        }
        panel.addView(chrome.row().apply {
            addView(chrome.heading(getString(R.string.settings_dashboard_title), 30f),
                LinearLayout.LayoutParams(0, -2, 1f))
            addView(ImageButton(this@SettingsDashboardActivity).apply {
                contentDescription = getString(R.string.settings_mode_switch_label)
                background = chrome.ripple(chrome.tokens.background)
                setImageDrawable(SettingsGlyph(
                    if (chrome.tokens.isDark) SettingsIcon.SUN else SettingsIcon.MOON,
                    chrome.tokens.highlightText, chrome.dp(24)))
                setOnClickListener { setMode(if (chrome.tokens.isDark) "light" else "dark") }
                setOnLongClickListener { showModeMenu(this); true }
            }, LinearLayout.LayoutParams(chrome.dp(48), chrome.dp(48)))
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = chrome.gap })
        statusCard = chrome.card(panel)
        renderStatus(KeyboardSetupState.DISABLED)
        status.refresh()

        val categories = chrome.card(panel)
        fun category(route: SettingsCategoryActivity.Category) {
            chrome.addRow(categories, chrome.category(getString(route.titleRes), getString(route.subtitleRes), route.icon) {
                startActivity(SettingsCategoryActivity.intent(this, route))
            })
        }
        category(SettingsCategoryActivity.Category.LANGUAGE)
        category(SettingsCategoryActivity.Category.TYPING)
        chrome.addRow(categories, chrome.category(
            getString(R.string.field_per_text_field_type_configuration),
            getString(R.string.settings_category_fields_note), SettingsIcon.FIELD,
        ) { startActivity(Intent(this, FieldConfigurationActivity::class.java)) })
        category(SettingsCategoryActivity.Category.APPEARANCE)
        category(SettingsCategoryActivity.Category.FEEDBACK)
        category(SettingsCategoryActivity.Category.SYSTEM)
        category(SettingsCategoryActivity.Category.ABOUT)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(chrome.tokens.background)
            addView(panel)
        }
        // Pin the test card above the keyboard. The dashboard alone scrolls when
        // the IME opens, so switching test modes never strands the other editor offscreen.
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val compact = resources.configuration.screenHeightDp < 560 || resources.configuration.fontScale > 1.2f
        testPanel = TestInputPanel(this, chrome, if (compact) panel else root)
        root.applySettingsInsets(chrome, 16, 12, 16, 12, includeIme = true)
        setContentView(root)
        chrome.styleTree(root)
        root.requestFocus()
    }

    private fun renderStatus(state: KeyboardSetupState) {
        if (shownStatus == state) return
        shownStatus = state
        statusCard.removeAllViews()
        statusCard.visibility = if (state == KeyboardSetupState.ACTIVE) View.GONE else View.VISIBLE
        if (state == KeyboardSetupState.ACTIVE) return
        statusCard.addView(chrome.row().apply {
            addView(chrome.heading(getString(state.titleRes)).apply {
                setTextColor(chrome.tokens.highlightText)
            }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        statusCard.addView(chrome.text(getString(state.descriptionRes), 13f, muted = true))
        when (state) {
            KeyboardSetupState.DISABLED -> chrome.addRow(statusCard, chrome.button(getString(R.string.settings_enable_keyboard)) { status.enable() })
            KeyboardSetupState.ENABLED -> chrome.addRow(statusCard, chrome.button(getString(R.string.keyboard_select)) { status.select() })
            KeyboardSetupState.ACTIVE -> Unit // System & privacy retains both platform actions.
        }
    }

    private fun setMode(mode: String) {
        modeMenu?.dismiss()
        if (prefs.getString(SettingsTokens.DARK_MODE, "dark") == mode) return
        prefs.edit().putString(SettingsTokens.DARK_MODE, mode).apply()
        recreate()
    }

    private fun showModeMenu(anchor: View) {
        modeMenu?.dismiss()
        val current = prefs.getString(SettingsTokens.DARK_MODE, "dark")
        val menu = chrome.column().apply {
            setPadding(chrome.gap, chrome.gap, chrome.gap, chrome.gap)
            listOf("light" to R.string.settings_mode_light, "dark" to R.string.settings_mode_dark,
                "system" to R.string.settings_mode_system).forEachIndexed { index, (mode, label) ->
                addView(chrome.button(getString(label), selected = current == mode) { setMode(mode) },
                    LinearLayout.LayoutParams(-1, -2).apply { if (index > 0) topMargin = chrome.gap })
            }
        }
        modeMenu = PopupWindow(menu, chrome.dp(208), -2, true).apply {
            setBackgroundDrawable(chrome.surface(chrome.tokens.dialogSurface, stroke = chrome.tokens.border))
            elevation = chrome.dp(4).toFloat()
            isOutsideTouchable = true
            setOnDismissListener { modeMenu = null }
            showAsDropDown(anchor, 0, chrome.gap, Gravity.END)
        }
    }

    // Instrumentation and the visible mode chips reveal the same two real editors.
    internal fun showTestEditor(edit: EditText) = testPanel.showEditor(edit)

    override fun onResume() {
        super.onResume()
        if (chrome.tokens != SettingsTokens.forContext(this)) {
            recreate()
            return
        }
        status.resume()
    }

    override fun onPause() {
        modeMenu?.dismiss()
        status.pause()
        super.onPause()
    }

    override fun onStop() {
        testPanel.clearDummyPassword()
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::statusCard.isInitialized) status.refresh()
    }
}
