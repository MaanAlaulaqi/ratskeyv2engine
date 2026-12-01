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
import com.ratskey.v2.data.FontRepository

/** Independent idle tools and a flat, ranked candidate strip. Reuses cells on each recognition. */
internal class KeyboardDisplayBar(context: Context, menuAction: () -> Unit) :
    LinearLayout(context) {
    data class Item(
        val label: String,
        val action: () -> Unit,
        val enabled: Boolean = true,
        val description: String? = null,
        val sectionHeading: Boolean = false,
    )

    enum class Mode {
        TOOLS,
        CANDIDATES,
        STATUS,
        SEARCH,
    }

    private val pool = mutableListOf<Cell>()
    private val fonts = FontRepository(context)
    private var normalFont = Typeface.DEFAULT
    private var emphasisFont = Typeface.DEFAULT_BOLD
    private var arabicFont = Typeface.DEFAULT
    private var arabicEmphasisFont = Typeface.DEFAULT_BOLD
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
    private val searchPrefix = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
    }
    private val content =
        LinearLayout(context).apply {
            orientation = HORIZONTAL
            addView(tools, LayoutParams(0, -1, 1f))
            addView(searchPrefix, LayoutParams(-2, -1))
            addView(scroll, LayoutParams(0, -1, 1f))
        }
    private val menu =
        Cell(context).apply {
            text = "☰"
            contentDescription = "Keyboard menu"
            if (android.os.Build.VERSION.SDK_INT >= 26) tooltipText = "Keyboard menu"
            setOnClickListener { menuAction() }
        }
    private var theme: KeyboardTheme? = null
    private var tokens: NativeUiTokens? = null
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
        tokens = NativeUiTokens.from(theme, typography)
        val choice = theme.appearance.candidateFont
        val emphasis = choice.copy(weight = maxOf(choice.weight, 700))
        normalFont = fonts.resolveForText(choice, "A")
        emphasisFont = fonts.resolveForText(emphasis, "A")
        arabicFont = fonts.resolveForText(choice, "سلام")
        arabicEmphasisFont = fonts.resolveForText(emphasis, "سلام")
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

    fun render(nextMode: Mode, items: List<Item>, preservePosition: Boolean = false) {
        val palette = theme ?: return
        if (mode != nextMode) {
            if (mode == Mode.SEARCH) {
                // Recycled views must not retain transient query text or click closures.
                pool.forEach(::scrubCell)
                previousLabels = emptyList()
            }
            tools.removeAllViews()
            suggestions.removeAllViews()
            searchPrefix.removeAllViews()
            mode = nextMode
        }
        tools.visibility = if (mode == Mode.TOOLS) View.VISIBLE else View.GONE
        searchPrefix.visibility = if (mode == Mode.SEARCH) View.VISIBLE else View.GONE
        scroll.visibility = if (mode == Mode.TOOLS) View.GONE else View.VISIBLE
        for ((index, item) in items.withIndex()) {
            val pinned = mode == Mode.SEARCH && index < 2
            val parent = if (pinned) searchPrefix else if (mode == Mode.TOOLS) tools else suggestions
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
            val width = when {
                pinned && index == 0 -> dp(76)
                pinned -> dp(118)
                mode == Mode.TOOLS -> 0
                else -> -2
            }
            val weight = if (mode == Mode.TOOLS) 1f else 0f
            if (params.width != width || params.height != -1 || params.weight != weight) {
                params.width = width
                params.height = -1
                params.weight = weight
                cell.layoutParams = params
            }
            val primary = mode == Mode.CANDIDATES && index == 0 && !item.label.startsWith("+ ")
            cell.text = item.label
            cell.contentDescription = item.description ?: item.label
            if (android.os.Build.VERSION.SDK_INT >= 28) cell.isAccessibilityHeading = item.sectionHeading
            cell.textSize =
                if (mode == Mode.CANDIDATES) typography.candidateSp.toFloat()
                else typography.toolbarSp.toFloat()
            val bold = primary || item.sectionHeading
            cell.typeface = if (fonts.containsArabic(item.label)) {
                if (bold) arabicEmphasisFont else arabicFont
            } else if (bold) emphasisFont else normalFont
            cell.setTextColor(when {
                primary -> readableAccent(palette)
                item.sectionHeading -> tokens?.highlightText ?: palette.text
                !item.enabled && mode == Mode.SEARCH -> tokens?.mutedText ?: palette.text
                else -> palette.text
            })
            cell.markerColor = if (primary) readableAccent(palette) else 0
            cell.separatorColor = palette.border
            cell.separator = index != items.lastIndex
            cell.setPadding(
                dp(if (pinned) 4 else if (mode == Mode.CANDIDATES) 15 else if (mode == Mode.SEARCH) 10 else 6),
                0,
                dp(if (pinned) 4 else if (mode == Mode.CANDIDATES) 15 else if (mode == Mode.SEARCH) 10 else 6),
                0,
            )
            cell.minWidth = if (mode == Mode.CANDIDATES) dp(56) else if (mode == Mode.SEARCH && !pinned) dp(44) else 0
            cell.isEnabled = item.enabled
            cell.isClickable = item.enabled
            cell.setOnClickListener(
                if (item.enabled) View.OnClickListener { item.action() } else null
            )
            cell.visibility = View.VISIBLE
            cell.invalidate()
        }
        for (i in items.size until pool.size) {
            if (mode == Mode.SEARCH) scrubCell(pool[i])
            pool[i].visibility = View.GONE
        }
        val labels = if (mode == Mode.SEARCH) items.drop(2).map { it.label } else items.map { it.label }
        if (!preservePosition && labels != previousLabels) scroll.scrollTo(0, 0)
        previousLabels = labels
    }

    private fun scrubCell(cell: Cell) {
        cell.text = ""
        cell.contentDescription = null
        cell.setOnClickListener(null)
        cell.isClickable = false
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
