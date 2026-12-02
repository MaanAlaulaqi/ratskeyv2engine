package com.ratskey.v2.ui.settings.designsystem

import android.app.AlertDialog
import android.app.Activity
import android.content.res.Configuration
import android.os.Build
import android.view.WindowInsetsController
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.view.ViewGroup
import com.ratskey.v2.R
import com.ratskey.v2.data.ThemeStore
import android.widget.LinearLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import com.ratskey.v2.ui.shared.ColorContrast

/** Application settings colors deliberately do not participate in IME geometry or theme paint. */
internal data class SettingsTokens(val accent: Int = DEFAULT_ACCENT, val isDark: Boolean = true) {
    val background = if (isDark) 0xff09090b.toInt() else 0xfff8f8fa.toInt()
    val contentSurface = if (isDark) 0xff141416.toInt() else 0xffffffff.toInt()
    val controlSurface = if (isDark) 0xff1e1e20.toInt() else 0xfff0f0f3.toInt()
    val dialogSurface = if (isDark) 0xff1e1e1e.toInt() else 0xffffffff.toInt()
    val primaryText = if (isDark) 0xfffafafa.toInt() else 0xff18181b.toInt()
    val mutedText = if (isDark) 0xffa1a1aa.toInt() else 0xff51515a.toInt()
    val border = if (isDark) 0xff303036.toInt() else 0xffd4d4da.toInt()
    val pressedSurface = if (isDark) 0xff303036.toInt() else 0xffe5e5e9.toInt()
    val selectedSurface = ColorContrast.mix(accent, contentSurface, .09)
    // The selected color remains exact in storage. Only text is adjusted when
    // necessary for legibility rather than silently substituting a different hue.
    val highlightText = readableAccent(accent, primaryText,
        listOf(background, contentSurface, controlSurface, dialogSurface, selectedSurface, pressedSurface))
    val selectedText = highlightText

    companion object {
        const val CARD_RADIUS = 3.5f
        const val DIALOG_RADIUS = 6f
        const val ROW_HEIGHT = 48
        const val DEFAULT_ACCENT = 0xffff0095.toInt()
        const val FOLLOW_THEME_ACCENT = "settings_follow_theme_accent"
        const val CUSTOM_ACCENT = "settings_custom_accent"
        const val DARK_MODE = "settings_ui_mode"

        fun forContext(context: Context): SettingsTokens {
            val prefs = context.getSharedPreferences("keyboard_preferences", Context.MODE_PRIVATE)
            val dark = when (prefs.getString(DARK_MODE, "dark")) {
                "light" -> false
                "system" -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
                else -> true
            }
            val accent = if (prefs.getBoolean(FOLLOW_THEME_ACCENT, false))
                ThemeStore(context).active().accent else prefs.getInt(CUSTOM_ACCENT, DEFAULT_ACCENT)
            return from(accent, dark)
        }

        fun from(accent: Int?, dark: Boolean = true): SettingsTokens =
            SettingsTokens((accent ?: DEFAULT_ACCENT) or 0xff000000.toInt(), dark)

        private fun readableAccent(accent: Int, fallback: Int, backgrounds: List<Int>): Int {
            fun readable(value: Int) = backgrounds.all { ColorContrast.ratio(value, it) >= 4.5 }
            if (readable(accent)) return accent
            for (step in 1..20) {
                val adjusted = ColorContrast.mix(fallback, accent, step / 20.0)
                if (readable(adjusted)) return adjusted
            }
            return fallback
        }
    }
}

