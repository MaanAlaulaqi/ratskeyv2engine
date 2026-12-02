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
            assertFalse(policy.editingGestures)
            assertFalse(policy.address)
            assertFalse(policy.suggestions)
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
    fun uriAndEmailRetainSwipeAndGesturesWithoutAddressFormatting() {
        for (variation in
            listOf(
                InputType.TYPE_TEXT_VARIATION_URI,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            )) {
            val policy = EditorPolicy.from(InputType.TYPE_CLASS_TEXT or variation, 0)
            assertFalse(policy.literal)
            assertFalse(policy.password)
            assertTrue(policy.address)
            assertTrue(policy.editingGestures)
            assertEquals(variation == InputType.TYPE_TEXT_VARIATION_URI, policy.webAddress)
            assertTrue(policy.suggestions)
            assertFalse(policy.learning)
        }
    }

    @Test
    fun noSuggestionsFlagDoesNotDisableNormalTypingAndSwipeRecognition() {
        val policy = EditorPolicy.from(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0
        )
        assertFalse(policy.password)
        assertFalse(policy.literal)
        assertFalse(policy.suggestions)
        assertFalse(policy.address)
        assertFalse(policy.learning)
    }

    @Test
    fun ordinaryFieldsAndPostalAddressesAreNotDigitalAddresses() {
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_NORMAL,
            InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT,
            InputType.TYPE_TEXT_VARIATION_FILTER,
            InputType.TYPE_TEXT_VARIATION_PERSON_NAME)) {
            val policy = EditorPolicy.from(InputType.TYPE_CLASS_TEXT or variation, 0)
            assertFalse(policy.literal)
            assertFalse(policy.password)
            assertFalse(policy.address)
            assertTrue(policy.suggestions)
        }
    }
    @Test
    fun rawAndClasslessEditorsNeverComposeOrReadText() {
        for (type in listOf(InputType.TYPE_NULL, 0x0000000f, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)) {
            val policy = EditorPolicy.from(type, 0)
            assertFalse(policy.password)
            assertTrue(policy.raw)
            assertTrue(policy.literal)
            assertFalse(policy.learning)
            assertFalse(policy.suggestions)
            assertFalse(policy.editingGestures)
        }
    }

    @Test
    fun specializedNumericAndPhoneLayoutsRemainNonPassword() {
        for (type in listOf(InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_DATETIME)) {
            val policy = EditorPolicy.from(type, 0)
            assertFalse(policy.password)
            assertTrue(policy.editingGestures)
            assertTrue(policy.literal)
            assertFalse(policy.suggestions)
        }
    }
    @Test
    fun urlWithNoSuggestionsStillSupportsSwipeAndDomainGestures() {
        val policy = EditorPolicy.from(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0
        )
        assertTrue(policy.webAddress)
        assertTrue(policy.editingGestures)
        assertFalse(policy.literal)
        assertFalse(policy.learning)
    }
}
