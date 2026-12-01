package com.ratskey.v2.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo

data class EditorPolicy(
    val literal: Boolean,
    val password: Boolean,
    val learning: Boolean,
    val numeric: Boolean,
    val phone: Boolean,
    val address: Boolean = false,
    val suggestions: Boolean = !literal,
    val webAddress: Boolean = false,
) {
    companion object {
        fun from(info: EditorInfo): EditorPolicy = from(info.inputType, info.imeOptions)

        fun from(inputType: Int, imeOptions: Int): EditorPolicy {
            val type = inputType and InputType.TYPE_MASK_CLASS
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            val password =
                (type == InputType.TYPE_CLASS_TEXT &&
                    variation in
                        setOf(
                            InputType.TYPE_TEXT_VARIATION_PASSWORD,
                            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                        )) ||
                    (type == InputType.TYPE_CLASS_NUMBER &&
                        variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
            // NO_SUGGESTIONS is an editor preference, not a password or raw input type.
            val address =
                type == InputType.TYPE_CLASS_TEXT &&
                    variation in
                        setOf(
                            InputType.TYPE_TEXT_VARIATION_URI,
                            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
                        )
            val literal = password || address || type != InputType.TYPE_CLASS_TEXT
            val suggestions =
                !literal && inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0
            val learning =
                suggestions && imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0
            return EditorPolicy(
                literal,
                password,
                learning,
                type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_DATETIME,
                type == InputType.TYPE_CLASS_PHONE,
                address,
                suggestions,
                address && variation == InputType.TYPE_TEXT_VARIATION_URI,
            )
        }
    }
}
