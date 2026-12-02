package com.ratskey.v2.ui.settings.appearance

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import com.ratskey.v2.R
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome
import java.util.Locale

/** Settings chrome accents are always opaque six-digit RGB values. */
internal fun parseSettingsAccent(value: String): Int? {
    val rgb = value.trim().removePrefix("#")
    if (rgb.length != 6 || !rgb.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    return rgb.toInt(16) or 0xff000000.toInt()
}

/** Compact independent settings color chooser. A draft never changes stored prefs until Apply. */
internal fun showSettingsAccentPicker(
    activity: Activity,
    chrome: SettingsChrome,
    initial: Int,
    onApply: (Int) -> Unit,
): AlertDialog {
    val hsv = FloatArray(3).also { Color.colorToHSV(initial, it) }
    val box = chrome.column().apply {
        setPaddingRelative(chrome.dp(16), chrome.gap, chrome.dp(16), chrome.gap)
    }
    val swatch = View(activity).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    val exact = EditText(activity).apply {
        setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        hint = "#RRGGBB"
        contentDescription = activity.getString(R.string.settings_accent_custom_note)
        setTextColor(chrome.tokens.primaryText)
        setHintTextColor(chrome.tokens.mutedText)
        typeface = chrome.typeface()
    }
    val hue = SeekBar(activity).apply {
        max = 359
        contentDescription = activity.getString(R.string.color_hue)
        thumbTintList = ColorStateList.valueOf(chrome.tokens.accent)
        progressTintList = ColorStateList.valueOf(chrome.tokens.accent)
    }
    var writingExact = false
    lateinit var plane: View
    fun refresh(updateExact: Boolean) {
        val color = Color.HSVToColor(hsv)
        swatch.background = chrome.surface(color, stroke = chrome.tokens.border)
        hue.progress = hsv[0].toInt()
        plane.invalidate()
        if (updateExact) {
            writingExact = true
            try {
                val text = String.format(Locale.ROOT, "#%06X", color and 0xffffff)
                exact.setText(text)
                exact.setSelection(text.length)
                exact.error = null
            } finally { writingExact = false }
        }
    }
    plane = object : View(activity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        init { contentDescription = activity.getString(R.string.color_saturation_and_brightness_color_picker) }

        override fun onDraw(canvas: Canvas) {
            if (width <= 0 || height <= 0) return
            val edge = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
            paint.shader = LinearGradient(0f, 0f, width.toFloat(), 0f, Color.WHITE, edge, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = null
            val radius = chrome.dp(7).toFloat()
            val x = (hsv[1] * width).coerceIn(radius, (width-radius).coerceAtLeast(radius))
            val y = ((1 - hsv[2]) * height).coerceIn(radius, (height-radius).coerceAtLeast(radius))
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = chrome.dp(3).toFloat()
            paint.color = Color.BLACK
            canvas.drawCircle(x, y, radius, paint)
            paint.strokeWidth = chrome.dp(1.5f).toFloat()
            paint.color = Color.WHITE
            canvas.drawCircle(x, y, radius, paint)
            paint.style = Paint.Style.FILL
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> parent.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent.requestDisallowInterceptTouchEvent(false)
            }
            if (event.actionMasked in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP) &&
                width > 0 && height > 0) {
                hsv[1] = (event.x / width).coerceIn(0f, 1f)
                hsv[2] = (1 - event.y / height).coerceIn(0f, 1f)
                refresh(true)
                if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
            }
            return true
        }
        override fun performClick(): Boolean { super.performClick(); return true }
    }
    hue.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
            if (fromUser) {
                hsv[0] = progress.toFloat()
                refresh(true)
            }
        }
        override fun onStartTrackingTouch(bar: SeekBar) = Unit
        override fun onStopTrackingTouch(bar: SeekBar) = Unit
    })
    exact.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) {
            if (!writingExact) parseSettingsAccent(s?.toString().orEmpty())?.let {
                Color.colorToHSV(it, hsv)
                exact.error = null
                refresh(false)
            }
        }
    })
    box.addView(plane, LinearLayout.LayoutParams(-1, chrome.dp(132)))
    box.addView(hue, LinearLayout.LayoutParams(-1, chrome.dp(48)))
    box.addView(chrome.row().apply {
        addView(swatch, LinearLayout.LayoutParams(chrome.dp(48), chrome.dp(48)).apply { marginEnd = chrome.gap })
        addView(exact, LinearLayout.LayoutParams(0, -2, 1f))
    })
    refresh(true)
    val dialog = AlertDialog.Builder(activity)
        .setTitle(R.string.settings_accent_custom)
        .setView(ScrollView(activity).apply { addView(box); isFillViewport = true })
        .setNegativeButton(R.string.action_cancel, null)
        .setPositiveButton(R.string.action_apply, null)
        .create()
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
    dialog.show()
    chrome.styleDialog(dialog)
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val color = parseSettingsAccent(exact.text.toString())
        if (color == null) {
            exact.error = activity.getString(R.string.color_enter_a_valid_hex_color)
        } else {
            dialog.dismiss()
            onApply(color)
        }
    }
    return dialog
}
