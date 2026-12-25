package com.tencent.kuikly.a2ui.parser

/** Frames a stream of JSON objects without creating a renderer or owning surface state. */
class A2UIEnvelopeStream(
    private val onEnvelope: (Map<String, Any?>) -> Unit,
    private val onError: (A2UIParseError) -> Unit,
    private val maxEnvelopeChars: Int = 1_048_576,
) {
    private val buffer = StringBuilder()
    private var depth = 0
    private var inString = false
    private var escaped = false
    private var discarding = false
    private var closed = false

    init { require(maxEnvelopeChars > 0) }

    fun feed(chunk: String) {
        check(!closed) { "Envelope stream is closed" }
        for (character in chunk) {
            if (depth == 0) {
                if (character.isWhitespace()) continue
                if (character != '{') {
                    onError(A2UIParseError("A2UI stream requires JSON object envelopes", character.toString()))
                    continue
                }
                depth = 1
                buffer.append(character)
                continue
            }
            if (!discarding) buffer.append(character)
            if (escaped) escaped = false
            else if (inString && character == '\\') escaped = true
            else if (character == '"') inString = !inString
            else if (!inString) {
                if (character == '{') depth++
                if (character == '}') depth--
            }
            if (!discarding && buffer.length > maxEnvelopeChars) {
                discarding = true
                onError(A2UIParseError("A2UI envelope exceeds $maxEnvelopeChars characters"))
                buffer.clear()
            }
            if (depth == 0) {
                val json = buffer.toString()
                val shouldParse = !discarding
                reset()
                if (shouldParse) {
                    val envelope = try { SimpleJsonParser.parse(json) } catch (_: IllegalArgumentException) { null }
                    if (envelope == null) onError(A2UIParseError("Invalid A2UI JSON envelope", json))
                    else onEnvelope(envelope)
                }
            }
        }
    }

    /** Ends this input segment; it does not reset the caller's runtime or prevent a later segment. */
    fun finish() {
        check(!closed) { "Envelope stream is closed" }
        val error = if (depth > 0 && !discarding) A2UIParseError("Incomplete A2UI envelope at stream end", buffer.toString()) else null
        reset()
        error?.let(onError)
    }

    fun reset() {
        buffer.clear()
        depth = 0
        inString = false
        escaped = false
        discarding = false
    }

    fun close() { reset(); closed = true }
}
