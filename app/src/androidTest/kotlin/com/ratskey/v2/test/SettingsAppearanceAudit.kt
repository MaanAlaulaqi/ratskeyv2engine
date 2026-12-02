package com.ratskey.v2.test

import android.accessibilityservice.AccessibilityService
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.ratskey.v2.R
import com.ratskey.v2.data.ThemeStore
import com.ratskey.v2.ui.SetupActivity
import com.ratskey.v2.ui.settings.designsystem.SettingsTokens

/** Drives the dashboard theme mode and accent chooser through their real visible controls. */
internal object SettingsAppearanceAudit {
    fun run(instrumentation: Instrumentation, report: StringBuilder) {
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("keyboard_preferences", 0)
        val keys = arrayOf(SettingsTokens.DARK_MODE, SettingsTokens.CUSTOM_ACCENT, SettingsTokens.FOLLOW_THEME_ACCENT)
        val initial = prefs.all.filterKeys { it in keys }
        val beforeTheme = ThemeStore(context).active()
        val ui = Ui(instrumentation)
        val automation = instrumentation.uiAutomation
        val info = automation.serviceInfo
        info.flags = info.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo = info

        fun setMode(value: String) = check(prefs.getString(SettingsTokens.DARK_MODE, "") == value)
        fun label(res: Int) = context.getString(res)

        try {
            prefs.edit().putString(SettingsTokens.DARK_MODE, "dark")
                .putBoolean(SettingsTokens.FOLLOW_THEME_ACCENT, false)
                .remove(SettingsTokens.CUSTOM_ACCENT).commit()
            instrumentation.startActivitySync(Intent(context, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            ui.click(label(R.string.settings_mode_switch_label))
            ui.await("light mode persisted") { prefs.getString(SettingsTokens.DARK_MODE, "") == "light" }
            check(!SettingsTokens.forContext(context).isDark)
            ui.click(label(R.string.settings_mode_switch_label), longPress = true)
            ui.click(label(R.string.settings_mode_system))
            ui.await("system mode persisted") { prefs.getString(SettingsTokens.DARK_MODE, "") == "system" }
            ui.click(label(R.string.settings_mode_switch_label), longPress = true)
            ui.click(label(R.string.settings_mode_dark))
            ui.await("dark mode persisted") { prefs.getString(SettingsTokens.DARK_MODE, "") == "dark" }
            setMode("dark")
            check(SettingsTokens.forContext(context).isDark)

            ui.click(label(R.string.appearance_title))
            ui.click(label(R.string.settings_accent_custom))
            ui.edit("ABCDE0")
            ui.click(label(R.string.action_cancel))
            check(!prefs.contains(SettingsTokens.CUSTOM_ACCENT)) { "Cancelling a color draft changed settings" }
            ui.click(label(R.string.settings_accent_custom))
            ui.edit("AB12CD")
            ui.click(label(R.string.action_apply))
            ui.await("custom accent committed") { prefs.getInt(SettingsTokens.CUSTOM_ACCENT, 0) == 0xffab12cd.toInt() }
            check(!prefs.getBoolean(SettingsTokens.FOLLOW_THEME_ACCENT, true))
            check(SettingsTokens.forContext(context).accent == 0xffab12cd.toInt())
            ui.click(label(R.string.settings_accent_match))
            ui.await("match keyboard accent persisted") { prefs.getBoolean(SettingsTokens.FOLLOW_THEME_ACCENT, false) }
            check(SettingsTokens.forContext(context).accent == (beforeTheme.accent or 0xff000000.toInt()))
            check(prefs.getInt(SettingsTokens.CUSTOM_ACCENT, 0) == 0xffab12cd.toInt()) { "Matching erased the custom color" }

            ui.click(label(R.string.settings_accent_custom))
            ui.click(label(R.string.action_cancel))
            check(prefs.getBoolean(SettingsTokens.FOLLOW_THEME_ACCENT, false)) { "Cancelling custom choice changed match mode" }
            check(ThemeStore(context).active() == beforeTheme) { "Chrome styling changed the keyboard's theme" }
            report.appendLine("PASS dashboard quick and long-press appearance modes; custom accent exact RGB, Cancel, match and unchanged keyboard theme")
        } finally {
            automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            instrumentation.waitForIdleSync()
            automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            instrumentation.waitForIdleSync()
            prefs.edit().apply {
                keys.forEach { key ->
                    when (val value = initial[key]) {
                        is Boolean -> putBoolean(key, value)
                        is Int -> putInt(key, value)
                        is String -> putString(key, value)
                        else -> remove(key)
                    }
                }
            }.commit()
        }
    }

    private class Ui(private val instrumentation: Instrumentation) {
        private fun walk(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
            yield(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { yieldAll(walk(it)) }
        }

        private fun nodes() = instrumentation.uiAutomation.windows
            .sortedByDescending { it.layer }.asSequence()
            .mapNotNull { it.root }
            .filter { it.packageName?.toString() == instrumentation.targetContext.packageName }
            .flatMap(::walk)
            .filter { it.isVisibleToUser }

        private fun matches(node: AccessibilityNodeInfo, label: String) =
            listOfNotNull(node.text, node.contentDescription).any {
                it.toString().equals(label, ignoreCase = true) || it.toString().startsWith("$label,", ignoreCase = true)
            }

        fun await(description: String, predicate: () -> Boolean) {
            val deadline = SystemClock.uptimeMillis() + 15_000
            while (SystemClock.uptimeMillis() < deadline) {
                if (predicate()) {
                    instrumentation.waitForIdleSync()
                    return
                }
                SystemClock.sleep(100)
            }
            error("Timed out waiting for $description; visible: ${nodes().take(40).map { it.text ?: it.contentDescription }.toList()}")
        }

        fun click(label: String, longPress: Boolean = false) {
            var forward = true
            await("click $label") {
                val found = nodes().filter { matches(it, label) }.any { node ->
                    var current: AccessibilityNodeInfo? = node
                    while (current != null) {
                        if (longPress && current.isLongClickable && current.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return@any true
                        if (!longPress && current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return@any true
                        current = current.parent
                    }
                    false
                }
                if (found) return@await true
                val scroll = nodes().firstOrNull {
                    it.isScrollable && it.className?.toString() == "android.widget.ScrollView"
                }
                if (scroll?.performAction(if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                        else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) != true) forward = !forward
                false
            }
        }

        fun edit(value: String) = await("edit accent") {
            nodes().firstOrNull { it.isEditable }?.performAction(
                AccessibilityNodeInfo.ACTION_SET_TEXT,
                Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
            ) == true
        }
    }
}
