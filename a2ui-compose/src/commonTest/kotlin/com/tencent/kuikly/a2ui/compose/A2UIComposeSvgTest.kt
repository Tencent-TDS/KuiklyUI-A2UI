package com.tencent.kuikly.a2ui.compose

import kotlin.test.*

class A2UIComposeSvgTest {
    @Test fun linesImplicitMovesAndRelativeSubpaths() {
        assertEquals(listOf(SvgCommand.Move(1f, 2f), SvgCommand.Line(3f, 4f), SvgCommand.Line(8f, 4f),
            SvgCommand.Line(8f, 9f), SvgCommand.Close, SvgCommand.Move(3f, 5f), SvgCommand.Line(2f, 3f)),
            A2UIComposeSvg.parse("M1,2 3 4h5v5z m2 3l-1-2"))
    }

    @Test fun cubicAndQuadraticReflectionsAreResetByOtherCommands() {
        val cubic = A2UIComposeSvg.parse("M0 0C1 2 3 4 5 6S8 9 10 11L12 13S14 15 16 17").filterIsInstance<SvgCommand.Cubic>()
        assertEquals(7f, cubic[1].x1); assertEquals(8f, cubic[1].y1)
        assertEquals(12f, cubic[2].x1); assertEquals(13f, cubic[2].y1)
        val quadratic = A2UIComposeSvg.parse("M0 0Q3 6 6 0T12 0").filterIsInstance<SvgCommand.Cubic>()
        assertEquals(2f, quadratic[0].x1); assertEquals(4f, quadratic[0].y1)
        assertEquals(8f, quadratic[1].x1); assertEquals(-4f, quadratic[1].y1)
    }

    @Test fun arcUsesFiniteCubicsWithExactEndpointsAndPackedFlags() {
        for (flags in listOf("0 0", "0 1", "1 0", "1 1", "01")) {
            val curves = A2UIComposeSvg.parse("M2 12A10 10 0 $flags 22 12").filterIsInstance<SvgCommand.Cubic>()
            assertTrue(curves.size in 1..4)
            assertEquals(22f, curves.last().x); assertEquals(12f, curves.last().y)
            assertTrue(curves.all { listOf(it.x1, it.y1, it.x2, it.y2, it.x, it.y).all(Float::isFinite) })
        }
        assertEquals(SvgCommand.Line(8f, 9f), A2UIComposeSvg.parse("M1 2a0 4 0 0 1 7 7").last())
        assertEquals(1, A2UIComposeSvg.parse("M1 2A4 4 0 1 0 1 2").size)
        val tiny = A2UIComposeSvg.parse("M0 0A1e-200 1e-200 0 0 1 24 0").filterIsInstance<SvgCommand.Cubic>()
        assertEquals(24f, tiny.last().x)
        assertTrue(tiny.all { listOf(it.x1, it.y1, it.x2, it.y2).all(Float::isFinite) })
    }

    @Test fun exponentsAndCompactDecimalsRemainValid() {
        assertEquals(listOf(SvgCommand.Move(0.5f, -0.5f), SvgCommand.Line(1f, 2f)), A2UIComposeSvg.parse("M.5-.5L1e0+2E0"))
        assertTrue(A2UIComposeSvg.parse("  ").isEmpty())
    }

    @Test fun malformedPathsAndUnboundedInputsAreRejected() {
        for (raw in listOf("L1 2", "M0", "M0 0L", "M0 0X1 2", "M0 0,", "M0,,0", "M,0 0", "M0 0L,1 1", "M0 0Z1 2", "MNaN 0",
            "M0 0A-1 2 0 0 1 2 3", "M0 0A1 2 0 2 1 2 3", "M0 0L1e999 0", "<svg/>", "M0 0L1000001 0")) {
            assertFailsWith<IllegalArgumentException>(raw) { A2UIComposeSvg.parse(raw) }
        }
        assertFailsWith<IllegalArgumentException> { A2UIComposeSvg.parse("M0 0" + "L1 1".repeat(8192)) }
        assertFailsWith<IllegalArgumentException> { A2UIComposeSvg.parse(" ".repeat(65537)) }
    }
}
