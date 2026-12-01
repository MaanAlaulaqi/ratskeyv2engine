package com.ratskey.v2.data

/**
 * Category IDs are the stable values written into the pinned emoji catalog by
 * tools/emoji/import_unicode.py, not positions in the UI's filter row.
 *
 * The Unicode heart subgroup is deliberately split out of Smileys & Emotion.
 */
internal enum class EmojiCategory(val catalogId: Int, val label: String) {
    FACES(0, "Faces"),
    PEOPLE(1, "People"),
    HEARTS(2, "Hearts"),
    ANIMALS(3, "Animals"),
    FOOD(4, "Food"),
    ACTIVITIES(5, "Activities"),
    TRAVEL(6, "Travel"),
    OBJECTS(7, "Objects"),
    FLAGS(8, "Flags"),
    SYMBOLS(9, "Symbols"),
    COMPONENTS(10, "Components"),
}
