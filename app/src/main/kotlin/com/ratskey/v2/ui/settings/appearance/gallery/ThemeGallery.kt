package com.ratskey.v2.ui.settings.appearance.gallery

import android.content.Context
import android.content.SharedPreferences
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.ratskey.v2.R
import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.layout.KeyboardSelection
import com.ratskey.v2.ui.KeyboardTypography
import com.ratskey.v2.ui.settings.appearance.preview.KeyboardPreviewCache
import com.ratskey.v2.ui.settings.appearance.preview.KeyboardPreviewView
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome
import com.ratskey.v2.ui.settings.designsystem.SettingsGlyph
import com.ratskey.v2.ui.settings.designsystem.SettingsIcon

/** Theme-library presentation only. Selection/editing/activation remains owned by the caller. */
internal class ThemeGallery(
    private val context: Context,
    private val chrome: SettingsChrome,
    private val cache: KeyboardPreviewCache,
    private val selection: KeyboardSelection.State,
    private val prefs: SharedPreferences,
    private val heightStep: Int,
    private val activeName: String,
) {
    companion object {
        /** Leave room for readable profile labels even after the card's inner padding. */
        fun columnsFor(widthDp: Int, fontScale: Float): Int =
            if (widthDp < 320 || fontScale >= 1.3f) 1 else 2
    }

    private val columns = columnsFor(context.resources.configuration.screenWidthDp - 24,
        context.resources.configuration.fontScale)

    fun addActions(parent: LinearLayout, onCreate: () -> Unit, onRandomize: () -> Unit) {
        val create = chrome.button(context.getString(R.string.theme_create_custom_profile), action = onCreate)
        val randomize = chrome.button(context.getString(R.string.theme_randomize_appearance), action = onRandomize)
        if (columns == 1) {
            parent.addView(create, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = chrome.dp(6) })
            parent.addView(randomize, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = chrome.dp(6) })
        } else {
            val row = chrome.row().apply { gravity = Gravity.TOP }
            row.addView(create, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = chrome.dp(6) })
            row.addView(randomize, LinearLayout.LayoutParams(0, -2, 1f))
            parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = chrome.dp(6) })
        }
    }

    fun addGroup(
        parent: LinearLayout,
        headingRes: Int,
        profiles: List<KeyboardTheme>,
        custom: Boolean,
        onProfile: (KeyboardTheme, Boolean) -> Unit,
    ) {
        parent.addView(chrome.heading(context.getString(headingRes), 18f).apply {
            setPaddingRelative(chrome.dp(4), chrome.dp(12), chrome.dp(4), chrome.dp(8))
        })
        if (profiles.isEmpty()) {
            if (custom) parent.addView(chrome.text(context.getString(R.string.theme_empty_custom_profiles), 14f, muted = true))
            return
        }
        profiles.chunked(columns).forEach { themes ->
            val row = chrome.row().apply { gravity = Gravity.TOP }
            themes.forEachIndexed { index, theme ->
                row.addView(card(theme) { onProfile(theme, custom) },
                    LinearLayout.LayoutParams(0, -2, 1f).apply {
                        if (columns > 1 && index == 0) marginEnd = chrome.dp(8)
                    })
            }
            // Preserve the same card size in an incomplete row rather than stretching a single theme.
            repeat(columns - themes.size) { row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
            parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = chrome.dp(8) })
        }
    }

    private fun card(theme: KeyboardTheme, onOpen: () -> Unit): LinearLayout {
        val selected = theme.name == activeName
        val preview = KeyboardPreviewView(context, cache, miniature = true).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            show(theme, selection, KeyboardTypography.read(prefs, theme.appearance.typography), heightStep)
        }
        return chrome.column().apply {
            val tokens = chrome.tokens
            background = chrome.ripple(tokens.contentSurface,
                stroke = if (selected) tokens.highlightText else tokens.border)
            clipToOutline = true
            setPadding(chrome.dp(7), chrome.dp(7), chrome.dp(7), chrome.dp(4))
            minimumHeight = chrome.dp(48)
            isSelected = selected
            isFocusable = true
            contentDescription = context.getString(
                if (selected) R.string.theme_profile_active_description else R.string.theme_profile_description,
                theme.name,
            )
            setOnClickListener { onOpen() }
            addView(preview, LinearLayout.LayoutParams(-1, -2))
            addView(chrome.row().apply {
                minimumHeight = chrome.dp(44)
                addView(chrome.text(theme.name, 14f).apply {
                    setPaddingRelative(chrome.dp(4), chrome.dp(4), chrome.dp(4), chrome.dp(4))
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    // The card already exposes the untruncated name and selected state.
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(0, -2, 1f))
                if (selected) addView(ImageView(context).apply {
                    setImageDrawable(SettingsGlyph(SettingsIcon.CHECK, tokens.highlightText, chrome.dp(20)))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(chrome.dp(24), chrome.dp(24)))
            }, LinearLayout.LayoutParams(-1, -2))
        }
    }
}
