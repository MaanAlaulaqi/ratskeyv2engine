package com.ratskey.v2.ui.settings.appearance.colors

import com.ratskey.v2.R
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome

import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.widget.*
import kotlin.math.roundToInt

/** HSV touch plane, hue slider, optional stop opacity and exact ARGB input. */
internal fun pickThemeColor(
    context: Context,
    title: String,
    initial: Int,
    opacity: Boolean,
    onColor: (Int) -> Unit,
): AlertDialog {
    val chrome = SettingsChrome(context)
    val d = context.resources.displayMetrics.density
    fun dp(n: Int) = (n * d).roundToInt()
    val hsv = FloatArray(3).also { Color.colorToHSV(initial, it) }
    var alpha = if (opacity) Color.alpha(initial) else 255
    val box =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(12))
            setBackgroundColor(chrome.tokens.dialogSurface)
        }
    val swatch = View(context)
    val exact =
        EditText(context).apply {
            setSingleLine(true)
            setTextColor(chrome.tokens.primaryText)
            setHintTextColor(chrome.tokens.mutedText)
            hint = if (opacity) "#AARRGGBB" else "#RRGGBB"
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
    val sliders = mutableMapOf<Int, SeekBar>()
    fun current() = Color.HSVToColor(alpha, hsv)
    fun refresh() {
        swatch.setBackgroundColor(current())
        sliders[R.string.color_hue]?.progress = hsv[0].toInt()
        sliders[R.string.color_saturation]?.progress = (hsv[1] * 100).roundToInt()
        sliders[R.string.color_brightness]?.progress = (hsv[2] * 100).roundToInt()
        sliders[R.string.color_opacity]?.progress = alpha
        exact.setText(
            if (opacity) String.format("#%08X", current())
            else String.format("#%06X", current() and 0xffffff)
        )
    }
    val plane =
        object : View(context) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            init {
                contentDescription = context.getString(R.string.color_saturation_and_brightness_color_picker)
            }

            override fun onDraw(c: Canvas) {
                val hue = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
                paint.shader =
                    LinearGradient(
                        0f,
                        0f,
                        width.toFloat(),
                        0f,
                        Color.WHITE,
                        hue,
                        Shader.TileMode.CLAMP,
                    )
                c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                paint.shader =
                    LinearGradient(
                        0f,
                        0f,
                        0f,
                        height.toFloat(),
                        Color.TRANSPARENT,
                        Color.BLACK,
                        Shader.TileMode.CLAMP,
                    )
                c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                paint.shader = null
                paint.color = Color.WHITE
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(3).toFloat()
                c.drawCircle(hsv[1] * width, (1 - hsv[2]) * height, dp(9).toFloat(), paint)
                paint.style = Paint.Style.FILL
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN)
                    parent.requestDisallowInterceptTouchEvent(true)
                if (
                    event.actionMasked == MotionEvent.ACTION_DOWN ||
                        event.actionMasked == MotionEvent.ACTION_MOVE ||
                        event.actionMasked == MotionEvent.ACTION_UP
                ) {
                    hsv[1] = (event.x / width).coerceIn(0f, 1f)
                    hsv[2] = (1 - event.y / height).coerceIn(0f, 1f)
                    refresh()
                    invalidate()
                }
                if (
                    event.actionMasked == MotionEvent.ACTION_UP ||
                        event.actionMasked == MotionEvent.ACTION_CANCEL
                )
                    parent.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
    fun slider(labelRes: Int, max: Int, value: Int, change: (Int) -> Unit) {
        val label = context.getString(labelRes)
        box.addView(TextView(context).apply { text = label; setTextColor(chrome.tokens.primaryText) })
        box.addView(
            SeekBar(context).apply {
                contentDescription = label
                sliders[labelRes] = this
                this.max = max
                progress = value
                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(
                            bar: SeekBar,
                            progress: Int,
                            fromUser: Boolean,
                        ) {
                            if (fromUser) {
                                change(progress)
                                refresh()
                                plane.invalidate()
                            }
                        }

                        override fun onStartTrackingTouch(bar: SeekBar) {}

                        override fun onStopTrackingTouch(bar: SeekBar) {}
                    }
                )
            }
        )
    }
    box.addView(plane, LinearLayout.LayoutParams(-1, dp(180)))
    slider(R.string.color_hue, 359, hsv[0].toInt()) { hsv[0] = it.toFloat() }
    slider(R.string.color_saturation, 100, (hsv[1] * 100).roundToInt()) { hsv[1] = it / 100f }
    slider(R.string.color_brightness, 100, (hsv[2] * 100).roundToInt()) { hsv[2] = it / 100f }
    if (opacity) slider(R.string.color_opacity, 255, alpha) { alpha = it }
    box.addView(swatch, LinearLayout.LayoutParams(-1, dp(38)))
    box.addView(exact)
    refresh()
    val dialog =
        AlertDialog.Builder(context)
            .setTitle(title)
            .setView(ScrollView(context).apply { addView(box) })
            .setNegativeButton(context.getString(R.string.action_cancel), null)
            .setPositiveButton(context.getString(R.string.action_apply), null)
            .create()
    dialog.show()
    chrome.styleDialog(dialog)
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        runCatching { Color.parseColor(exact.text.toString().trim()) }
            .onSuccess {
                onColor(if (opacity) it else it or 0xff000000.toInt())
                dialog.dismiss()
            }
            .onFailure { exact.error = context.getString(R.string.color_enter_a_valid_hex_color) }
    }
    return dialog
}
