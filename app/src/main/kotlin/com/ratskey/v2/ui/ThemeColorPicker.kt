package com.ratskey.v2.ui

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
) {
    val d = context.resources.displayMetrics.density
    fun dp(n: Int) = (n * d).roundToInt()
    val hsv = FloatArray(3).also { Color.colorToHSV(initial, it) }
    var alpha = if (opacity) Color.alpha(initial) else 255
    val box =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(12))
        }
    val swatch = View(context)
    val exact =
        EditText(context).apply {
            setSingleLine(true)
            hint = if (opacity) "#AARRGGBB" else "#RRGGBB"
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
    val sliders = mutableMapOf<String, SeekBar>()
    fun current() = Color.HSVToColor(alpha, hsv)
    fun refresh() {
        swatch.setBackgroundColor(current())
        sliders["Hue"]?.progress = hsv[0].toInt()
        sliders["Saturation"]?.progress = (hsv[1] * 100).roundToInt()
        sliders["Brightness"]?.progress = (hsv[2] * 100).roundToInt()
        sliders["Opacity"]?.progress = alpha
        exact.setText(
            if (opacity) String.format("#%08X", current())
            else String.format("#%06X", current() and 0xffffff)
        )
    }
    val plane =
        object : View(context) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            init {
                contentDescription = "Saturation and brightness color picker"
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
    fun slider(label: String, max: Int, value: Int, change: (Int) -> Unit) {
        box.addView(TextView(context).apply { text = label })
        box.addView(
            SeekBar(context).apply {
                contentDescription = label
                sliders[label] = this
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
    slider("Hue", 359, hsv[0].toInt()) { hsv[0] = it.toFloat() }
    slider("Saturation", 100, (hsv[1] * 100).roundToInt()) { hsv[1] = it / 100f }
    slider("Brightness", 100, (hsv[2] * 100).roundToInt()) { hsv[2] = it / 100f }
    if (opacity) slider("Opacity", 255, alpha) { alpha = it }
    box.addView(swatch, LinearLayout.LayoutParams(-1, dp(38)))
    box.addView(exact)
    refresh()
    val dialog =
        AlertDialog.Builder(context)
            .setTitle(title)
            .setView(ScrollView(context).apply { addView(box) })
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Apply", null)
            .create()
    dialog.show()
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        runCatching { Color.parseColor(exact.text.toString().trim()) }
            .onSuccess {
                onColor(if (opacity) it else it or 0xff000000.toInt())
                dialog.dismiss()
            }
            .onFailure { exact.error = "Enter a valid hex color" }
    }
}
