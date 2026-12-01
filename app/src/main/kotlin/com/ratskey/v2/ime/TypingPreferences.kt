package com.ratskey.v2.ime

import android.content.SharedPreferences

enum class FormattingContext(val prefix: String, val title: String) {
    NORMAL("", "Normal text"),
    WEB("web_", "Web address fields"),
    EMAIL("email_", "Email address fields"),
}

enum class FormattingOption(val preference: String, val label: String, val normalDefault: Boolean) {
    CORRECTION("auto_correct", "Correct typed words", true),
    CAPITALIZATION("auto_cap", "Automatic capitalization", true),
    SWIPE_SPACE("swipe_space", "Space after swiped words", true),
    PUNCTUATION_SPACE("auto_space", "Space after punctuation", false),
    DOUBLE_SPACE("double_space_period", "Double space inserts a period", true);

    fun key(context: FormattingContext) = context.prefix + preference
    fun default(context: FormattingContext) = context == FormattingContext.NORMAL && normalDefault
}

data class FormattingOptions(
    val spaceAfterSwipe: Boolean = true,
    val spaceAfterPunctuation: Boolean = false,
    val capitalize: Boolean = true,
    val correctTypedWords: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
) {
    companion object {
        val DISABLED = FormattingOptions(false, false, false, false, false)
    }
}

/** Persisted preferences are independent of the editor's security and capability policy. */
data class TypingPreferences(
    val normal: FormattingOptions = FormattingOptions(),
    val web: FormattingOptions = FormattingOptions.DISABLED,
    val email: FormattingOptions = FormattingOptions.DISABLED,
) {
    fun effective(policy: EditorPolicy): FormattingOptions {
        if (policy.literal || policy.password) return FormattingOptions.DISABLED
        val requested = when {
            policy.webAddress -> web
            policy.address -> email
            else -> normal
        }
        return if (!policy.suggestions && requested.correctTypedWords)
            requested.copy(correctTypedWords = false)
        else requested
    }

    companion object {
        fun isPreference(key: String?) =
            FormattingContext.entries.any { context ->
                FormattingOption.entries.any { it.key(context) == key }
            }

        fun read(prefs: SharedPreferences): TypingPreferences {
            fun readContext(context: FormattingContext): FormattingOptions {
                fun enabled(option: FormattingOption) =
                    prefs.getBoolean(option.key(context), option.default(context))
                return FormattingOptions(
                    spaceAfterSwipe = enabled(FormattingOption.SWIPE_SPACE),
                    spaceAfterPunctuation = enabled(FormattingOption.PUNCTUATION_SPACE),
                    capitalize = enabled(FormattingOption.CAPITALIZATION),
                    correctTypedWords = enabled(FormattingOption.CORRECTION),
                    doubleSpacePeriod = enabled(FormattingOption.DOUBLE_SPACE),
                )
            }
            return TypingPreferences(
                readContext(FormattingContext.NORMAL),
                readContext(FormattingContext.WEB),
                readContext(FormattingContext.EMAIL),
            )
        }
    }
}
