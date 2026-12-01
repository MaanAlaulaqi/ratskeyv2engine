package com.ratskey.v2.test

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.GridView
import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.KeyAppearance
import com.ratskey.v2.data.SymbolDensity
import com.ratskey.v2.ime.ShiftMode
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.layout.PositionedKey
import com.ratskey.v2.ui.GestureKeyboardView
import com.ratskey.v2.ui.NativeUiTokens
import com.ratskey.v2.ui.PickerDensity
import com.ratskey.v2.ui.SymbolPicker
import com.ratskey.v2.ui.TouchBatch
import kotlin.math.roundToInt

/** Visual key geometry may vary while pointer geometry remains exactly identical. */
internal object AppearanceVisualAudit {
    fun run(context: Context) {
        val theme = KeyboardTheme.carbon()
        val layouts = LayoutRepository(context)
        val language = layouts.language("ar")
        val view = GestureKeyboardView(context, layouts, object : GestureKeyboardView.Events {
            override fun capital() = false
            override fun shiftMode() = ShiftMode.OFF
            override fun canRecognize() = false
            override fun onBatch(batch: TouchBatch) = error("Preview committed input")
            override fun onModifier(code: Int) = error("Preview modified input")
            override fun onLongPress(key: PositionedKey, capital: Boolean) = false
        }, previewHeightDp = 150)
        view.showLayout(language.layout, language.alpha)
        view.measure(View.MeasureSpec.makeMeasureSpec(420, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val baseline = checkNotNull(view.recognitionGeometry).keys.toList()
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            for (style in listOf(KeyAppearance(), KeyAppearance(0f, 0f, 0f), KeyAppearance(18f, 5f, 3f))) {
                view.theme = theme.copy(appearance = theme.appearance.copy(keys = style))
                check(view.recognitionGeometry?.keys == baseline)
                view.draw(Canvas(bitmap))
            }
            view.theme = theme
            view.draw(Canvas(bitmap))
            val original = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(original, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            view.theme = theme.copy(appearance = theme.appearance.copy(
                textGlow = com.ratskey.v2.data.TextGlow(0xffff0077.toInt(), 4f, 100, keys = true, hints = true)))
            view.draw(Canvas(bitmap))
            val glowing = IntArray(original.size)
            bitmap.getPixels(glowing, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            check(!original.contentEquals(glowing)) { "Text glow did not change rendered pixels" }
            check(view.recognitionGeometry?.keys == baseline)
            view.theme = theme
            view.draw(Canvas(bitmap))
            bitmap.getPixels(glowing, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            check(original.contentEquals(glowing)) { "Disabling glow did not restore baseline pixels" }
        } finally { bitmap.recycle() }

        fun findGrid(v: View): GridView? {
            if (v is GridView) return v
            if (v is ViewGroup) for (i in 0 until v.childCount)
                findGrid(v.getChildAt(i))?.let { return it }
            return null
        }
        val width = context.resources.displayMetrics.widthPixels
        val widthDp = (width / context.resources.displayMetrics.density).roundToInt()
        for (density in SymbolDensity.entries) {
            val picker = SymbolPicker(context, "emoji", theme.copy(
                appearance = theme.appearance.copy(density = density)), { false }, {}, {})
            try {
                picker.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY))
                picker.layout(0, 0, width, 600)
                val expected = NativeUiTokens.pickerGrid(widthDp, false,
                    if (density == SymbolDensity.COMPACT) PickerDensity.COMPACT else PickerDensity.COMFORTABLE,
                    context.resources.configuration.fontScale).columns
                check(findGrid(picker)?.numColumns == expected)
                fun tab(v: View, label: String): View? {
                    if (v.contentDescription?.toString() == label) return v
                    if (v is ViewGroup) for (i in 0 until v.childCount)
                        tab(v.getChildAt(i), label)?.let { return it }
                    return null
                }
                val tabs = listOf("Emoji", "Unicode", "Emotes").map { checkNotNull(tab(picker, it)) }
                val widths = tabs.map { it.width }
                check(widths.max() - widths.min() <= 1) { "Picker tabs are not evenly spaced: $widths" }
                check(widths.all { it > 0 })
                check(tabs.zipWithNext().all { (a, b) -> a.right == b.left })

            } finally { picker.close() }
        }
    }
}
