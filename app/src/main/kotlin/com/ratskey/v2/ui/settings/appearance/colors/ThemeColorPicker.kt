package com.ratskey.v2.ui.settings.appearance.colors

import com.ratskey.v2.R
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome

import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.View
import android.widget.*
import kotlin.math.roundToInt

/** Reserve the top of normal portrait layouts for the pinned keyboard preview. On
 * the editor's compact layouts the preview scrolls, so controls can use more height. */
internal fun appearancePickerHeight(context: Context): Int {
    val configuration = context.resources.configuration
    val compact = configuration.screenHeightDp < 560 || configuration.fontScale > 1.2f
    return (context.resources.displayMetrics.heightPixels * if (compact) .66f else .55f).roundToInt()
}

/** HSV touch plane, hue slider, optional stop opacity and exact ARGB input. */
internal fun pickThemeColor(
    context: Context,
    title: String,
    initial: Int,
    opacity: Boolean,
    onPreview: ((Int) -> Unit)? = null,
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
    var syncingExact = false
    fun current() = Color.HSVToColor(alpha, hsv)
    fun parsedExact(): Int? = runCatching { Color.parseColor(exact.text.toString().trim()) }
        .getOrNull()?.let { if (opacity) it else it or 0xff000000.toInt() }
    fun refresh(updateExact: Boolean = true, previewColor: Int = current()) {
        swatch.setBackgroundColor(previewColor)
        sliders[R.string.color_hue]?.progress = hsv[0].toInt()
        sliders[R.string.color_saturation]?.progress = (hsv[1] * 100).roundToInt()
        sliders[R.string.color_brightness]?.progress = (hsv[2] * 100).roundToInt()
        sliders[R.string.color_opacity]?.progress = alpha
        onPreview?.invoke(previewColor)
        if (updateExact) {
            syncingExact = true
            try {
                exact.setText(
                    if (opacity) String.format("#%08X", previewColor)
                    else String.format("#%06X", previewColor and 0xffffff)
                )
                exact.error = null
            } finally {
                syncingExact = false
            }
        }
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
    exact.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) {
            if (syncingExact) return
            val entered = parsedExact() ?: return
            Color.colorToHSV(entered, hsv)
            alpha = Color.alpha(entered)
            exact.error = null
            // Update visual controls and temporary keyboard preview without replacing
            // the user's text or moving the cursor as they type.
            refresh(updateExact = false, previewColor = entered)
            plane.invalidate()
        }
    })
    val dialog =
        AlertDialog.Builder(context)
            .setTitle(title)
            .setView(ScrollView(context).apply { addView(box) })
            .setNegativeButton(context.getString(R.string.action_cancel), null)
            .setPositiveButton(context.getString(R.string.action_apply), null)
            .create()
    dialog.show()
    chrome.styleDialog(dialog)
    // Preserve the pinned keyboard preview above color pickers as well as role sheets.
    dialog.window?.apply {
        clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        setDimAmount(0f)
        setGravity(Gravity.BOTTOM)
        setLayout(WindowManager.LayoutParams.MATCH_PARENT, appearancePickerHeight(context))
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
    }
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val entered = parsedExact()
        if (entered == null) exact.error = context.getString(R.string.color_enter_a_valid_hex_color)
        else {
            onColor(entered)
            dialog.dismiss()
        }
    }
    return dialog
}
