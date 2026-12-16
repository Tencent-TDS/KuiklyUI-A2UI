package com.tencent.kuikly.a2ui.adapter

internal object A2UIPropertyJson {
    fun stringify(value: Any?): String {
        require(A2UICustomPropertyBindings.accepts("json", value)) { "Property value must be JSON" }
        return A2UIJsonValue.buildJsonString(value)
    }

    fun parse(json: String): Any? = Reader(json).parse()

    private class Reader(private val text: String) {
        private var position = 0
        private var depth = 0

        fun parse(): Any? {
            val value = value()
            whitespace()
            require(position == text.length) { "Unexpected JSON suffix" }
            return value
        }

        private fun whitespace() {
            while (position < text.length && text[position] in " \t\r\n") position++
        }

        private fun take(character: Char): Boolean {
            whitespace()
            if (position >= text.length || text[position] != character) return false
            position++
            return true
        }

        private fun value(): Any? {
            whitespace()
            require(position < text.length && depth < 128) { "Invalid JSON value" }
            return when (text[position]) {
                '"' -> string()
                '{' -> {
                    depth++
                    position++
                    val result = linkedMapOf<String, Any?>()
                    if (!take('}')) {
                        do {
                            whitespace()
                            require(position < text.length && text[position] == '"') { "JSON key must be a string" }
                            val key = string()
                            require(take(':') && !result.containsKey(key)) { "Invalid JSON object" }
                            result[key] = value()
                        } while (take(','))
                        require(take('}')) { "Unterminated JSON object" }
                    }
                    depth--
                    result
                }
                '[' -> {
                    depth++
                    position++
                    val result = mutableListOf<Any?>()
                    if (!take(']')) {
                        do { result.add(value()) } while (take(','))
                        require(take(']')) { "Unterminated JSON array" }
                    }
                    depth--
                    result
                }
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> number()
            }
        }

        private fun literal(expected: String, value: Any?): Any? {
            require(text.startsWith(expected, position)) { "Invalid JSON literal" }
            position += expected.length
            return value
        }

        private fun string(): String {
            require(text[position++] == '"')
            val result = StringBuilder()
            while (position < text.length) {
                val character = text[position++]
                if (character == '"') return result.toString()
                require(character >= ' ') { "Unescaped JSON control character" }
                if (character != '\\') {
                    result.append(character)
                    continue
                }
                require(position < text.length) { "Unterminated JSON escape" }
                when (val escaped = text[position++]) {
                    '"', '\\', '/' -> result.append(escaped)
                    'b' -> result.append('\b')
                    'f' -> result.append('\u000c')
                    'n' -> result.append('\n')
                    'r' -> result.append('\r')
                    't' -> result.append('\t')
                    'u' -> {
                        require(position + 4 <= text.length) { "Invalid Unicode escape" }
                        val code = text.substring(position, position + 4)
                        require(code.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) { "Invalid Unicode escape" }
                        result.append(code.toInt(16).toChar())
                        position += 4
                    }
                    else -> throw IllegalArgumentException("Invalid JSON escape")
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun number(): Number {
            val start = position
            if (position < text.length && text[position] == '-') position++
            require(position < text.length && text[position] in '0'..'9') { "Invalid JSON number" }
            if (text[position] == '0') position++ else while (position < text.length && text[position] in '0'..'9') position++
            if (position < text.length && text[position] == '.') {
                position++
                val fraction = position
                while (position < text.length && text[position] in '0'..'9') position++
                require(position > fraction) { "Invalid JSON fraction" }
            }
            if (position < text.length && text[position] in "eE") {
                position++
                if (position < text.length && text[position] in "+-") position++
                val exponent = position
                while (position < text.length && text[position] in '0'..'9') position++
                require(position > exponent) { "Invalid JSON exponent" }
            }
            val number = text.substring(start, position)
            return number.toLongOrNull() ?: number.toDouble().also { require(it.isFinite()) { "Non-finite JSON number" } }
        }
    }
}
