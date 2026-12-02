package com.ratskey.v2.ui.settings.about

import android.app.Activity
import android.content.pm.ApplicationInfo
import android.os.Build
import android.widget.LinearLayout
import com.ratskey.v2.R
import com.ratskey.v2.ui.settings.SettingsPage
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome

/** Displays the actual installed package version, including development flavors. */
internal class AboutSettingsPage(
    activity: Activity,
    chrome: SettingsChrome,
    body: LinearLayout,
) : SettingsPage(activity, chrome, body) {
    @Suppress("DEPRECATION")
    override fun render() {
        val info = activity.packageManager.getPackageInfo(activity.packageName, 0)
        val versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        val debug = activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        chrome.card(body).apply {
            addView(chrome.heading(activity.applicationInfo.loadLabel(activity.packageManager).toString(), 26f))
            addView(chrome.text(label(R.string.settings_v2_offline_two_finger_typing), 14f, muted = true))
            chrome.addRow(this, chrome.text(activity.getString(R.string.settings_about_version, info.versionName ?: "—")))
            chrome.addRow(this, chrome.text(activity.getString(R.string.settings_about_build, versionCode,
                label(if (debug) R.string.settings_about_debug else R.string.settings_about_release))))
        }
        chrome.card(body, label(R.string.settings_about_privacy_heading)).apply {
            addView(chrome.text(label(R.string.settings_about_privacy_note), 14f, muted = true))
        }
    }
}