/** Small view factory; feature screens, not this class, own preference callbacks and state. */
internal class SettingsChrome(val context: Context, val tokens: SettingsTokens = SettingsTokens.forContext(context)) {
    companion object {
        private val PRESERVE_FONT = Any()
        fun preserveTypeface(view: View) { view.tag = PRESERVE_FONT }

        /** Settings-only native theme. The actual keyboard service never uses this. */
        fun applyActivityTheme(activity: Activity) {
            activity.setTheme(if (SettingsTokens.forContext(activity).isDark)
                android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
        }
        @Suppress("DEPRECATION")
        fun applySystemBars(activity: Activity) {
            val dark = SettingsTokens.forContext(activity).isDark
            // Initialize decor before requesting its controller; onCreate may precede setContentView.
            val decor = activity.window.decorView
            if (Build.VERSION.SDK_INT >= 30) {
                val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                decor.windowInsetsController?.setSystemBarsAppearance(if (dark) 0 else mask, mask)
            } else {
                val mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                    (if (Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
                decor.systemUiVisibility = (decor.systemUiVisibility and mask.inv()) or
                    (if (dark) 0 else mask)
            }
        }
    }

    fun dp(value: Number) = (value.toFloat() * context.resources.displayMetrics.density + .5f).toInt()
    val gap get() = dp(6)
    fun typeface(bold: Boolean = false) = SettingsTypography.face(context, bold)

    /** Native dialogs and feature-local controls may opt into the settings font. Do
     * not replace a deliberately selected specimen font or touch Canvas IME previews. */
    fun styleTree(root: View) {
        if (root.tag === PRESERVE_FONT) return
        if (root is TextView) {
            val old = root.typeface
            val style = old?.style ?: Typeface.NORMAL
            if (old == null || old == Typeface.DEFAULT || old == Typeface.DEFAULT_BOLD ||
                old == Typeface.SANS_SERIF || old == Typeface.create("sans-serif", style) ||
                old == Typeface.create("sans-serif-medium", style)) {
                root.typeface = typeface(style and Typeface.BOLD != 0)
            }
        }
        if (root is ViewGroup) for (i in 0 until root.childCount) styleTree(root.getChildAt(i))
    }
    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun row() = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
    }
    fun surface(color: Int, radius: Number = SettingsTokens.CARD_RADIUS, stroke: Int? = null) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat() * context.resources.displayMetrics.density
            stroke?.let { setStroke(1, it) }
        }
    fun ripple(color: Int, radius: Number = SettingsTokens.CARD_RADIUS, stroke: Int? = null) =
        RippleDrawable(ColorStateList.valueOf(tokens.pressedSurface), surface(color, radius, stroke), null)

    fun text(label: String, size: Float = 15f, muted: Boolean = false) = TextView(context).apply {
        text = label
        textSize = size
        typeface = typeface()
        setTextColor(if (muted) tokens.mutedText else tokens.primaryText)
        setPaddingRelative(dp(12), dp(6), dp(12), dp(6))
    }
    fun heading(label: String, size: Float = 16f) = text(label, size).apply {
        typeface = typeface(bold = true)
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }
    fun button(label: String, selected: Boolean = false, action: () -> Unit) = Button(context).apply {
        text = label
        isAllCaps = false
        typeface = typeface(bold = true)
        textSize = 15f
        minHeight = dp(SettingsTokens.ROW_HEIGHT)
        minimumHeight = dp(SettingsTokens.ROW_HEIGHT)
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        setPaddingRelative(dp(14), dp(4), dp(14), dp(4))
        setTextColor(if (selected) tokens.highlightText else tokens.primaryText)
        background = ripple(if (selected) tokens.selectedSurface else tokens.contentSurface,
            stroke = if (selected) tokens.accent else null)
        elevation = 0f
        stateListAnimator = null
        isSelected = selected
        setOnClickListener { action() }
    }
    fun toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) = Switch(context).apply {
        text = label
        isChecked = checked
        typeface = typeface()
        textSize = 15f
        minHeight = dp(SettingsTokens.ROW_HEIGHT)
        setPaddingRelative(dp(14), dp(5), dp(14), dp(5))
        setTextColor(tokens.primaryText)
        thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(tokens.accent, tokens.mutedText))
        trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(tokens.selectedSurface, tokens.controlSurface))
        setOnCheckedChangeListener { _, value -> onChange(value) }
    }
    fun card(parent: LinearLayout, title: String? = null): LinearLayout {
        if (title != null) parent.addView(heading(title).apply {
            setPaddingRelative(dp(4), dp(12), dp(4), dp(6))
        })
        return column().apply {
            background = surface(tokens.contentSurface, stroke = tokens.border)
            clipToOutline = true
            parent.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
    }
    fun addRow(card: LinearLayout, view: View) {
        if (card.childCount > 0) card.addView(View(context).apply { setBackgroundColor(tokens.border) },
            LinearLayout.LayoutParams(-1, 1).apply { marginStart = dp(14); marginEnd = dp(14) })
        card.addView(view, LinearLayout.LayoutParams(-1, -2))
    }
    fun appBar(title: String, backDescription: String, onBack: () -> Unit): LinearLayout = row().apply {
        val back = ImageButton(context).apply {
            setImageDrawable(SettingsGlyph(SettingsIcon.BACK, tokens.primaryText, dp(24)).apply { isAutoMirrored = true })
            contentDescription = backDescription
            background = ripple(tokens.background)
            setOnClickListener { onBack() }
        }
        addView(back, LinearLayout.LayoutParams(dp(48), dp(48)))
        addView(heading(title, 22f), LinearLayout.LayoutParams(0, -2, 1f))
    }

    fun category(label: String, subtitle: String, icon: SettingsIcon, action: () -> Unit): LinearLayout = row().apply {
        background = ripple(tokens.contentSurface, 0)
        minimumHeight = dp(64)
        setPaddingRelative(dp(12), dp(8), dp(12), dp(8))
        addView(ImageView(context).apply {
            setImageDrawable(SettingsGlyph(icon, tokens.highlightText, dp(24)))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(14) })
        addView(column().apply {
            addView(text(label, 16f).apply { setPadding(0, 0, 0, 0) })
            addView(text(subtitle, 13f, muted = true).apply { setPadding(0, dp(3), 0, 0) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(ImageView(context).apply {
            setImageDrawable(SettingsGlyph(SettingsIcon.CHEVRON, tokens.mutedText, dp(20)).apply { isAutoMirrored = true })
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(24), dp(24)))
        contentDescription = "$label, $subtitle"
        isFocusable = true
        setOnClickListener { action() }
    }
    fun choose(title: String, items: List<String>, selected: Int, onPick: (Int) -> Unit) {
        val adapter = object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_single_choice, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent) as CheckedTextView
                view.setPaddingRelative(dp(16), dp(6), dp(16), dp(6))
                view.compoundDrawablePadding = dp(12)
                view.minHeight = dp(SettingsTokens.ROW_HEIGHT)
                view.setTextColor(tokens.primaryText)
                view.typeface = typeface()
                view.checkMarkTintList = ColorStateList.valueOf(tokens.highlightText)
                return view
            }
        }
        AlertDialog.Builder(context).setTitle(title)
            .setSingleChoiceItems(adapter, selected) { dialog, index ->
                onPick(index)
                dialog.dismiss()
            }
            .setNegativeButton(context.getString(R.string.action_cancel), null)
            .show().also(::styleDialog)
    }

    fun styleDialog(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(InsetDrawable(
            surface(tokens.dialogSurface, SettingsTokens.DIALOG_RADIUS, tokens.border),
            dp(16), dp(8), dp(16), dp(8)))
        listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)
            .forEach { dialog.getButton(it)?.setTextColor(tokens.highlightText) }
        dialog.window?.decorView?.let(::styleTree)
    }
}
