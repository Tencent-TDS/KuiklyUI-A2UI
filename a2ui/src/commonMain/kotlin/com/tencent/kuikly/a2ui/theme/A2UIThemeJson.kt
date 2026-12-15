package com.tencent.kuikly.a2ui.theme

internal object A2UIThemeJson {
    fun parse(json: String): Map<String, Any?> = Reader(json).readObject()

    private class Reader(private val source: String) {
        private var index = 0
        private val number = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?")

        fun readObject(): Map<String, Any?> {
            val value = readValue(0)
            whitespace()
            require(index == source.length) { "Invalid designTokensJson: trailing content at $index" }
            require(value is Map<*, *>) { "designTokensJson must be a JSON object" }
            @Suppress("UNCHECKED_CAST")
            return value as Map<String, Any?>
        }

        private fun readValue(depth: Int): Any? {
            require(depth <= 64) { "designTokensJson nesting is too deep" }
            whitespace()
            require(index < source.length) { "Unexpected end of designTokensJson" }
            return when (source[index]) {
                '{' -> objectValue(depth + 1)
                '[' -> arrayValue(depth + 1)
                '"' -> stringValue()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> numberValue()
            }
        }

        private fun objectValue(depth: Int): Map<String, Any?> {
            index++
            whitespace()
            val result = linkedMapOf<String, Any?>()
            if (consume('}')) return result
            while (true) {
                whitespace()
                require(index < source.length && source[index] == '"') { "Expected JSON object key at $index" }
                val key = stringValue()
                require(!result.containsKey(key)) { "Duplicate design token key: $key" }
                whitespace()
                require(consume(':')) { "Expected ':' at $index" }
                result[key] = readValue(depth)
                whitespace()
                if (consume('}')) return result
                require(consume(',')) { "Expected ',' or '}' at $index" }
            }
        }

        private fun arrayValue(depth: Int): List<Any?> {
            index++
            whitespace()
            val result = mutableListOf<Any?>()
            if (consume(']')) return result
            while (true) {
                result.add(readValue(depth))
                whitespace()
                if (consume(']')) return result
                require(consume(',')) { "Expected ',' or ']' at $index" }
            }
        }

        private fun stringValue(): String {
            index++
            val result = StringBuilder()
            while (index < source.length) {
                val character = source[index++]
                when {
                    character == '"' -> return result.toString()
                    character == '\\' -> {
                        require(index < source.length) { "Unterminated JSON escape" }
                        when (val escaped = source[index++]) {
                            '"', '\\', '/' -> result.append(escaped)
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> {
                                require(index + 4 <= source.length) { "Incomplete Unicode escape" }
                                val hex = source.substring(index, index + 4)
                                require(hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) { "Invalid Unicode escape at $index" }
                                result.append(hex.toInt(16).toChar())
                                index += 4
                            }
                            else -> throw IllegalArgumentException("Invalid JSON escape: $escaped")
                        }
                    }
                    character < ' ' -> throw IllegalArgumentException("Unescaped JSON control character")
                    else -> result.append(character)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun numberValue(): Number {
            val match = number.find(source, index)
            require(match != null && match.range.first == index) { "Invalid JSON value at $index" }
            index = match.range.last + 1
            val raw = match.value
            return raw.toLongOrNull() ?: raw.toDouble().also {
                require(it.isFinite()) { "Design token numbers must be finite" }
            }
        }

        private fun literal(text: String, value: Any?): Any? {
            require(source.startsWith(text, index)) { "Invalid JSON value at $index" }
            index += text.length
            return value
        }

        private fun consume(character: Char): Boolean {
            if (index >= source.length || source[index] != character) return false
            index++
            return true
        }

        private fun whitespace() {
            while (index < source.length && source[index] in " \t\n\r") index++
        }
    }
}
