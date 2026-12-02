package com.ratskey.v2.ui.settings.appearance.preview

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.LruCache
import android.util.TypedValue
import android.view.View
import com.ratskey.v2.data.FontRepository
import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.forTypingLanguage
import com.ratskey.v2.ime.KeyAlternates
import com.ratskey.v2.ime.ShiftMode
import com.ratskey.v2.layout.KeyboardLayout
import com.ratskey.v2.layout.KeyboardSelection
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.layout.PositionedKey
import com.ratskey.v2.ui.GlobeIndicator
import com.ratskey.v2.ui.KeyLabelSizing
import com.ratskey.v2.ui.KeyboardHeightPolicy
import com.ratskey.v2.ui.KeyboardTypography
import com.ratskey.v2.ui.NativeUiTokens
import com.ratskey.v2.ui.ShiftIndicator
import com.ratskey.v2.ui.shader
import com.ratskey.v2.ui.shared.ColorContrast
import kotlin.math.roundToInt

/** A screen-scoped, bounded cache of prepared drawing commands. No persistent bitmap cache. */
internal class KeyboardPreviewCache(context: Context, private val layouts: LayoutRepository) {
    companion object {
        const val MAX_SCENES = 16
        const val MAX_LAYOUTS = 6
    }

    private data class LayoutKey(val name: String, val width: Int, val rowHeight: Int)
    private val geometry = LruCache<LayoutKey, KeyboardLayout>(MAX_LAYOUTS)
    private val scenes = LruCache<PreviewRequest, PreparedKeyboardPreview>(MAX_SCENES)
    private val fonts = FontRepository(context)
    private val metrics = context.resources.displayMetrics

    internal val sceneCount get() = scenes.size()
    internal val layoutCount get() = geometry.size()
    fun layoutNames(selection: KeyboardSelection.State) = layouts.names(selection.language, selection.layout)
    fun rows(name: String) = layouts.rowCount(name)

    fun draw(canvas: Canvas, request: PreviewRequest) {
        val prepared = scenes.get(request) ?: run {
            val key = LayoutKey(request.displayName, request.width, request.rowHeight)
            val layout = geometry.get(key) ?: layouts.build(key.name, key.width, key.rowHeight).also { geometry.put(key, it) }
            PreparedKeyboardPreview(request, layout, fonts, metrics).also { scenes.put(request, it) }
        }
        prepared.draw(canvas)
    }

    fun discard(request: PreviewRequest?) {
        if (request != null) scenes.remove(request)
    }
}

/** Identity-keyed request: each view updates its scene only when theme/layout/size changes. */
internal class PreviewRequest(
    val displayName: String,
    val languageCode: String,
    val rtlLanguage: Boolean,
    val theme: KeyboardTheme,
    val typography: KeyboardTypography,
    val width: Int,
    val rowHeight: Int,
    val rows: Int,
    val candidateHeight: Int,
) {
    val height = rows * rowHeight + candidateHeight
}

/**
 * Paint-only preview using real layout assets and font/color roles.
 * It never creates a gesture controller, keyboard session, recognition engine or editor.
 */
