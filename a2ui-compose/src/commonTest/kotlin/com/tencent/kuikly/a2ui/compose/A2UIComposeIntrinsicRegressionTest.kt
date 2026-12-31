package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.compose.ui.layout.IntrinsicMeasurable
import com.tencent.kuikly.compose.ui.layout.IntrinsicMeasureScope
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class A2UIComposeIntrinsicRegressionTest {
    private val scope = object : IntrinsicMeasureScope {
        override val density = 1f
        override val fontScale = 1f
        override val layoutDirection = LayoutDirection.Ltr
    }

    private class Leaf : IntrinsicMeasurable {
        override val parentData: Any? = null
        var queries = 0
        override fun minIntrinsicWidth(height: Int): Int { queries++; return 20 }
        override fun maxIntrinsicWidth(height: Int): Int { queries++; return 60 }
        override fun minIntrinsicHeight(width: Int): Int { queries++; return 12 }
        override fun maxIntrinsicHeight(width: Int): Int { queries++; return 12 }
    }

    private fun column(child: IntrinsicMeasurable): IntrinsicMeasurable {
        val policy = linearMeasurePolicy(emptyMap(), listOf(emptyMap()), horizontal = false)
        return object : IntrinsicMeasurable {
            override val parentData: Any? = null
            override fun minIntrinsicWidth(height: Int) = with(policy) { scope.minIntrinsicWidth(listOf(child), height) }
            override fun maxIntrinsicWidth(height: Int) = with(policy) { scope.maxIntrinsicWidth(listOf(child), height) }
            override fun minIntrinsicHeight(width: Int) = with(policy) { scope.minIntrinsicHeight(listOf(child), width) }
            override fun maxIntrinsicHeight(width: Int) = with(policy) { scope.maxIntrinsicHeight(listOf(child), width) }
        }
    }

    @Test fun nestedNaturalColumnsQueryEachLeafOnceRatherThanRunFullMeasurePolicies() {
        val leaf = Leaf()
        var nested: IntrinsicMeasurable = leaf
        repeat(24) { nested = column(nested) }
        assertEquals(60, nested.maxIntrinsicWidth(Constraints.Infinity))
        assertEquals(20, nested.minIntrinsicWidth(Constraints.Infinity))
        assertEquals(12, nested.maxIntrinsicHeight(80))
        assertEquals(12, nested.minIntrinsicHeight(80))
        assertEquals(4, leaf.queries)
    }

    @Test fun intrinsicMainSizeIncludesGapAndMarginsButExcludesAbsoluteChildren() {
        val children = listOf(Leaf(), Leaf(), Leaf())
        val props = listOf(
            mapOf("styles" to mapOf("marginLeft" to 4, "marginRight" to 6)),
            mapOf("styles" to mapOf("width" to 40)),
            mapOf("styles" to mapOf("positionType" to "absolute", "width" to 500)),
        )
        val row = linearMeasurePolicy(emptyMap(), props, true, gapValue = 8f)
        assertEquals(118, with(row) { scope.maxIntrinsicWidth(children, Constraints.Infinity) })
        assertEquals(78, with(row) { scope.minIntrinsicWidth(children, Constraints.Infinity) })
        assertEquals(0, children[2].queries)
    }

    @Test fun intrinsicCrossHeightUsesDefiniteWeightsWithoutMeasuringAChild() {
        val children = listOf(Leaf(), Leaf())
        val props = listOf(mapOf("weight" to 1, "styles" to mapOf("minWidth" to 0)),
            mapOf("weight" to 2, "styles" to mapOf("minWidth" to 0)))
        val row = linearMeasurePolicy(emptyMap(), props, true, gapValue = 8f)
        assertEquals(12, with(row) { scope.maxIntrinsicHeight(children, 308) })
        assertEquals(2, children.sumOf { it.queries })
    }

    @Test fun controlSizeBoundsDoNotConstrainTheWholeFieldInAParentColumn() {
        val styles = mapOf("width" to 140, "height" to 44, "minWidth" to 80, "maxWidth" to 160,
            "minHeight" to 40, "maxHeight" to 50, "marginBottom" to 6, "left" to 2)
        val outer = withoutControlSize(styles)
        assertEquals(mapOf("marginBottom" to 6, "left" to 2), outer)
        for (type in listOf("TextField", "DateTimeInput", "Slider", "AudioPlayer", "ChoicePicker", "Modal")) {
            assertTrue(hasSeparateControlSize(type))
            val modifier = controlSizeModifier(type, mapOf("styles" to styles))
            assertEquals(listOf(A2UIComposePreferredSize(140f, 44f)), modifier.foldIn(emptyList()) { sizes, element ->
                if (element is A2UIComposePreferredSize) sizes + element else sizes
            }, type)
        }

        // The parent receives the natural height of the entire component, not just its control.
        val field = object : IntrinsicMeasurable by Leaf() {
            override fun maxIntrinsicHeight(width: Int): Int = 76
        }
        val parent = linearMeasurePolicy(emptyMap(), listOf(mapOf("styles" to outer)), horizontal = false)
        assertEquals(82, with(parent) { scope.maxIntrinsicHeight(listOf(field), 300) })
    }
}
