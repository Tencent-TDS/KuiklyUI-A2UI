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

import com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter
import com.tencent.kuikly.a2ui.protocol.A2UIMessage

/**
 * Progressive JSON stream parser for A2UI protocol messages.
 * Supports incremental parsing of chunked JSON data arriving over a stream.
 *
 * Accepts A2UI 1.0 wire envelopes:
 * `[{"version":"1.0","createSurface":{...}}, {"version":"1.0","callRendererFunction":{...}}, ...]`
 *
 * Every envelope is converted through [A2UIProtocolAdapter] and must declare
 * `"version":"1.0"`. Internal renderer messages are not accepted as JSON input.
 *
 * Messages are emitted as soon as they are fully parsed, enabling
 * progressive/incremental rendering.
 */
class A2UIStreamParser(
    catalogs: com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry = com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry.bundled(),
) {

    private val buffer = StringBuilder()
    private var listener: A2UIStreamListener? = null
    private var braceDepth = 0
    private var inString = false
    private var escaped = false
    private var messageStartIndex = -1
    private var streamStarted = false

    /** Protocol adapter for A2UI 1.0 wire envelopes. */
    val protocolAdapter = A2UIProtocolAdapter(catalogs)

    /**
     * Set the listener for parsed messages.
     */
    fun setListener(listener: A2UIStreamListener) {
        this.listener = listener
    }

    /**
     * Feed a chunk of data into the parser.
     * Messages will be emitted via the listener as they are fully parsed.
     *
     * @param chunk A partial or complete JSON string chunk
     */
    fun feed(chunk: String) {
        for (char in chunk) {
            buffer.append(char)
            processChar(char)
        }
    }

    /**
     * Mark the stream as finished.
     * Any remaining buffered data will attempt to be parsed.
     */
    fun finish() {
        // Try to parse any remaining content
        if (messageStartIndex >= 0 && braceDepth == 0) {
            tryParseMessage()
        }
        listener?.onStreamEnd()
        // Only reset parser state, NOT the protocol adapter state.
        // The protocol adapter retains tagToAction, idToTag etc. for the lifetime of the surface.
        resetParserState()
    }

    /**
     * Reset only the parser's internal parsing state (buffer, brace tracking, etc.).
     * Does NOT reset the protocol adapter, preserving tagToAction, idToTag, etc.
     */
    private fun resetParserState() {
        buffer.clear()
        braceDepth = 0
        inString = false
        escaped = false
        messageStartIndex = -1
        streamStarted = false
    }

    /**
     * Fully reset the parser state including the protocol adapter.
     * Should only be called on destroy.
     */
    fun reset() {
        resetParserState()
        protocolAdapter.reset()
    }

    private fun processChar(char: Char) {
        if (escaped) {
            escaped = false
            return
        }

        when {
            char == '\\' && inString -> {
                escaped = true
            }
            char == '"' -> {
                inString = !inString
            }
            inString -> {
                // Inside a string, ignore structural characters
            }
            char == '[' && !streamStarted -> {
                streamStarted = true
            }
            char == '{' -> {
                if (braceDepth == 0) {
                    messageStartIndex = buffer.length - 1
                }
                braceDepth++
            }
            char == '}' -> {
                braceDepth--
                if (braceDepth == 0 && messageStartIndex >= 0) {
                    tryParseMessage()
                }
            }
        }
    }

    private fun tryParseMessage() {
        val jsonStr = buffer.substring(messageStartIndex, buffer.length)
        messageStartIndex = -1

        try {
            val map = requireNotNull(SimpleJsonParser.parse(jsonStr)) { "Expected a JSON object" }
            for (message in protocolAdapter.convertMessage(map)) {
                listener?.onMessageParsed(message)
            }
        } catch (e: Exception) {
            listener?.onError(A2UIParseError("Failed to parse message: ${e.message}", jsonStr))
        }

        // Clear processed content from buffer
        buffer.clear()
    }

    /**
     * Listener interface for stream parsing events.
     */
    interface A2UIStreamListener {
        /** Called when a complete message has been parsed */
        fun onMessageParsed(message: A2UIMessage)
        /** Called when a parse error occurs */
        fun onError(error: A2UIParseError)
        /** Called when the stream has ended */
        fun onStreamEnd()
    }
}

/**
 * Parse error information.
 */
data class A2UIParseError(
    val message: String,
    val rawContent: String? = null
)
