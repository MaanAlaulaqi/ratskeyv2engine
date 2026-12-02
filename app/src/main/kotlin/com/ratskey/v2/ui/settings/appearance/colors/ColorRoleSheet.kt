package com.ratskey.v2.ui.settings.appearance.colors

import android.app.Activity
import android.app.Dialog
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.ratskey.v2.R
import com.ratskey.v2.data.FillMode
import com.ratskey.v2.data.ThemeFill
import com.ratskey.v2.ui.ThemeSurface
import com.ratskey.v2.ui.fillLabel
import com.ratskey.v2.ui.settings.designsystem.SettingsChrome
import com.ratskey.v2.ui.settings.designsystem.SettingsTokens
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Role-scoped editor. Its local color/fill can preview against a temporary theme; only Apply
 * returns the role to the containing theme draft. The profile store is never touched here.
 */
internal class ColorRoleSheet(
    private val activity: Activity,
    private val title: String,
    initialColor: Int,
    initialFill: ThemeFill?,
    private val allowContinuous: Boolean,
    private val onPreview: (Int, ThemeFill?) -> Unit,
    private val onApply: (Int, ThemeFill?) -> Unit,
    private val onDismiss: () -> Unit,
) {
    private val chrome = SettingsChrome(activity)
    private val hsv = FloatArray(3).also { Color.colorToHSV(initialColor, it) }
    private var color = initialColor
    private var fill = initialFill
    private lateinit var fillControls: LinearLayout
    private lateinit var exact: EditText
    private lateinit var wheel: ColorWheel
    private lateinit var brightness: SeekBar
    private lateinit var swatch: View
    private var gradientPreview: View? = null
    private var syncing = false
    private var window: Dialog? = null
    private var stopPicker: android.app.AlertDialog? = null

    fun show() {
        val dialog = Dialog(activity)
        window = dialog
        val root = chrome.column().apply {
            background = chrome.surface(chrome.tokens.dialogSurface, SettingsTokens.DIALOG_RADIUS, chrome.tokens.border)
            setPadding(chrome.dp(12), chrome.dp(10), chrome.dp(12), chrome.dp(12))
            isFocusableInTouchMode = true
        }
        root.addView(chrome.heading(title, 21f))
        val content = chrome.column()
        val scroll = ScrollView(activity).apply {
            isFillViewport = false
            addView(content)
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val controls = chrome.row()
        swatch = View(activity)
        controls.addView(swatch, LinearLayout.LayoutParams(chrome.dp(48), chrome.dp(48)).apply { marginEnd = chrome.dp(8) })
        exact = EditText(activity).apply {
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setTextColor(chrome.tokens.primaryText)
            hint = "#RRGGBB / #AARRGGBB"
            contentDescription = activity.getString(R.string.theme_base_color_value, "")
            isSaveEnabled = false
        }
        controls.addView(exact, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(controls)
        wheel = ColorWheel(activity, hsv, chrome.dp(9)) {
            color = Color.HSVToColor(Color.alpha(color), hsv)
            refreshColor()
            onPreview(color, fill)
        }
        val wheelSize = minOf(chrome.dp(184), (activity.resources.displayMetrics.widthPixels * .58f).toInt())
        content.addView(wheel, LinearLayout.LayoutParams(wheelSize, wheelSize).apply { gravity = Gravity.CENTER_HORIZONTAL })
        brightness = seek(content, activity.getString(R.string.color_brightness), 0, 100, (hsv[2] * 100).roundToInt()) { value ->
            if (!syncing) {
                hsv[2] = value / 100f
                color = Color.HSVToColor(Color.alpha(color), hsv)
                refreshColor()
                onPreview(color, fill)
            }
        }
        fillControls = chrome.column()
        content.addView(fillControls)
        refreshFill()
        refreshColor()
        exact.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (syncing) return
                val next = parseRoleHex(s.toString(), color) ?: return
                if (next == color) return
                color = next
                Color.colorToHSV(color, hsv)
                exact.error = null
                refreshColor(updateExact = false)
                onPreview(color, fill)
            }
        })
        exact.setOnFocusChangeListener { _, focus -> if (!focus) parseExact(preview = true) }
        exact.setOnEditorActionListener { _, _, _ -> parseExact(preview = true); true }
        val buttons = chrome.row()
        buttons.addView(chrome.button(activity.getString(R.string.action_cancel)) { dialog.dismiss() },
            LinearLayout.LayoutParams(0, -2, 1f))
        buttons.addView(chrome.button(activity.getString(R.string.action_apply), selected = true) {
            if (!parseExact(preview = false)) return@button
            onApply(color, fill)
            dialog.dismiss()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = chrome.dp(8) })
        root.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = chrome.gap })
        chrome.styleTree(root)
        dialog.setContentView(root)
        root.requestFocus()
        dialog.setOnDismissListener {
            window = null
            stopPicker?.dismiss()
            stopPicker = null
            onDismiss()
        }
        dialog.show()
        dialog.window?.apply {
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0f)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, appearancePickerHeight(activity))
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
    }

    fun dismiss() {
        val dialog = window
        window = null
        stopPicker?.dismiss()
        stopPicker = null
        dialog?.dismiss()
    }

    private fun parseExact(preview: Boolean): Boolean {
        val next = parseRoleHex(exact.text.toString(), color) ?: run {
            exact.error = activity.getString(R.string.color_enter_a_valid_hex_color)
            return false
        }
        if (next != color) {
            color = next
            Color.colorToHSV(color, hsv)
            refreshColor()
            if (preview) onPreview(color, fill)
        }
        return true
    }

    private fun refreshColor(updateExact: Boolean = true) {
        syncing = true
        try {
            swatch.background = chrome.surface(color, stroke = chrome.tokens.mutedText)
            refreshGradientPreview()
            if (updateExact) exact.setText(roleColorHex(color))
            brightness.progress = (hsv[2] * 100).roundToInt()
            wheel.invalidate()
        } finally { syncing = false }
    }

    private fun updateFill(next: ThemeFill, rebuild: Boolean = false) {
        fill = next
        onPreview(color, fill)
        if (rebuild) refreshFill() else refreshGradientPreview()
    }

    private fun refreshGradientPreview() {
        val current = fill ?: return
        gradientPreview?.background = ThemeSurface(color, current,
            SettingsTokens.CARD_RADIUS * activity.resources.displayMetrics.density,
            chrome.tokens.border, 1f)
    }

    private fun refreshFill() {
        gradientPreview = null
        fillControls.removeAllViews()
        val current = fill ?: return
        fillControls.addView(chrome.heading(activity.getString(R.string.theme_fill_type)))
        val modes = chrome.row()
        FillMode.entries.forEachIndexed { index, mode ->
            modes.addView(chrome.button(activity.fillLabel(mode), mode == current.mode) {
                if (!parseExact(preview = true)) return@button
                val previous = fill ?: return@button
                var next = previous.copy(mode = mode)
                if (mode != FillMode.SOLID && next.colors.distinct().size == 1) {
                    val bright = Color.rgb(
                        Color.red(color) + (255 - Color.red(color)) / 3,
                        Color.green(color) + (255 - Color.green(color)) / 3,
                        Color.blue(color) + (255 - Color.blue(color)) / 3)
                    next = next.color(0, color).color(1, bright)
                }
                updateFill(next, rebuild = true)
            }.apply { gravity = Gravity.CENTER; textSize = 14f; setPadding(chrome.dp(3), 0, chrome.dp(3), 0) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { if (index < FillMode.entries.lastIndex) marginEnd = chrome.gap })
        }
        fillControls.addView(modes, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = chrome.gap })
        if (current.mode == FillMode.SOLID) return
        if (allowContinuous) fillControls.addView(chrome.button(activity.getString(R.string.theme_gradient_scope,
            activity.getString(if (current.continuous) R.string.theme_across_keyboard else R.string.theme_individual_keys))) {
            updateFill(fill!!.copy(continuous = !fill!!.continuous), rebuild = true)
        })
        if (current.mode == FillMode.LINEAR)
            seek(fillControls, activity.getString(R.string.theme_angle), 0, 359, current.angle) { updateFill(fill!!.copy(angle = it)) }
        else {
            seek(fillControls, activity.getString(R.string.theme_center_x), 0, 100, current.centerX) { updateFill(fill!!.copy(centerX = it)) }
            seek(fillControls, activity.getString(R.string.theme_center_y), 0, 100, current.centerY) { updateFill(fill!!.copy(centerY = it)) }
            seek(fillControls, activity.getString(R.string.theme_radius), 10, 150, current.radius) { updateFill(fill!!.copy(radius = it)) }
        }
        fillControls.addView(chrome.heading(activity.getString(R.string.theme_color_stops)))
        // Preview and stop controls share one visual group: the full gradient sits beside
        // the larger editable swatches and repaints as position/angle/radius changes.
        val stopPanel = chrome.row().apply { gravity = Gravity.TOP }
        gradientPreview = View(activity).apply {
            minimumHeight = chrome.dp(112)
            contentDescription = activity.getString(R.string.theme_gradient_preview)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        stopPanel.addView(gradientPreview, LinearLayout.LayoutParams(chrome.dp(72), -1).apply {
            marginEnd = chrome.dp(12)
        })
        val stops = chrome.column().apply { minimumHeight = chrome.dp(112) }
        current.colors.forEachIndexed { i, c ->
            fun editStop() {
                // Live stop previews stay within the role transaction. Dismiss restores
                // the last confirmed fill; only this picker's Apply changes the role.
                stopPicker = pickThemeColor(activity, activity.getString(R.string.theme_gradient_stop, i+1),
                    fill!!.colors[i], true, onPreview = { next ->
                        val temporary = fill!!.color(i, next)
                        gradientPreview?.background = ThemeSurface(color, temporary,
                            SettingsTokens.CARD_RADIUS * activity.resources.displayMetrics.density,
                            chrome.tokens.border, 1f)
                        onPreview(color, temporary)
                    }) {
                    updateFill(fill!!.color(i, it), rebuild = true)
                }.apply { setOnDismissListener {
                    stopPicker = null
                    if (this@ColorRoleSheet.window?.isShowing == true) {
                        refreshGradientPreview()
                        onPreview(color, fill)
                    }
                } }
            }
            val row = chrome.row()
            val swatchButton = chrome.row().apply {
                minimumHeight = chrome.dp(54)
                background = chrome.ripple(chrome.tokens.contentSurface)
                setPadding(chrome.dp(4), chrome.dp(3), chrome.dp(4), chrome.dp(3))
                contentDescription = "${activity.getString(R.string.theme_stop_position, i+1, current.positions[i])}, ${roleColorHex(c)}"
                isFocusable = true
                setOnClickListener { editStop() }
                addView(View(activity).apply {
                    background = chrome.surface(c, stroke = chrome.tokens.border)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(chrome.dp(48), chrome.dp(48)).apply { marginEnd = chrome.gap })
                addView(chrome.column().apply {
                    addView(chrome.text(activity.getString(R.string.theme_stop_position, i+1, current.positions[i]), 14f).apply {
                        setPadding(0, 0, 0, 0)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        // Keep percentage visible while its slider moves, without rebuilding the UI.
                        tag = i
                    })
                    addView(chrome.text(roleColorHex(c), 12f, muted = true).apply {
                        setPadding(0, chrome.dp(2), 0, 0)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    })
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            row.addView(swatchButton, LinearLayout.LayoutParams(0, -2, 1f))
            if (current.colors.size > 2) row.addView(chrome.button("−") {
                updateFill(fill!!.removeStop(i), rebuild = true)
            }.apply {
                contentDescription = activity.getString(R.string.theme_remove_stop, i+1)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, 0)
            }, LinearLayout.LayoutParams(chrome.dp(48), -2).apply { marginStart = chrome.gap })
            stops.addView(row, LinearLayout.LayoutParams(-1, -2).apply { if (i > 0) topMargin = chrome.gap })
            if (i in 1 until current.colors.lastIndex) {
                lateinit var positionBar: SeekBar
                positionBar = seek(stops, activity.getString(R.string.theme_position), 0, 100, current.positions[i]) {
                    updateFill(fill!!.position(i, it))
                    val actual = fill!!.positions[i]
                    // Adjacent positions can move after this slider was built. Let the
                    // model clamp the current value and keep both labels in sync.
                    if (positionBar.progress != actual) positionBar.progress = actual
                    val label = activity.getString(R.string.theme_stop_position, i+1, actual)
                    swatchButton.contentDescription = "$label, ${roleColorHex(c)}"
                    swatchButton.findViewWithTag<TextView>(i)?.text = label
                }
            }
        }
        stopPanel.addView(stops, LinearLayout.LayoutParams(0, -2, 1f))
        fillControls.addView(stopPanel, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = chrome.gap })
        refreshGradientPreview()
        val actions = chrome.row()
        if (current.colors.size < 12) actions.addView(chrome.button(activity.getString(R.string.theme_add_color_stop)) {
            updateFill(fill!!.addStop(), rebuild = true)
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = chrome.gap })
        actions.addView(chrome.button(activity.getString(R.string.theme_reverse_gradient)) {
            updateFill(fill!!.reverse(), rebuild = true)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        fillControls.addView(actions)
        chrome.styleTree(fillControls)
    }

    private fun seek(parent: LinearLayout, label: String, min: Int, max: Int, value: Int, onChange: (Int) -> Unit): SeekBar {
        val titleView = chrome.text(activity.getString(R.string.theme_slider_value, label, value), 14f)
        parent.addView(titleView)
        return SeekBar(activity).apply {
            contentDescription = label
            this.max = max - min
            progress = (value - min).coerceIn(0, this.max)
            progressTintList = android.content.res.ColorStateList.valueOf(chrome.tokens.highlightText)
            thumbTintList = android.content.res.ColorStateList.valueOf(chrome.tokens.primaryText)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    titleView.text = activity.getString(R.string.theme_slider_value, label, min + progress)
                    if (fromUser) onChange(min + progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
            })
            parent.addView(this)
        }
    }
}

/** Hue/saturation wheel; brightness and accessible exact color input are separate controls. */
private class ColorWheel(
    context: android.content.Context,
    private val hsv: FloatArray,
    private val markerRadius: Int,
    private val onChanged: () -> Unit,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var hue: Shader? = null
    private var saturation: Shader? = null
    private var radius = 0f
    init {
        // Hex and brightness controls provide an accessible equivalent to the visual wheel.
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        radius = (minOf(w, h) / 2f - markerRadius).coerceAtLeast(1f)
        val cx = w / 2f; val cy = h / 2f
        hue = SweepGradient(cx, cy, intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED), null)
        saturation = RadialGradient(cx, cy, radius, Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP)
    }
    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE
        paint.shader = hue
        canvas.drawCircle(cx, cy, radius, paint)
        paint.shader = saturation
        canvas.drawCircle(cx, cy, radius, paint)
        paint.shader = null
        paint.color = Color.argb(((1f - hsv[2]) * 255).roundToInt(), 0, 0, 0)
        canvas.drawCircle(cx, cy, radius, paint)
        val angle = Math.toRadians(hsv[0].toDouble())
        val px = cx + cos(angle).toFloat() * radius * hsv[1]
        val py = cy + sin(angle).toFloat() * radius * hsv[1]
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f; paint.color = Color.WHITE
        canvas.drawCircle(px, py, markerRadius.toFloat(), paint)
        paint.style = Paint.Style.FILL
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                parent.requestDisallowInterceptTouchEvent(event.actionMasked != MotionEvent.ACTION_UP)
                val x = event.x - width / 2f
                val y = event.y - height / 2f
                hsv[0] = ((Math.toDegrees(atan2(y.toDouble(), x.toDouble())) + 360) % 360).toFloat()
                hsv[1] = (hypot(x, y) / radius).coerceIn(0f, 1f)
                onChanged()
                if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> { parent.requestDisallowInterceptTouchEvent(false); return true }
            else -> return false
        }
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}
