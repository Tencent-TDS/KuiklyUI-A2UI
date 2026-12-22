package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.a2ui.adapter.A2UIPropertyJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UIControlValuesTest {
    @Test
    fun pickerConfigSafelySerializesEveryStringField() {
        val text = "quoted \"value\"\\path\n\t\r\u0000中文"
        val payload = A2UIPropertyJson.parse(dateTimePickerConfig(7, true, true, text, text, text, text, text, text)) as Map<*, *>
        for (key in listOf("value", "label", "dslInstanceId", "colorMode", "min", "max")) {
            assertEquals(text, payload[key], key)
        }
        assertEquals(7L, payload["tag"])
        assertEquals(true, payload["enableDate"])
        assertEquals(true, payload["enableTime"])
    }

    @Test
    fun emptyPickerBoundsArePreserved() {
        val payload = A2UIPropertyJson.parse(dateTimePickerConfig(1, true, false, "", "", "s", "light", "", "")) as Map<*, *>
        assertEquals("", payload["min"])
        assertEquals("", payload["max"])
        assertEquals("", payload["value"])
        assertEquals(false, payload["enableTime"])
    }

    @Test
    fun stepsAreIntervalsRatherThanStepSize() {
        assertEquals(15f, A2UIRenderValues.snapSliderValue(16f, 10f, 30f, 4))
        assertEquals(0.25f, A2UIRenderValues.sliderProgress(16f, 10f, 30f, 4))
        assertEquals(30f, A2UIRenderValues.snapSliderValue(29f, 10f, 30f, 4))
    }

    @Test
    fun continuousSliderValuesAreClampedToo() {
        assertEquals(10f, A2UIRenderValues.snapSliderValue(-1f, 10f, 30f, null))
        assertEquals(30f, A2UIRenderValues.snapSliderValue(99f, 10f, 30f, null))
        assertEquals(16f, A2UIRenderValues.snapSliderValue(16f, 10f, 30f, null))
        assertEquals(0.3f, A2UIRenderValues.sliderProgress(16f, 10f, 30f, 0))
    }

    @Test
    fun invalidRangeOrValueHasFiniteDeterministicProgress() {
        assertEquals(0f, A2UIRenderValues.sliderProgress(5f, 10f, 10f, 4))
        assertEquals(0f, A2UIRenderValues.sliderProgress(5f, 10f, 0f, null))
        assertEquals(0f, A2UIRenderValues.sliderProgress(Float.NaN, 0f, 10f, 4))
        assertEquals(0f, A2UIRenderValues.sliderProgress(5f, Float.NaN, 10f, null))
        assertEquals(0f, A2UIRenderValues.sliderProgress(5f, 0f, Float.POSITIVE_INFINITY, null))
        assertEquals(10f, A2UIRenderValues.snapSliderValue(5f, 10f, 0f, null))
    }

    @Test
    fun changingRangeOrStepsRecomputesProgressForExistingValue() {
        val value = 16f
        assertEquals(0.6f, A2UIRenderValues.sliderProgress(value, 10f, 20f, null))
        assertEquals(0.3f, A2UIRenderValues.sliderProgress(value, 10f, 30f, null))
        assertEquals(0.25f, A2UIRenderValues.sliderProgress(value, 10f, 30f, 4))
        assertEquals(0f, A2UIRenderValues.sliderProgress(value, 20f, 30f, 4))
    }

    @Test
    fun largeFiniteSliderRangeDoesNotOverflowNormalization() {
        assertEquals(0.5f, A2UIRenderValues.sliderProgress(0f, -Float.MAX_VALUE, Float.MAX_VALUE, 4))
        assertEquals(0f, A2UIRenderValues.snapSliderValue(0f, -Float.MAX_VALUE, Float.MAX_VALUE, 4))
    }

    @Test
    fun literalUpdatesExplicitlyClearPreviouslyBoundControlPaths() {
        for ((binding, value) in mapOf("__textFieldBindingPath" to "text", "__checkBoxBindingPath" to "checked",
            "__sliderBindingPath" to "value", "__dateTimeBindingPath" to "value")) {
            val merged = mergeComponentProps(mapOf(binding to "old", value to "old value", "label" to "keep"),
                mapOf(value to "literal", binding to null))
            assertTrue(binding in merged, binding)
            assertNull(merged[binding], binding)
            assertEquals("literal", merged[value])
            assertEquals("keep", merged["label"])
        }
    }

    @Test
    fun valueOnlyModelUpdatesPreserveAllControlBindings() {
        for ((binding, value) in mapOf("__textFieldBindingPath" to "text", "__checkBoxBindingPath" to "checked",
            "__sliderBindingPath" to "value", "__dateTimeBindingPath" to "value")) {
            val merged = mergeComponentProps(mapOf(binding to "path", value to "previous"), mapOf(value to "next"))
            assertEquals("path", merged[binding], binding)
            assertEquals("next", merged[value])
        }
    }

    @Test
    fun partialRangeOrVisualUpdatesKeepCurrentBinding() {
        val previous = mapOf<String, Any?>("__sliderBindingPath" to "value", "value" to 16f, "min" to 10f)
        val merged = mergeComponentProps(previous, mapOf("max" to 30f, "steps" to 4))
        assertEquals("value", merged["__sliderBindingPath"])
        assertEquals(16f, merged["value"])
        assertEquals(10f, merged["min"])
        assertEquals(30f, merged["max"])
    }

    @Test
    fun rebindingOrDataReevaluationRetainsExplicitNewPath() {
        val merged = mergeComponentProps(mapOf("__dateTimeBindingPath" to "old"),
            mapOf("value" to "2026-12-21", "__dateTimeBindingPath" to "new"))
        assertEquals("new", merged["__dateTimeBindingPath"])
        assertEquals("2026-12-21", merged["value"])
    }

    @Test
    fun nullValuesAndBoundsRemainExplicitClearingUpdates() {
        val merged = mergeComponentProps(mapOf("value" to "2026-12-21", "min" to "2026-01-01", "__dateTimeBindingPath" to "old"),
            mapOf("value" to null, "min" to null, "__dateTimeBindingPath" to null))
        assertTrue("value" in merged)
        assertTrue("min" in merged)
        assertNull(merged["value"])
        assertNull(merged["min"])
        assertNull(merged["__dateTimeBindingPath"])
    }
}
