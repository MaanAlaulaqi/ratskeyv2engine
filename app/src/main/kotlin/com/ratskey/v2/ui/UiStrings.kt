package com.ratskey.v2.ui

import android.content.Context
import com.ratskey.v2.R
import com.ratskey.v2.data.*
import com.ratskey.v2.ime.*
import com.ratskey.v2.layout.KeyboardSelection

/** Presentation-only resource resolution. Persisted values and input policy stay locale-neutral. */
internal fun Context.fieldTitle(value: FormattingContext): String = getString(when (value) {
    FormattingContext.NORMAL -> R.string.field_title_normal
    FormattingContext.WEB -> R.string.field_title_web
    FormattingContext.EMAIL -> R.string.field_title_email
    FormattingContext.PASSWORD -> R.string.field_title_password
    FormattingContext.RAW -> R.string.field_title_raw
    FormattingContext.NUMBER -> R.string.field_title_number
    FormattingContext.PHONE -> R.string.field_title_phone
})

internal fun Context.formattingLabel(value: FormattingOption): String = getString(when (value) {
    FormattingOption.CORRECTION -> R.string.formatting_label_correction
    FormattingOption.CAPITALIZATION -> R.string.formatting_label_capitalization
    FormattingOption.SWIPE_SPACE -> R.string.formatting_label_swipe_space
    FormattingOption.PUNCTUATION_SPACE -> R.string.formatting_label_punctuation_space
    FormattingOption.DOUBLE_SPACE -> R.string.formatting_label_double_space
})

internal fun Context.gestureLabel(value: FieldGesture): String = getString(when (value) {
    FieldGesture.PUNCTUATION -> R.string.gesture_label_punctuation
    FieldGesture.WORD_DELETE -> R.string.gesture_label_word_delete
    FieldGesture.TRACKPAD -> R.string.gesture_label_trackpad
    FieldGesture.DOMAIN_PICKER -> R.string.gesture_label_domain_picker
})

internal fun Context.emojiCategoryLabel(value: EmojiCategory): String = getString(when (value) {
    EmojiCategory.FACES -> R.string.emoji_category_faces
    EmojiCategory.PEOPLE -> R.string.emoji_category_people
    EmojiCategory.HEARTS -> R.string.emoji_category_hearts
    EmojiCategory.ANIMALS -> R.string.emoji_category_animals
    EmojiCategory.FOOD -> R.string.emoji_category_food
    EmojiCategory.ACTIVITIES -> R.string.emoji_category_activities
    EmojiCategory.TRAVEL -> R.string.emoji_category_travel
    EmojiCategory.OBJECTS -> R.string.emoji_category_objects
    EmojiCategory.FLAGS -> R.string.emoji_category_flags
    EmojiCategory.SYMBOLS -> R.string.emoji_category_symbols
    EmojiCategory.COMPONENTS -> R.string.emoji_category_components
})

internal fun Context.trailLabel(value: TrailStyle): String = getString(when (value) {
    TrailStyle.CLASSIC -> R.string.trail_label_classic
    TrailStyle.NEON -> R.string.trail_label_neon
    TrailStyle.DOTTED -> R.string.trail_label_dotted
    TrailStyle.SPARKLES -> R.string.trail_label_sparkles
    TrailStyle.CHARACTERS -> R.string.trail_label_characters
    TrailStyle.EMOJI -> R.string.trail_label_emoji
    TrailStyle.COMET -> R.string.trail_label_comet
    TrailStyle.RAINBOW -> R.string.trail_label_rainbow
    TrailStyle.OFF -> R.string.trail_label_off
})

internal fun Context.fillLabel(value: FillMode): String = getString(when (value) {
    FillMode.SOLID -> R.string.fill_label_solid
    FillMode.LINEAR -> R.string.fill_label_linear
    FillMode.RADIAL -> R.string.fill_label_radial
})

internal fun Context.heightLabel(level: Int): String = getString(when (KeyboardHeightPolicy.normalize(level)) {
    1 -> R.string.height_1
    2 -> R.string.height_2
    3 -> R.string.height_3
    else -> R.string.height_0
})

internal fun Context.layoutLabel(id: String): String =
    if (id == "default") getString(R.string.layout_default) else KeyboardSelection.choices[id] ?: getString(R.string.layout_default)

internal fun Context.fontLabel(id: String): String =
    if (FontCatalog.find(id) == null) getString(R.string.font_system_default) else FontCatalog.label(id)

internal fun Context.symbolSectionLabel(section: SymbolSection): String = getString(when (section) {
    SymbolSection.EMOJI -> R.string.symbol_emoji
    SymbolSection.UNICODE -> R.string.symbol_unicode
    SymbolSection.EMOTES -> R.string.symbol_emotes
})