internal class KeyboardPreviewView(
    context: Context,
    private val cache: KeyboardPreviewCache,
    private val miniature: Boolean = false,
    private val candidates: Boolean = miniature,
    private val fixedHeightDp: Int? = null,
) : View(context) {
    private data class Snapshot(
        val selection: KeyboardSelection.State,
        val theme: KeyboardTheme,
        val typography: KeyboardTypography,
        val heightStep: Int,
    )
    private var snapshot: Snapshot? = null
    private var request: PreviewRequest? = null
    internal val displayName: String? get() = request?.displayName
    internal val renderedTheme: KeyboardTheme? get() = snapshot?.theme

    init {
        // The keyboard's physical key order is unchanged by the settings locale.
        layoutDirection = LAYOUT_DIRECTION_LTR
        isClickable = false
        isFocusable = false
    }

    fun show(theme: KeyboardTheme, selection: KeyboardSelection.State, typography: KeyboardTypography, heightStep: Int) {
        val next = Snapshot(selection, theme.forTypingLanguage(selection.language.code),
            typography, KeyboardHeightPolicy.normalize(heightStep))
        if (snapshot == next) return
        snapshot = next
        cache.discard(request)
        request = null
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = resolveSize(resources.displayMetrics.widthPixels, widthMeasureSpec).coerceAtLeast(1)
        val state = snapshot
        if (state == null) {
            setMeasuredDimension(width, resolveSize(0, heightMeasureSpec))
            return
        }
        val m = resources.displayMetrics
        val display = cache.layoutNames(state.selection).first
        val rows = cache.rows(display)
        val portrait = resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val automatic = KeyboardHeightPolicy.automaticRowHeightPx(
            m.density, (m.xdpi + m.ydpi) / 2f, m.heightPixels, portrait,
        )
        val rowHeight = fixedHeightDp?.let {
            (it * m.density / rows).roundToInt().coerceAtLeast(1)
        } ?: KeyboardHeightPolicy.rowHeightPx(state.heightStep, rows, automatic,
            KeyboardHeightPolicy.screenBudgetPx(m.heightPixels, !portrait,
                (NativeUiTokens.keyboardToolbarBudgetDp * m.density).roundToInt()))
        // A miniature is a uniformly scaled device-sized deck, not an independently squeezed layout.
        val logicalWidth = if (miniature) maxOf(width, m.widthPixels) else width
        val candidateHeight = if (candidates) (NativeUiTokens.imeToolbarHeightDp * m.density).roundToInt() else 0
        val old = request
        if (old == null || old.width != logicalWidth || old.rowHeight != rowHeight || old.candidateHeight != candidateHeight ||
            old.displayName != display) {
            cache.discard(old)
            request = PreviewRequest(display, state.selection.language.code, state.selection.language.rtl,
                state.theme, state.typography, logicalWidth, rowHeight, rows, candidateHeight)
        }
        val wantedHeight = (checkNotNull(request).height * (width.toFloat() / logicalWidth)).roundToInt().coerceAtLeast(1)
        setMeasuredDimension(width, resolveSize(wantedHeight, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val scene = request ?: return
        val scale = minOf(width.toFloat() / scene.width, height.toFloat() / scene.height)
        if (scale <= 0) return
        canvas.save()
        canvas.translate((width - scene.width * scale) / 2f, (height - scene.height * scale) / 2f)
        canvas.scale(scale, scale)
        cache.draw(canvas, scene)
        canvas.restore()
    }
}

/** Shapes, shaders and glyph extents are prepared on the first draw or cache miss, then reused. */
private class PreparedKeyboardPreview(
    request: PreviewRequest,
    layout: KeyboardLayout,
    fonts: FontRepository,
    metrics: android.util.DisplayMetrics,
) {
    private val palette = request.theme
    private val density = metrics.density
    private val keyStyle = palette.appearance.keys.normalized()
    private val glow = palette.appearance.textGlow
    private val glowRadius = glow.radiusDp * density
    private val glowColor = glow.shadowColor()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val measure = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Rect()
    private val board = RectF(0f, 0f, request.width.toFloat(), (request.rows * request.rowHeight).toFloat())
    private val deckShader = palette.deckFill.shader(board)
    private val candidateBoard = RectF(0f, 0f, board.width(), request.candidateHeight.toFloat())
    private val candidateShader = palette.deckFill.shader(candidateBoard)
    private val keyShader = if (palette.keyFill.continuous) palette.keyFill.shader(board) else null
    private val functionShader = if (palette.functionFill.continuous) palette.functionFill.shader(board) else null
    private val globe = GlobeIndicator()
    private val shift = ShiftIndicator()
    private val globeDiameter = sp(request.typography.keySp / 2f, metrics)
    private val borderWidth = keyStyle.borderDp * density
    private val primaryAccent = if (ColorContrast.ratio(palette.accent, palette.deck) >= 3) palette.accent else palette.text

    private data class Label(val text: String, val size: Float, val x: Float, val baseline: Float, val face: Typeface)
    private data class KeyVisual(
        val code: Int,
        val rect: RectF,
        val color: Int,
        val radius: Float,
        val shader: Shader?,
        val label: Label?,
        val hint: Label?,
    )

    private val keys: List<KeyVisual> = layout.keys.map { key ->
        val geo = key.geometry
        val gap = minOf(keyStyle.gapDp * density, (minOf(geo.width, geo.height) - 1f).coerceAtLeast(0f) / 2f)
        val rect = RectF(geo.x + gap, geo.y + gap, geo.x + geo.width - gap, geo.y + geo.height - gap)
        val function = key.spec.code < 0 || key.spec.code == 10
        val fill = if (function) palette.functionFill else palette.keyFill
        val shade = if (fill.continuous) {
            if (function) functionShader else keyShader
        } else fill.shader(rect)
        val radius = minOf(keyStyle.radiusDp * density, rect.width() / 2f, rect.height() / 2f).coerceAtLeast(0f)
        val code = key.spec.code
        val value = keyLabel(key)
        val padding = 1.5f * density
        val availableWidth = (rect.width() - 2 * padding).coerceAtLeast(1f)
        var mainTop = rect.top + padding
        val hint = if (code == 46 || code < 0) null else KeyAlternates.choices(
            code, key.spec.codes.drop(1), request.rtlLanguage, request.languageCode,
        ).firstOrNull()?.let(KeyAlternates::label)
        val hintVisual = hint?.let {
            val face = fonts.resolveForText(palette.appearance.keyFont, it)
            val size = fit(it, face, minOf(sp(request.typography.hintSp.toFloat(), metrics), rect.height() * .29f),
                (availableWidth - 2 * density).coerceAtLeast(1f), rect.height() * .28f)
            val baseline = rect.top + 2 * density - ink.top
            mainTop = (baseline + ink.bottom + padding).coerceAtLeast(mainTop)
            Label(it, size, rect.right - 3 * density, baseline, face)
        }
        val label = if (code == -1 || code == -120 || value.isEmpty()) null else {
            val face = fonts.resolveForText(palette.appearance.keyFont, value)
            val requested = sp(request.typography.keySp * if (code == 32 || code == -2) 15f / 21f else 1f, metrics)
            val bottom = rect.bottom - padding
            val size = fit(value, face, requested, availableWidth, (bottom - mainTop).coerceAtLeast(1f))
            val preferred = rect.centerY() - (measure.ascent() + measure.descent()) / 2
            val minBaseline = mainTop - ink.top
            val maxBaseline = bottom - ink.bottom
            val baseline = if (minBaseline <= maxBaseline) preferred.coerceIn(minBaseline, maxBaseline)
                else (minBaseline + maxBaseline) / 2
            Label(value, size, rect.centerX(), baseline, face)
        }
        KeyVisual(code, rect, if (function) palette.function else palette.key, radius, shade, label, hintVisual)
    }
    private val candidateLabels: List<Label> = if (request.candidateHeight == 0) emptyList() else {
        val names = sampleWords(request.languageCode)
        val cellWidth = candidateBoard.width() / names.size
        names.mapIndexed { index, sample ->
            val choice = palette.appearance.candidateFont.let {
                if (index == 0) it.copy(weight = maxOf(it.weight, 700)) else it
            }
            val face = fonts.resolveForText(choice, sample)
            val size = fit(sample, face, sp(request.typography.candidateSp.toFloat(), metrics),
                (cellWidth - 10 * density).coerceAtLeast(1f), candidateBoard.height() * .72f)
            Label(sample, size, (index + .5f) * cellWidth,
                candidateBoard.centerY() - (measure.ascent() + measure.descent()) / 2, face)
        }
    }

    private fun fit(value: String, face: Typeface, requested: Float, width: Float, height: Float): Float {
        measure.typeface = face
        measure.textSize = requested
        measure.getTextBounds(value, 0, value.length, ink)
        measure.textSize = KeyLabelSizing.fit(requested, maxOf(measure.measureText(value), ink.width().toFloat()),
            ink.height().toFloat(), width, height)
        measure.getTextBounds(value, 0, value.length, ink)
        return measure.textSize
    }

    private fun keyLabel(key: PositionedKey): String = when (val code = key.spec.code) {
        -1, -120 -> ""
        -2 -> key.spec.label.ifEmpty { "123" }
        -5 -> "⌫"
        32 -> "space"
        10 -> "↵"
        else -> key.spec.label.ifEmpty {
            if (code >= 0 && Character.isValidCodePoint(code)) String(Character.toChars(code)) else ""
        }
    }

    private fun drawSurface(canvas: Canvas, rect: RectF, color: Int, shader: Shader?) {
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRect(rect, paint)
        if (shader != null) {
            paint.color = Color.WHITE
            paint.shader = shader
            canvas.drawRect(rect, paint)
            paint.shader = null
        }
    }

    private fun drawLabel(canvas: Canvas, label: Label, color: Int, align: Paint.Align, shadow: Boolean, alpha: Int = 255) {
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.textAlign = align
        paint.typeface = label.face
        paint.textSize = label.size
        if (alpha != 255) paint.alpha = alpha
        if (shadow) paint.setShadowLayer(glowRadius, 0f, 0f, glowColor)
        canvas.drawText(label.text, label.x, label.baseline, paint)
        if (shadow) paint.clearShadowLayer()
        if (alpha != 255) paint.alpha = 255
    }

    fun draw(canvas: Canvas) {
        canvas.save()
        if (candidateLabels.isNotEmpty()) {
            drawSurface(canvas, candidateBoard, palette.deck, candidateShader)
            val width = candidateBoard.width() / candidateLabels.size
            for (i in candidateLabels.indices) {
                drawLabel(canvas, candidateLabels[i], if (i == 0) primaryAccent else palette.text,
                    Paint.Align.CENTER, glow.active(glow.candidates))
                paint.color = palette.border
                paint.strokeWidth = density
                if (i != candidateLabels.lastIndex) {
                    val x = (i + 1) * width
                    canvas.drawLine(x, candidateBoard.height() * .18f, x, candidateBoard.height() * .82f, paint)
                }
            }
            paint.color = primaryAccent
            canvas.drawRect(0f, candidateBoard.bottom - 2 * density, width, candidateBoard.bottom, paint)
            canvas.translate(0f, candidateBoard.height())
        }
        drawSurface(canvas, board, palette.deck, deckShader)
        for (i in keys.indices) {
            val key = keys[i]
            paint.style = Paint.Style.FILL
            paint.color = key.color
            canvas.drawRoundRect(key.rect, key.radius, key.radius, paint)
            if (key.shader != null) {
                paint.color = Color.WHITE
                paint.shader = key.shader
                canvas.drawRoundRect(key.rect, key.radius, key.radius, paint)
                paint.shader = null
            }
            if (borderWidth > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = borderWidth
                paint.color = palette.border
                canvas.drawRoundRect(key.rect, key.radius, key.radius, paint)
            }
            when (key.code) {
                -1 -> shift.draw(canvas, key.rect, ShiftMode.OFF, palette.text, density)
                -120 -> globe.draw(canvas, key.rect, palette.text, globeDiameter, density)
                else -> {
                    key.label?.let { drawLabel(canvas, it, palette.text, Paint.Align.CENTER, glow.active(glow.keys)) }
                    key.hint?.let { drawLabel(canvas, it, palette.text, Paint.Align.RIGHT, glow.active(glow.hints), 200) }
                }
            }
        }
        canvas.restore()
    }

    private companion object {
        fun sp(value: Float, metrics: android.util.DisplayMetrics) =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, metrics)

        // Synthetic, public sample words only; never read candidate/session/user text.
        fun sampleWords(language: String): List<String> = when (language) {
            "ar" -> listOf("مرحبا", "شكرا", "سلام")
            "de" -> listOf("hallo", "welt", "danke")
            "es" -> listOf("hola", "mundo", "gracias")
            "fr" -> listOf("bonjour", "monde", "merci")
            "hu" -> listOf("szia", "világ", "köszönöm")
            "it" -> listOf("ciao", "mondo", "grazie")
            else -> listOf("hello", "world", "thanks")
        }
    }
}
