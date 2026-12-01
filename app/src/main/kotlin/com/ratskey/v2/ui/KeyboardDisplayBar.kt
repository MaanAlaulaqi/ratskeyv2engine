package com.ratskey.v2.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.ratskey.v2.data.KeyboardTheme

/** Independent idle tools and a flat, ranked candidate strip. Reuses cells on each recognition. */
internal class KeyboardDisplayBar(context: Context, menuAction: () -> Unit) :
    LinearLayout(context) {
    data class Item(val label: String, val action: () -> Unit, val enabled: Boolean = true)

    enum class Mode {
        TOOLS,
        CANDIDATES,
        STATUS,
    }

    private val pool = mutableListOf<Cell>()
    private val tools =
        LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
    private val suggestions =
        LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
        }
    private val scroll =
        HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(suggestions, FrameLayout.LayoutParams(-2, -1))
        }
    private val content =
        FrameLayout(context).apply {
            addView(tools, FrameLayout.LayoutParams(-1, -1))
            addView(scroll, FrameLayout.LayoutParams(-1, -1))
        }
    private val menu =
        Cell(context).apply {
            text = "☰"
            contentDescription = "Keyboard menu"
            if (android.os.Build.VERSION.SDK_INT >= 26) tooltipText = "Keyboard menu"
            setOnClickListener { menuAction() }
        }
    private var theme: KeyboardTheme? = null
    private var typography = KeyboardTypography()
    private var mode = Mode.TOOLS
    private var previousLabels = emptyList<String>()

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(content, LayoutParams(0, -1, 1f))
        addView(menu, LayoutParams(dp(48), -1))
    }

    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()

    private fun ripple(theme: KeyboardTheme): RippleDrawable {
        val mask =
            GradientDrawable().apply {
                setColor(0xffffffff.toInt())
                cornerRadius = dp(6).toFloat()
            }
        return RippleDrawable(ColorStateList.valueOf(theme.pressed), null, mask)
    }

    fun appearance(theme: KeyboardTheme, typography: KeyboardTypography) {
        if (this.theme == theme && this.typography == typography) return
        this.theme = theme
        this.typography = typography
        menu.setTextColor(theme.text)
        menu.textSize = 23f
        menu.separatorColor = theme.border
        menu.background = ripple(theme)
        menu.invalidate()
        pool.forEach {
            it.background = ripple(theme)
            it.separatorColor = theme.border
        }
    }

    fun render(nextMode: Mode, items: List<Item>) {
        val palette = theme ?: return
        val parent = if (nextMode == Mode.TOOLS) tools else suggestions
        val other = if (nextMode == Mode.TOOLS) suggestions else tools
        if (mode != nextMode) {
            other.removeAllViews()
            parent.removeAllViews()
            mode = nextMode
        }
        tools.visibility = if (mode == Mode.TOOLS) View.VISIBLE else View.GONE
        scroll.visibility = if (mode == Mode.TOOLS) View.GONE else View.VISIBLE
        for ((index, item) in items.withIndex()) {
            val cell =
                pool.getOrNull(index)
                    ?: Cell(context).also {
                        it.background = ripple(palette)
                        pool.add(it)
                    }
            if (cell.parent !== parent) {
                (cell.parent as? LinearLayout)?.removeView(cell)
                parent.addView(cell)
            }
            val params = cell.layoutParams as? LayoutParams ?: LayoutParams(-2, -1)
            val width = if (mode == Mode.TOOLS) 0 else -2
            val weight = if (mode == Mode.TOOLS) 1f else 0f
            if (params.width != width || params.height != -1 || params.weight != weight) {
                params.width = width
                params.height = -1
                params.weight = weight
                cell.layoutParams = params
            }
            val primary = mode == Mode.CANDIDATES && index == 0 && !item.label.startsWith("+ ")
            cell.text = item.label
            cell.textSize =
                if (mode == Mode.CANDIDATES) typography.candidateSp.toFloat()
                else typography.toolbarSp.toFloat()
            cell.setTypeface(Typeface.DEFAULT, if (primary) Typeface.BOLD else Typeface.NORMAL)
            cell.setTextColor(if (primary) readableAccent(palette) else palette.text)
            cell.markerColor = if (primary) readableAccent(palette) else 0
            cell.separatorColor = palette.border
            cell.separator = index != items.lastIndex
            cell.setPadding(
                dp(if (mode == Mode.CANDIDATES) 15 else 6),
                0,
                dp(if (mode == Mode.CANDIDATES) 15 else 6),
                0,
            )
            cell.minWidth = if (mode == Mode.CANDIDATES) dp(56) else 0
            cell.isEnabled = item.enabled
            cell.isClickable = item.enabled
            cell.setOnClickListener(
                if (item.enabled) View.OnClickListener { item.action() } else null
            )
            cell.visibility = View.VISIBLE
            cell.invalidate()
        }
        for (i in items.size until pool.size) pool[i].visibility = View.GONE
        val labels = items.map { it.label }
        if (labels != previousLabels) scroll.scrollTo(0, 0)
        previousLabels = labels
    }

    private fun readableAccent(theme: KeyboardTheme): Int {
        fun luminance(c: Int): Double {
            fun v(x: Int): Double {
                val n = x / 255.0
                return if (n <= .04045) n / 12.92 else Math.pow((n + .055) / 1.055, 2.4)
            }
            return .2126 * v(android.graphics.Color.red(c)) +
                .7152 * v(android.graphics.Color.green(c)) +
                .0722 * v(android.graphics.Color.blue(c))
        }
        val a = luminance(theme.accent)
        val b = luminance(theme.deck)
        return if ((maxOf(a, b) + .05) / (minOf(a, b) + .05) >= 3.0) theme.accent else theme.text
    }

    private class Cell(context: Context) : TextView(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var separatorColor = 0
        var markerColor = 0
        var separator = true

        init {
            gravity = Gravity.CENTER
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = true
            isClickable = true
            isFocusable = true
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val d = resources.displayMetrics.density
            if (separator) {
                paint.color = separatorColor
                paint.strokeWidth = d.coerceAtLeast(1f)
                canvas.drawLine(
                    width - .5f * d,
                    height * .20f,
                    width - .5f * d,
                    height * .80f,
                    paint,
                )
            }
            if (markerColor != 0) {
                paint.color = markerColor
                canvas.drawRect(width * .17f, height - 2 * d, width * .83f, height.toFloat(), paint)
            }
        }
    }
}
