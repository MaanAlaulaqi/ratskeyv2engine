package com.ratskey.v2.ui.settings.system

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import com.ratskey.v2.R
import com.ratskey.v2.ime.RatsKeyIme

internal enum class KeyboardSetupState(val titleRes: Int, val descriptionRes: Int) {
    ACTIVE(R.string.settings_ime_active, R.string.settings_ime_active_note),
    ENABLED(R.string.settings_ime_enabled, R.string.settings_ime_enabled_note),
    DISABLED(R.string.settings_ime_setup_required, R.string.settings_ime_setup_required_note),
}

/** Shared platform status/action owner; dashboard and system settings choose their own presentation. */
internal class KeyboardSetupStatus(private val activity: Activity, private val onState: (KeyboardSetupState) -> Unit) {
    private val component = ComponentName(activity, RatsKeyIme::class.java)
    private val manager = activity.getSystemService(InputMethodManager::class.java)
    private var observing = false
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (observing) refresh()
        }
    }

    private fun isRatsKey(id: String?) = id != null && ComponentName.unflattenFromString(id) == component

    fun refresh() {
        val enabled = manager.enabledInputMethodList.any { isRatsKey(it.id) }
        val active = isRatsKey(Settings.Secure.getString(activity.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD))
        onState(when {
            enabled && active -> KeyboardSetupState.ACTIVE
            enabled -> KeyboardSetupState.ENABLED
            else -> KeyboardSetupState.DISABLED
        })
    }

    fun resume() {
        if (!observing) {
            observing = true
            listOf(Settings.Secure.DEFAULT_INPUT_METHOD, Settings.Secure.ENABLED_INPUT_METHODS).forEach { key ->
                activity.contentResolver.registerContentObserver(Settings.Secure.getUriFor(key), false, observer)
            }
        }
        refresh()
    }

    fun pause() {
        if (!observing) return
        observing = false
        activity.contentResolver.unregisterContentObserver(observer)
    }

    fun enable() = activity.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))

    fun select() = manager.showInputMethodPicker()
}
