/*
 * Tencent is pleased to support the open source community by making KuiklyUI-A2UI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.parser

import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class A2UIStreamParserTest {
    private class RecordingListener : A2UIStreamParser.A2UIStreamListener {
        val messages = mutableListOf<A2UIMessage>()
        val errors = mutableListOf<A2UIParseError>()
        var endCount = 0

        override fun onMessageParsed(message: A2UIMessage) { messages += message }
        override fun onError(error: A2UIParseError) { errors += error }
        override fun onStreamEnd() { endCount++ }
    }

    private fun createSurface(catalogId: String = KUIKLY_BASIC_CATALOG_ID) =
        """{"version":"1.0","createSurface":{"surfaceId":"s","catalogId":"$catalogId","dataModel":{"title":"Hello"}}}"""

    private val textUpdate =
        """{"version":"1.0","updateComponents":{"surfaceId":"s","components":[{"id":"root","component":"Text","text":{"@path":"/title"},"styles":{"color":"text_primary"}}]}}"""

    private fun feed(parser: A2UIStreamParser, messages: List<String>, chunkSize: Int) {
        messages.joinToString(prefix = "[", postfix = "]").chunked(chunkSize).forEach(parser::feed)
        parser.finish()
    }

    @Test
    fun rendererInstructionJsonIsRejectedRegardlessOfStrictFlag() {
        val operations = listOf(
            "createSurface", "createComponent", "updateComponent", "removeComponent", "moveComponent",
            "insertChild", "removeChild", "destroySurface", "resizeSurface", "updateData", "batchUpdate",
            "setLayout", "callMethod", "streamBegin", "streamEnd", "action", "event", "unknown",
        )
        for (strict in listOf(false, true)) {
            for (version in listOf("", "\"version\":\"1.0\",")) {
                val parser = A2UIStreamParser()
                parser.protocolAdapter.strictV10 = strict
                val listener = RecordingListener()
                val protocolErrors = mutableListOf<Map<String, Any?>>()
                parser.setListener(listener)
                parser.protocolAdapter.onProtocolError = { protocolErrors += it }
                feed(parser, operations.map { operation ->
                    """{$version"type":"$operation","surfaceId":"s","tag":999,"viewName":"KRView","props":{"backgroundColor":"bg_primary"}}"""
                }, 7)
                assertTrue(listener.messages.isEmpty())
                assertEquals(operations.size, protocolErrors.size)
                assertTrue(protocolErrors.all { it["code"] == "VALIDATION_FAILED" })
                assertEquals("", parser.protocolAdapter.surfaceId)
                assertTrue(listener.errors.isEmpty())
                assertEquals(1, listener.endCount)
            }
        }
    }

    @Test
    fun mixedStreamRejectsInstructionsWithoutChangingA2uiState() {
        for (chunkSize in listOf(1, 7, 10000)) {
            val parser = A2UIStreamParser()
            val listener = RecordingListener()
            val protocolErrors = mutableListOf<Map<String, Any?>>()
            parser.setListener(listener)
            parser.protocolAdapter.onProtocolError = { protocolErrors += it }
            feed(parser, listOf(
                createSurface(),
                """{"type":"createComponent","surfaceId":"s","tag":999,"viewName":"KRView","props":{"text":"injected"}}""",
                """{"type":"updateData","surfaceId":"s","data":{"title":"injected"}}""",
                textUpdate,
            ), chunkSize)
            assertEquals(2, protocolErrors.size)
            assertTrue(listener.messages.none { it.tag == 999 })
            assertTrue(listener.messages.any { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "Hello" })
            assertEquals("s", parser.protocolAdapter.surfaceId)
            assertTrue(listener.errors.isEmpty())
            assertEquals(1, listener.endCount)
        }
    }

    @Test
    fun nativeComponentNamesAreNotA2uiCatalogComponents() {
        for (catalogId in listOf(OFFICIAL_BASIC_CATALOG_ID, KUIKLY_BASIC_CATALOG_ID)) {
            for (component in listOf("KRView", "KRRichTextView", "KRUnknown")) {
                val parser = A2UIStreamParser()
                val listener = RecordingListener()
                val protocolErrors = mutableListOf<Map<String, Any?>>()
                parser.setListener(listener)
                parser.protocolAdapter.onProtocolError = { protocolErrors += it }
                feed(parser, listOf(createSurface(catalogId),
                    """{"version":"1.0","updateComponents":{"surfaceId":"s","components":[{"id":"root","component":"$component","backgroundColor":"bg_primary"}]}}""",
                ), 7)
                assertTrue(listener.messages.none { it.type == A2UIMessageType.CREATE_COMPONENT })
                assertEquals("VALIDATION_FAILED", protocolErrors.single()["code"])
            }
        }
    }

    @Test
    fun exactCustomCatalogRegistrationStillWorksWithoutPrefixMapping() {
        val catalogId = "stream-test-custom"
        val component = "KRCustomCard"
        A2UICustomViewRegistry.registerCatalog(catalogId, component, "StreamTestCardView")
        try {
            val parser = A2UIStreamParser()
            val listener = RecordingListener()
            val protocolErrors = mutableListOf<Map<String, Any?>>()
            parser.setListener(listener)
            parser.protocolAdapter.onProtocolError = { protocolErrors += it }
            feed(parser, listOf(createSurface(),
                """{"version":"1.0","updateComponents":{"surfaceId":"s","components":[{"id":"root","component":"$component","@catalogId":"$catalogId","title":{"@path":"/title"}}]}}""",
                """{"version":"1.0","updateDataModel":{"surfaceId":"s","path":"/title","value":"Updated"}}""",
            ), 1)
            assertTrue(protocolErrors.isEmpty(), protocolErrors.toString())
            assertTrue(listener.errors.isEmpty())
            val created = listener.messages.single { it.type == A2UIMessageType.CREATE_COMPONENT }
            assertEquals("StreamTestCardView", created.viewName)
            assertEquals("Hello", created.props?.get("title"))
            assertTrue(listener.messages.any { it.type == A2UIMessageType.UPDATE_COMPONENT && it.props?.get("title") == "Updated" })
        } finally {
            A2UICustomViewRegistry.unregisterCatalog(catalogId, component)
        }
    }

    @Test
    fun finishKeepsBindingsAndResetClearsSurfaceState() {
        val parser = A2UIStreamParser()
        val listener = RecordingListener()
        parser.setListener(listener)
        feed(parser, listOf(createSurface(), textUpdate), 1)
        feed(parser, listOf(
            """{"version":"1.0","updateDataModel":{"surfaceId":"s","path":"/title","value":"Updated"}}""",
        ), 1)
        assertTrue(listener.messages.any { it.type == A2UIMessageType.UPDATE_COMPONENT && it.props?.get("text") == "Updated" })
        assertEquals(2, listener.endCount)
        parser.reset()
        assertEquals("", parser.protocolAdapter.surfaceId)
        assertEquals("{}", parser.protocolAdapter.getDataModelSnapshot())
    }
}
