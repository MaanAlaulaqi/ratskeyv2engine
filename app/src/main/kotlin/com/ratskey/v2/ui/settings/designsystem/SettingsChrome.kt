package com.ratskey.v2.ui.settings.designsystem

import android.app.AlertDialog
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
internal data class SettingsTokens(val highlightText: Int = DEFAULT_ACCENT) {
    val background = 0xff09090b.toInt()
    val contentSurface = 0xff141416.toInt()
    val controlSurface = 0xff1e1e20.toInt()
    val dialogSurface = 0xff1e1e1e.toInt()
    val primaryText = 0xfffafafa.toInt()
    val mutedText = 0xffa1a1aa.toInt()
    val border = 0xff27272a.toInt()
    val pressedSurface = 0xff303036.toInt()
    val selectedSurface = 0xff242c2b.toInt()
    val selectedText = primaryText

    companion object {
        const val CARD_RADIUS = 12
        const val DIALOG_RADIUS = 24
        const val ROW_HEIGHT = 48
        const val DEFAULT_ACCENT = 0xff74d5c6.toInt()
        const val FOLLOW_THEME_ACCENT = "settings_follow_theme_accent"

        fun forContext(context: Context): SettingsTokens {
            val enabled = context.getSharedPreferences("keyboard_preferences", Context.MODE_PRIVATE)
                .getBoolean(FOLLOW_THEME_ACCENT, false)
            return from(if (enabled) ThemeStore(context).active().accent else null)
        }

        fun from(accent: Int?): SettingsTokens {
            val candidate = accent?.takeIf {
                it ushr 24 == 255 &&
                    ColorContrast.ratio(it, 0xff303036.toInt()) >= 4.5
            } ?: DEFAULT_ACCENT
            return SettingsTokens(candidate)
        }
    }
}

/** Small view factory; feature screens, not this class, own preference callbacks and state. */
internal class SettingsChrome(val context: Context, val tokens: SettingsTokens = SettingsTokens.forContext(context)) {
    fun dp(value: Int) = (value * context.resources.displayMetrics.density + .5f).toInt()
    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun row() = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
    }
    fun surface(color: Int, radius: Int = SettingsTokens.CARD_RADIUS, stroke: Int? = null) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            stroke?.let { setStroke(dp(1), it) }
        }
    fun ripple(color: Int, radius: Int = SettingsTokens.CARD_RADIUS, stroke: Int? = null) =
        RippleDrawable(ColorStateList.valueOf(tokens.pressedSurface), surface(color, radius, stroke), null)

    fun text(label: String, size: Float = 15f, muted: Boolean = false) = TextView(context).apply {
        text = label
        textSize = size
        setTextColor(if (muted) tokens.mutedText else tokens.primaryText)
        setPaddingRelative(dp(12), dp(6), dp(12), dp(6))
    }
    fun heading(label: String, size: Float = 16f) = text(label, size).apply {
        setTypeface(null, Typeface.BOLD)
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }
    fun button(label: String, selected: Boolean = false, action: () -> Unit) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        minHeight = dp(SettingsTokens.ROW_HEIGHT)
        minimumHeight = dp(SettingsTokens.ROW_HEIGHT)
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        setPaddingRelative(dp(14), dp(4), dp(14), dp(4))
        setTextColor(if (selected) tokens.highlightText else tokens.primaryText)
        background = ripple(if (selected) tokens.selectedSurface else tokens.contentSurface,
            stroke = if (selected) tokens.highlightText else null)
        elevation = 0f
        stateListAnimator = null
        isSelected = selected
        setOnClickListener { action() }
    }
    fun toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) = Switch(context).apply {
        text = label
        isChecked = checked
        textSize = 15f
        minHeight = dp(SettingsTokens.ROW_HEIGHT)
        setPaddingRelative(dp(14), dp(5), dp(14), dp(5))
        setTextColor(tokens.primaryText)
        thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(tokens.highlightText, tokens.mutedText))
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
            parent.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }
    fun addRow(card: LinearLayout, view: View) {
        if (card.childCount > 0) card.addView(View(context).apply { setBackgroundColor(tokens.border) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { marginStart = dp(14); marginEnd = dp(14) })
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
    }
}
