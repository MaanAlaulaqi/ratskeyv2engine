package com.ratskey.v2.data

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.util.LruCache

/**
 * Resolves presentation fonts only. Call while preparing visual labels, never during
 * gesture recognition. Files are found through the static catalog, not a profile path.
 * The process-wide cache is bounded so browsing every face cannot retain them all.
 */
class FontRepository(context: Context) {
    private val assets = context.applicationContext.assets
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun resolve(choice: FontChoice): Typeface {
        val normalized = choice.normalized()
        val entry = FontCatalog.find(normalized.id)
            ?: return system(normalized.weight)
        val weight = entry.supportedWeight(normalized.weight)
        val key = "${entry.id}:$weight"
        return cachedFace(cache, key) { loadFace(entry, weight) } ?: system(weight)
    }

    private fun loadFace(entry: FontEntry, weight: Int): Typeface? =
        try {
            if (Build.VERSION.SDK_INT >= 26 && entry.variableWeight) {
                Typeface.Builder(assets, entry.assetPath)
                    .setFontVariationSettings("'wght' $weight")
                    .setWeight(weight)
                    .build() ?: Typeface.createFromAsset(assets, entry.assetPath)
            } else if (Build.VERSION.SDK_INT >= 26) {
                Typeface.Builder(assets, entry.assetPath).setWeight(weight).build()
                    ?: Typeface.createFromAsset(assets, entry.assetPath)
            } else {
                // Older Android has no public variable-axis API. Use the original default
                // face where its loader supports it, otherwise the normal system fallback.
                Typeface.createFromAsset(assets, entry.assetPath)
            }
        } catch (_: Exception) {
            null
        }

    /**
     * Preserve a chosen face where possible; for Arabic, choose the bundled Noto fallback
     * if the face lacks Arabic coverage. Android's native fallback handles other scripts
     * and emoji; Paint.hasGlyph gives a final safeguard for unsupported characters.
     */
    @Synchronized
    fun resolveForText(choice: FontChoice, text: String): Typeface {
        val entry = FontCatalog.find(choice.normalized().id)
        val selected = if (entry != null && !entry.supportsArabic && containsArabic(text)) {
            resolve(FontChoice("noto-sans-arabic", choice.weight))
        } else if (entry != null && !entry.supportsLatin && containsLatin(text)) {
            system(choice.normalized().weight)
        } else {
            resolve(choice)
        }
        if (text.isEmpty() || selected === Typeface.DEFAULT) return selected
        glyphPaint.typeface = selected
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            // Combining marks and shaping/variation controls aren't stand-alone glyphs.
            // Preserve the full string for Android's native shaping, especially ZWJ emoji.
            val type = Character.getType(cp)
            if (Character.isWhitespace(cp) || Character.isISOControl(cp) ||
                type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt() ||
                type == Character.FORMAT.toInt() ||
                cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF
            ) continue
            if (!glyphPaint.hasGlyph(String(Character.toChars(cp)))) {
                return system(choice.normalized().weight)
            }
        }
        return selected
    }

    internal fun containsArabic(text: String): Boolean = containsCodePoint(text) {
        it in 0x0600..0x06FF || it in 0x0750..0x077F || it in 0x0870..0x089F ||
            it in 0x08A0..0x08FF || it in 0xFB50..0xFDFF || it in 0xFE70..0xFEFF ||
            it in 0x1EE00..0x1EEFF
    }

    private fun containsLatin(text: String): Boolean = containsCodePoint(text) {
        it in 0x0041..0x005A || it in 0x0061..0x007A || it in 0x00C0..0x024F ||
            it in 0x1E00..0x1EFF
    }

    private inline fun containsCodePoint(text: String, predicate: (Int) -> Boolean): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (predicate(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private fun system(weight: Int): Typeface {
        val w = weight.coerceIn(100, 900)
        if (w == 400) return Typeface.DEFAULT
        return if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, w, false)
        else if (w >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    companion object {
        internal const val MAX_CACHED_FACES = 12
        private val cache = LruCache<String, Typeface>(MAX_CACHED_FACES)
        internal fun cachedFaceCount(): Int = synchronized(cache) { cache.size() }

        /** A failed asset load is not a successful face; allow a later lookup to retry. */
        internal fun cachedFace(cache: LruCache<String, Typeface>, key: String, load: () -> Typeface?): Typeface? =
            synchronized(cache) {
                cache.get(key) ?: load()?.also { cache.put(key, it) }
            }
    }
}
