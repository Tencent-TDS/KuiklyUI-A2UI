package com.tencent.kuikly.a2ui.runtime

internal object A2UIDataPointer {
    fun normalize(path: String): String {
        if (path.isEmpty() || path == ".") return "/"
        val segments = path.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return "/"
        return segments.joinToString(separator = "/", prefix = "/") { encodeSegment(decodeSegment(it)) }
    }

    fun resolve(path: String, scopePath: String = ""): String {
        if (path.startsWith('/')) return normalize(path)
        val scope = normalize(scopePath)
        if (path.isEmpty() || path == ".") return scope
        return normalize("${scope.removeSuffix("/")}/$path")
    }

    fun segments(path: String): List<String> {
        val normalized = normalize(path)
        if (normalized == "/") return emptyList()
        return normalized.substring(1).split('/').map(::decodeSegment)
    }

    private fun decodeSegment(segment: String): String {
        val decoded = StringBuilder()
        var index = 0
        while (index < segment.length) {
            val character = segment[index++]
            if (character != '~') {
                decoded.append(character)
                continue
            }
            require(index < segment.length) { "Invalid JSON Pointer escape in '$segment'" }
            decoded.append(when (segment[index++]) {
                '0' -> '~'
                '1' -> '/'
                else -> throw IllegalArgumentException("Invalid JSON Pointer escape in '$segment'")
            })
        }
        return decoded.toString()
    }

    private fun encodeSegment(segment: String): String = segment.replace("~", "~0").replace("/", "~1")
}
