package com.ratskey.v2.test

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.ratskey.v2.data.FontCatalog
import com.ratskey.v2.data.FontChoice
import com.ratskey.v2.data.FontRepository
import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.LanguageFontOverride
import com.ratskey.v2.data.forTypingLanguage
import com.ratskey.v2.ime.ShiftMode
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.layout.PositionedKey
import com.ratskey.v2.ui.GestureKeyboardView
import com.ratskey.v2.ui.KeyboardDisplayBar
import com.ratskey.v2.ui.KeyboardTypography
import com.ratskey.v2.ui.TouchBatch

/** Actual asset load and coverage checks plus unchanged geometry on an Android Canvas. */
internal object FontLibraryAudit {
    fun run(context: Context) {
        // Inject a failed load into an isolated cache. A fallback must not become
        // a permanently cached success, and a successful retry should be reused.
        val isolatedCache = android.util.LruCache<String, Typeface>(2)
        var attempts = 0
        check(FontRepository.cachedFace(isolatedCache, "face") { attempts++; null } == null)
        check(isolatedCache.size() == 0)
        check(FontRepository.cachedFace(isolatedCache, "face") { attempts++; Typeface.DEFAULT_BOLD } === Typeface.DEFAULT_BOLD)
        check(FontRepository.cachedFace(isolatedCache, "face") { error("Reloaded successful face") } === Typeface.DEFAULT_BOLD)
        check(attempts == 2)
        val repository = FontRepository(context)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        check(repository.resolve(FontChoice()) === Typeface.DEFAULT)
        check(repository.resolve(FontChoice("../../untrusted-path")) === Typeface.DEFAULT)
        check(repository.resolve(FontChoice("unknown-font")) === Typeface.DEFAULT)
        check(FontCatalog.entries.size >= 42)
        for (entry in FontCatalog.entries) {
            val choice = FontChoice(entry.id)
            val face = repository.resolve(choice)
            check(face !== Typeface.DEFAULT) { "Bundled face did not load: ${entry.id}" }
            check(repository.resolve(choice) === face) { "Face not reused: ${entry.id}" }
            check(repository.resolve(FontChoice(entry.id, entry.maxWeight)) !== Typeface.DEFAULT)
            for (label in listOf("A", "z", "é", "ñ", "ő", "ß", "😀", "سلام", "ع")) {
                paint.typeface = repository.resolveForText(choice, label)
                val single = label.codePointCount(0, label.length) == 1
                if (single) check(paint.hasGlyph(label)) {
                    "No glyph/fallback for ${entry.id}: $label"
                }
                check(paint.measureText(label) > 0) { "Zero-width label: ${entry.id}" }
            }
        }
        val additionalArabic = FontCatalog.entries.filter { it.category == "Arabic" && it.supportsArabic }
        check(additionalArabic.size >= 8)
        for (entry in additionalArabic) {
            val choice = FontChoice(entry.id)
            val face = repository.resolve(choice)
            check(repository.resolveForText(choice, "سلام") === face) {
                "Selected Arabic family fell back despite verified native script: ${entry.id}"
            }
            paint.typeface = face
            for (cp in (0x0621..0x063A).toList() + (0x0641..0x064A).toList()) {
                check(paint.hasGlyph(String(Character.toChars(cp)))) {
                    "Arabic letter missing for ${entry.id}: U+${cp.toString(16)}"
                }
            }
        }
        check(FontRepository.cachedFaceCount() <= FontRepository.MAX_CACHED_FACES)
        val arabic = repository.resolveForText(FontChoice("courier-prime"), "سلام")
        check(arabic === repository.resolve(FontChoice("noto-sans-arabic")))
        val courier = repository.resolve(FontChoice("courier-prime"))
        for (label in listOf("", "space", "?123")) {
            check(repository.resolveForText(FontChoice("courier-prime"), label) === courier) {
                "Multi-letter or empty label incorrectly lost selected font: $label"
            }
        }
        val layouts = LayoutRepository(context)
        val receiver = object : GestureKeyboardView.Events {
            override fun capital() = false
            override fun shiftMode() = ShiftMode.OFF
            override fun canRecognize() = false
            override fun onBatch(batch: TouchBatch) = error("Preview committed a gesture")
            override fun onModifier(code: Int) = error("Preview modified editor")
            override fun onLongPress(key: PositionedKey, capital: Boolean) = false
        }
        val theme = KeyboardTheme.carbon()
        val fonts = listOf("courier-prime", "noto-sans", "press-start-2p", "noto-naskh-arabic", "amiri", "cairo")
        for (languageCode in listOf("en", "ar")) {
            val language = layouts.language(languageCode)
            for (width in listOf(1080, 420)) {
                val view = GestureKeyboardView(context, layouts, receiver, previewHeightDp = 220)
                view.showLayout(language.layout, language.alpha)
                fun size() {
                    view.measure(
                        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    )
                    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                }
                view.theme = theme
                size()
                val original = requireNotNull(view.recognitionGeometry).keys.toList()
                val dimensions = view.width to view.height
                val bitmap = Bitmap.createBitmap(dimensions.first, dimensions.second, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bitmap)
                    for (id in fonts) {
                        view.theme = theme.copy(appearance = theme.appearance.copy(keyFont = FontChoice(id)))
                        size()
                        check(requireNotNull(view.recognitionGeometry).keys == original) {
                            "Font $id changed hit geometry for $languageCode at ${width}px"
                        }
                        check(dimensions == (view.width to view.height)) { "Font $id resized deck" }
                        view.draw(canvas)
                    }
                } finally {
                    view.resetTouches()
                    bitmap.recycle()
                }
            }
        }
        // App locale changes text direction of chrome, never physical keys or language codes.
        val arabicContext = context.createConfigurationContext(android.content.res.Configuration(context.resources.configuration).apply {
            setLocale(java.util.Locale.forLanguageTag("ar"))
        })
        check(arabicContext.getString(com.ratskey.v2.R.string.symbol_emoji) != context.getString(com.ratskey.v2.R.string.symbol_emoji))
        check(arabicContext.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL)
        for (code in listOf("en", "ar")) {
            val language = layouts.language(code)
            val views = listOf(context, arabicContext).map { ctx ->
                GestureKeyboardView(ctx, layouts, receiver, previewHeightDp = 220).apply {
                    showLayout(language.layout, language.alpha)
                    measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    layout(0, 0, measuredWidth, measuredHeight)
                }
            }
            check(views.all { it.layoutDirection == View.LAYOUT_DIRECTION_LTR })
            check(views[0].recognitionGeometry!!.keys == views[1].recognitionGeometry!!.keys)
        }
        val bar = KeyboardDisplayBar(context)
        bar.appearance(
            theme.copy(appearance = theme.appearance.copy(candidateFont = FontChoice("courier-prime"))),
            KeyboardTypography(),
        )
        bar.render(KeyboardDisplayBar.Mode.CANDIDATES, listOf(
            KeyboardDisplayBar.Item("hello", {}),
            KeyboardDisplayBar.Item("سلام", {}),
        ))
        fun findLabel(v: View, label: String): TextView? {
            if (v is TextView && v.text.toString() == label) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) {
                findLabel(v.getChildAt(i), label)?.let { return it }
            }
            return null
        }
        val arabicCell = requireNotNull(findLabel(bar, "سلام"))
        check(arabicCell.typeface == repository.resolve(FontChoice("noto-sans-arabic"))) {
            "Arabic candidate did not use cached script fallback"
        }

        val scopedTheme = theme.copy(appearance = theme.appearance.copy(
            candidateFont = FontChoice("courier-prime"),
            languageFonts = mapOf("ar" to LanguageFontOverride(candidateFont = FontChoice("amiri"))),
        ))
        fun renderScopedCandidates() = bar.render(KeyboardDisplayBar.Mode.CANDIDATES, listOf(
            KeyboardDisplayBar.Item("hello", {}), KeyboardDisplayBar.Item("سلام", {})))
        bar.appearance(scopedTheme.forTypingLanguage("ar"), KeyboardTypography())
        renderScopedCandidates()
        check(requireNotNull(findLabel(bar, "سلام")).typeface == repository.resolve(FontChoice("amiri")))
        bar.appearance(scopedTheme.forTypingLanguage("en"), KeyboardTypography())
        renderScopedCandidates()
        check(requireNotNull(findLabel(bar, "سلام")).typeface == repository.resolve(FontChoice("noto-sans-arabic")))
        bar.render(KeyboardDisplayBar.Mode.CANDIDATES, listOf(KeyboardDisplayBar.Item("hello", {})))
        check(arabicCell.text.isEmpty() && arabicCell.contentDescription == null &&
            !arabicCell.hasOnClickListeners() && !arabicCell.isClickable) {
            "Unused candidate cell retained a prior editor label or action"
        }

        // Inspect the real toolbar state transitions, not just a model of them.
        fun visible(v: View, label: String): Boolean {
            if (v.visibility != View.VISIBLE) return false
            if (v is TextView && v.text.toString() == label) return true
            if (v is ViewGroup) for (i in 0 until v.childCount)
                if (visible(v.getChildAt(i), label)) return true
            return false
        }
        fun toolGroup(v: View): View? {
            if (v.contentDescription == "Swipeable keyboard toolbar") return v
            if (v is ViewGroup) for (i in 0 until v.childCount)
                toolGroup(v.getChildAt(i))?.let { return it }
            return null
        }
        fun item(label: String) = KeyboardDisplayBar.Item(label, { error("Unexpected tool activation") })
        val pages = listOf(listOf(item("Emoji"), item("Copy"), item("Paste")),
            listOf(item("Unicode"), item("Emotes")), listOf(item("Language"), item("Layout"), item("Settings")))
        bar.renderTools(pages)
        val tools = checkNotNull(toolGroup(bar))
        check(tools.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null))
        check(visible(bar, "Unicode") && !visible(bar, "Copy"))
        bar.render(KeyboardDisplayBar.Mode.CANDIDATES, listOf(item("cat"), item("car")))
        check(visible(bar, "cat") && !visible(bar, "Unicode"))
        check(!tools.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null))
        bar.renderTools(pages)
        check(visible(bar, "Unicode") && !visible(bar, "Copy")) { "Idle toolbar page was not restored after candidates" }
        bar.renderTools(listOf(listOf(item("Paste")), emptyList(), pages.last()))
        check(!visible(bar, "Copy") && !visible(bar, "Unicode"))
        check(tools.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, null))
        check(visible(bar, "Paste") && !visible(bar, "Copy") && !visible(bar, "Emotes"))

    }
}
