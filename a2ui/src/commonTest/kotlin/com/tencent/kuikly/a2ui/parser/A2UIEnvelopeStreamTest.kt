package com.tencent.kuikly.a2ui.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class A2UIEnvelopeStreamTest {
    @Test fun handlesEscapedStringsAndEveryChunkBoundary() {
        val input = "{\"text\":\"a}\\\"{b\",\"nested\":{\"value\":1}}\n{\"second\":true}"
        for (boundary in 0..input.length) {
            val messages = mutableListOf<Map<String, Any?>>()
            val errors = mutableListOf<A2UIParseError>()
            val parser = A2UIEnvelopeStream(messages::add, errors::add)
            parser.feed(input.take(boundary)); parser.feed(input.drop(boundary)); parser.finish()
            assertEquals(2, messages.size, "boundary=$boundary")
            assertEquals("a}\"{b", messages.first()["text"])
            assertTrue(errors.isEmpty(), errors.toString())
        }
    }

    @Test fun finishReportsTruncatedEnvelopeAndAllowsNextSegment() {
        val messages = mutableListOf<Map<String, Any?>>()
        val errors = mutableListOf<A2UIParseError>()
        val parser = A2UIEnvelopeStream(messages::add, errors::add)
        parser.feed("{\"pending\":"); parser.finish()
        assertEquals(1, errors.size)
        parser.feed("{\"valid\":true}"); parser.finish()
        assertEquals(true, messages.single()["valid"])
    }

    @Test fun throwingFinishCallbackDoesNotRetainTruncatedEnvelope() {
        val messages = mutableListOf<Map<String, Any?>>()
        val parser = A2UIEnvelopeStream(messages::add, { throw IllegalStateException(it.message) })
        parser.feed("{\"pending\":")
        assertFailsWith<IllegalStateException> { parser.finish() }
        parser.feed("{\"valid\":true}")
        parser.finish()
        assertEquals(true, messages.single()["valid"])
    }

    @Test fun finishCallbackCanStartTheNextSegment() {
        val messages = mutableListOf<Map<String, Any?>>()
        lateinit var parser: A2UIEnvelopeStream
        parser = A2UIEnvelopeStream(messages::add, { parser.feed("{\"valid\":") })
        parser.feed("{")
        parser.finish()
        parser.feed("true}")
        parser.finish()
        assertEquals(true, messages.single()["valid"])
    }

    @Test fun rejectsArraysAndBoundsMemoryThenResumesAtNextEnvelope() {
        val messages = mutableListOf<Map<String, Any?>>()
        val errors = mutableListOf<A2UIParseError>()
        val parser = A2UIEnvelopeStream(messages::add, errors::add, 24)
        parser.feed("{\"text\":\"${"a".repeat(1000)}\"}{\"ok\":1}")
        assertEquals(1, errors.size)
        assertEquals(1, messages.size)
        parser.feed("[]")
        assertEquals(3, errors.size)
        parser.close()
        assertFailsWith<IllegalStateException> { parser.feed("{}") }
    }
}
