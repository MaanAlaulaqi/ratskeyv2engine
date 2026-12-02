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
    val raw: Boolean = false,
    val classless: Boolean = false,
    val symbolHistoryAllowed: Boolean = false,
) {
    val editingGestures: Boolean
        get() = !password && !raw

    companion object {
        fun from(info: EditorInfo, rawLiteralMode: Boolean = false): EditorPolicy =
            from(info.inputType, info.imeOptions, rawLiteralMode)

        fun from(inputType: Int, imeOptions: Int, rawLiteralMode: Boolean = false): EditorPolicy {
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
            val numeric = type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_DATETIME
            val phone = type == InputType.TYPE_CLASS_PHONE
            // Classless editors include terminals that support composing and contextual
            // deletion even though they cannot advertise a normal text input class.
            // Keep compatible swiping by default; an explicit preference can instead
            // use immediate literal input for clients that do not support composing.
            val classless = type !in setOf(InputType.TYPE_CLASS_TEXT, InputType.TYPE_CLASS_NUMBER,
                InputType.TYPE_CLASS_DATETIME, InputType.TYPE_CLASS_PHONE)
            val raw = classless && rawLiteralMode
            val literal = password || numeric || phone || raw
            val suggestions =
                !literal && inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0
            val learning =
                suggestions && !address && type == InputType.TYPE_CLASS_TEXT &&
                    imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0
            return EditorPolicy(
                literal,
                password,
                learning,
                numeric,
                phone,
                address,
                suggestions,
                address && variation == InputType.TYPE_TEXT_VARIATION_URI,
                raw,
                classless,
                !password && !classless && imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0,
            )
        }
    }
}
