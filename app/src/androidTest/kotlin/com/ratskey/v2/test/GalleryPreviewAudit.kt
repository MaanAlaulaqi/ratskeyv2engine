package com.ratskey.v2.test

import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import com.ratskey.v2.R
import com.ratskey.v2.data.AppearanceProfile
import com.ratskey.v2.data.FontChoice
import com.ratskey.v2.data.FontRepository
import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.LanguageFontOverride
import com.ratskey.v2.data.ThemeFill
import com.ratskey.v2.data.ThemeStore
import com.ratskey.v2.layout.KeyboardSelection
import com.ratskey.v2.layout.LayoutRepository
import com.ratskey.v2.ui.GestureKeyboardView
import com.ratskey.v2.ui.KeyboardHeightPolicy
import com.ratskey.v2.ui.KeyboardTypography
import com.ratskey.v2.ui.ThemeManagerActivity
import com.ratskey.v2.ui.settings.appearance.gallery.ThemeGallery
import com.ratskey.v2.ui.settings.appearance.preview.KeyboardPreviewCache
import com.ratskey.v2.ui.settings.appearance.preview.KeyboardPreviewView

/** Real layout/font projection, bounded preview memory and read-only gallery structure. */
internal object GalleryPreviewAudit {
    fun run(instrumentation: Instrumentation, report: StringBuilder) {
        val context = instrumentation.targetContext
        val store = ThemeStore(context)
        val active = store.active()
        val profiles = store.profiles()
        val prefs = context.getSharedPreferences("keyboard_preferences", Context.MODE_PRIVATE)
        val preferencesBefore = prefs.all.toMap()

        instrumentation.runOnMainSync {
            val layouts = LayoutRepository(context)
            val cache = KeyboardPreviewCache(context, layouts)
            val latin = KeyboardSelection.State(layouts.language("en"), "qwerty")
            val arabic = KeyboardSelection.State(layouts.language("ar"), "default")
            val style = AppearanceProfile(keyFont = FontChoice("system", 400),
                candidateFont = FontChoice("system", 400)).withLanguageFonts("ar",
                LanguageFontOverride(FontChoice("amiri", 400), FontChoice("amiri", 700)))
            val view = KeyboardPreviewView(context, cache)
            val testTheme = KeyboardTheme.carbon().copy(appearance = style)
            view.show(testTheme, arabic, KeyboardTypography(), 0)
            draw(view, 320).recycle()
            check(view.displayName == layouts.names(arabic.language, arabic.layout).first)
            check(view.renderedTheme?.appearance?.keyFont == style.keyFontFor("ar"))
            check(view.renderedTheme?.appearance?.candidateFont == style.candidateFontFor("ar"))
            check(!view.isClickable && !view.isFocusable)
            val metrics = context.resources.displayMetrics
            val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
            val automatic = KeyboardHeightPolicy.automaticRowHeightPx(metrics.density,
                (metrics.xdpi + metrics.ydpi) / 2f, metrics.heightPixels, portrait)
            check(view.measuredHeight == automatic * layouts.rowCount(checkNotNull(view.displayName)))

            view.show(testTheme, latin, KeyboardTypography(), 0)
            draw(view, 320).recycle()
            check(view.displayName == layouts.names(latin.language, latin.layout).first)
            check(view.renderedTheme?.appearance?.keyFont == style.keyFontFor("en"))

            // More distinct scenes/layout requests than either capacity must not retain
            // unbounded shaders, geometry, bitmaps or per-profile faces.
            val samples = mutableSetOf<Int>()
            repeat(KeyboardPreviewCache.MAX_SCENES + 8) { i ->
                val color = Color.rgb((32 + i * 37) % 255, (52 + i * 73) % 255, (72 + i * 17) % 255)
                val theme = testTheme.copy(name = "Preview $i", deck = color, deckFill = ThemeFill.solid(color))
                val mini = KeyboardPreviewView(context, cache, miniature = true)
                mini.show(theme, if (i % 2 == 0) latin else arabic, KeyboardTypography(), i % 4)
                val image = draw(mini, 240)
                samples.add(image.getPixel(image.width / 2, 2))
                image.recycle()
            }
            check(samples.size > 2) { "Miniature deck paint did not follow palette colors" }
            check(cache.sceneCount <= KeyboardPreviewCache.MAX_SCENES)
            check(cache.layoutCount <= KeyboardPreviewCache.MAX_LAYOUTS)
            check(FontRepository.cachedFaceCount() <= FontRepository.MAX_CACHED_FACES)
            check(ThemeGallery.columnsFor(350, 1f) == 2)
            check(ThemeGallery.columnsFor(300, 1f) == 1)
            check(ThemeGallery.columnsFor(500, 1.5f) == 1)
        }
        report.appendLine("PASS gallery preview uses typing-language layout/font overrides, actual deck paint, shared height policy and bounded scene/cache sizes")

        val manager = instrumentation.startActivitySync(Intent(context, ThemeManagerActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                fun collect(view: View): Sequence<View> = sequence {
                    yield(view)
                    if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(collect(view.getChildAt(i)))
                }
                val all = collect(manager.window.decorView).toList()
                val thumbnails = all.filterIsInstance<KeyboardPreviewView>()
                check(thumbnails.size == profiles.size) {
                    "Gallery expected ${profiles.size} thumbnails, found ${thumbnails.size}"
                }
                check(all.none { it is GestureKeyboardView })
                val activeLabel = context.getString(R.string.theme_profile_active_description, active.name)
                val activeCards = all.filter { it.contentDescription?.toString() == activeLabel && it.isClickable && it.isSelected }
                check(activeCards.size == 1)
                val selected = KeyboardSelection(prefs, LayoutRepository(context)).current()
                val layoutName = LayoutRepository(context).names(selected.language, selected.layout).first
                check(thumbnails.all { it.displayName == layoutName && !it.isClickable })
                val cards = thumbnails.map { it.parent as View }
                val columns = ThemeGallery.columnsFor(manager.resources.configuration.screenWidthDp - 24,
                    manager.resources.configuration.fontScale)
                val rows = cards.groupBy { it.parent }
                check(rows.values.all { it.size in 1..columns })
                if (columns == 2 && profiles.size >= 2) check(rows.values.any { it.size == 2 })
                val create = context.getString(R.string.theme_create_custom_profile)
                val randomize = context.getString(R.string.theme_randomize_appearance)
                check(all.filterIsInstance<android.widget.Button>().any { it.text == create })
                check(all.filterIsInstance<android.widget.Button>().any { it.text == randomize })
            }
        } finally {
            instrumentation.runOnMainSync { manager.finish() }
            instrumentation.waitForIdleSync()
        }
        check(store.profiles() == profiles && store.active() == active)
        check(prefs.all == preferencesBefore)
        report.appendLine("PASS grouped gallery cards expose active profile and all profiles, adaptive columns, create/randomize actions, no gesture view or preference writes")
    }

    private fun draw(view: View, width: Int): Bitmap {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, width, view.measuredHeight)
        return Bitmap.createBitmap(width, view.measuredHeight, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }
}
