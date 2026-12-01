package com.ratskey.v2.data

/** A vetted, immutable offline catalog; profile IDs never become arbitrary asset paths.
 * Weight ranges reflect the shipped face, intersected with the profile's 100–900 range.
 */
data class FontEntry(
    val id: String,
    val label: String,
    val category: String,
    val minWeight: Int,
    val maxWeight: Int,
    val supportsLatin: Boolean,
    val supportsArabic: Boolean,
) {
    val assetPath: String get() = "${FontCatalog.ASSET_ROOT}/$id/font.ttf"
    val licensePath: String get() = "${FontCatalog.ASSET_ROOT}/$id/OFL.txt"
    val variableWeight: Boolean get() = minWeight != maxWeight

    fun supportedWeight(requested: Int): Int = requested.coerceIn(minWeight, maxWeight)
}

/** Catalog data matches the pinned upstream files in catalog-provenance.json. */
object FontCatalog {
    const val ASSET_ROOT = "fonts/personalization"
    const val SYSTEM_ID = FontChoice.SYSTEM
    val entries: List<FontEntry> = listOf(
        FontEntry("inter", "Inter", "Sans", 100, 900, true, false),
        FontEntry("roboto", "Roboto", "Sans", 100, 900, true, false),
        FontEntry("noto-sans", "Noto Sans", "Sans", 100, 900, true, false),
        FontEntry("noto-serif", "Noto Serif", "Serif", 100, 900, true, false),
        FontEntry("noto-sans-mono", "Noto Sans Mono", "Mono", 100, 900, true, false),
        FontEntry("noto-sans-arabic", "Noto Sans Arabic", "Multilingual", 100, 900, true, true),
        FontEntry("noto-naskh-arabic", "Noto Naskh Arabic", "Multilingual", 400, 700, true, true),
        FontEntry("courier-prime", "Courier Prime", "Typewriter", 400, 400, true, false),
        FontEntry("ibm-plex-mono", "IBM Plex Mono", "Mono", 400, 400, true, false),
        FontEntry("jetbrains-mono", "JetBrains Mono", "Mono", 100, 800, true, false),
        FontEntry("fira-code", "Fira Code", "Mono", 300, 700, true, false),
        FontEntry("source-code-pro", "Source Code Pro", "Mono", 200, 900, true, false),
        FontEntry("nunito", "Nunito", "Rounded", 200, 900, true, false),
        FontEntry("quicksand", "Quicksand", "Rounded", 300, 700, true, false),
        FontEntry("comfortaa", "Comfortaa", "Rounded", 300, 700, true, false),
        FontEntry("playfair-display", "Playfair Display", "Serif", 400, 900, true, false),
        FontEntry("libre-baskerville", "Libre Baskerville", "Serif", 400, 700, true, false),
        FontEntry("lora", "Lora", "Serif", 400, 700, true, false),
        FontEntry("vt323", "VT323", "Retro", 400, 400, true, false),
        FontEntry("space-mono", "Space Mono", "Mono", 400, 400, true, false),
        FontEntry("press-start-2p", "Press Start 2P", "Retro", 400, 400, true, false),
        FontEntry("lato", "Lato", "Sans", 400, 400, true, false),
        FontEntry("work-sans", "Work Sans", "Sans", 100, 900, true, false),
        FontEntry("montserrat", "Montserrat", "Sans", 100, 900, true, false),
        FontEntry("oswald", "Oswald", "Display", 200, 700, true, false),
        FontEntry("raleway", "Raleway", "Sans", 100, 900, true, false),
        FontEntry("rubik", "Rubik", "Rounded", 300, 900, true, true),
        FontEntry("b612-mono", "B612 Mono", "Mono", 400, 400, true, false),
        FontEntry("inconsolata", "Inconsolata", "Mono", 200, 900, true, false),
        FontEntry("dm-mono", "DM Mono", "Mono", 400, 400, true, false),
        FontEntry("anonymous-pro", "Anonymous Pro", "Typewriter", 400, 400, true, false),
        FontEntry("archivo", "Archivo", "Sans", 100, 900, true, false),
        FontEntry("lexend", "Lexend", "Sans", 100, 900, true, false),
        FontEntry("poppins", "Poppins", "Sans", 400, 400, true, false),
        FontEntry("amiri", "Amiri", "Arabic", 400, 400, true, true),
        FontEntry("cairo", "Cairo", "Arabic", 200, 900, true, true),
        FontEntry("tajawal", "Tajawal", "Arabic", 400, 400, true, true),
        FontEntry("almarai", "Almarai", "Arabic", 400, 400, true, true),
        FontEntry("reem-kufi", "Reem Kufi", "Arabic", 400, 700, true, true),
        FontEntry("aref-ruqaa", "Aref Ruqaa", "Arabic", 400, 400, true, true),
        FontEntry("noto-kufi-arabic", "Noto Kufi Arabic", "Arabic", 100, 900, true, true),
        FontEntry("markazi-text", "Markazi Text", "Arabic", 400, 700, true, true),
    )
    private val byId = entries.associateBy(FontEntry::id)
    /** Includes the original Android system face, not counted among the bundled families. */
    val ids: List<String> = listOf(SYSTEM_ID) + entries.map(FontEntry::id)
    fun find(id: String): FontEntry? = byId[id]
    fun label(id: String): String = find(id)?.label ?: "System"
}
