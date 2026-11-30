package com.ratskey.v2.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test

class EditorPolicyTest {
    @Test
    fun allPasswordTypesAreLiteralAndNeverLearn() {
        val types =
            listOf(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            )
        for (type in types) {
            val policy = EditorPolicy.from(type, EditorInfo.IME_ACTION_DONE)
            assertTrue(policy.password)
            assertTrue(policy.literal)
            assertFalse(policy.learning)
        }
    }

    @Test
    fun normalTextCanRecognizeWithoutPersonalLearning() {
        val policy =
            EditorPolicy.from(
                InputType.TYPE_CLASS_TEXT,
                EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,
            )
        assertFalse(policy.password)
        assertFalse(policy.literal)
        assertFalse(policy.learning)
    }

    @Test
    fun uriAndEmailAreLiteralButNotPasswords() {
        for (variation in
            listOf(
                InputType.TYPE_TEXT_VARIATION_URI,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            )) {
            val policy = EditorPolicy.from(InputType.TYPE_CLASS_TEXT or variation, 0)
            assertTrue(policy.literal)
            assertFalse(policy.password)
        }
    }
}
