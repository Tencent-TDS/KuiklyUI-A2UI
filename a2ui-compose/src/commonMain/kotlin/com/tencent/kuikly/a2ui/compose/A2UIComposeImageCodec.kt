package com.tencent.kuikly.a2ui.compose

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Native codecs validate pixels; Kuikly's documented data:image source consumes local encoded bytes. */
@OptIn(ExperimentalEncodingApi::class)
internal fun encodedImageSource(bytes: ByteArray, width: Int, height: Int): String {
    require(bytes.isNotEmpty() && bytes.size <= 32 * 1024 * 1024) { "Invalid image byte count" }
    validateImageDimensions(width, height)
    val mime = imageMime(bytes)
    return "data:$mime;base64,${Base64.encode(bytes)}"
}
internal fun imageMime(bytes: ByteArray): String {
    fun matches(offset: Int, value: String) = bytes.size >= offset + value.length && value.indices.all { bytes[offset + it].toInt() and 255 == value[it].code }
    return when {
        bytes.size >= 8 && bytes[0].toInt() and 255 == 137 && matches(1, "PNG\r\n\u001a\n") -> "image/png"
        bytes.size >= 3 && bytes[0].toInt() and 255 == 255 && bytes[1].toInt() and 255 == 216 && bytes[2].toInt() and 255 == 255 -> "image/jpeg"
        matches(0, "GIF87a") || matches(0, "GIF89a") -> "image/gif"
        matches(0, "RIFF") && matches(8, "WEBP") -> "image/webp"
        else -> error("Unsupported image format; expected PNG/JPEG/GIF/WebP")
    }
}
internal fun validateImageDimensions(width: Int, height: Int) {
    require(width > 0 && height > 0 && width.toLong() * height <= 16_777_216L) { "Image dimensions exceed pixel limit" }
}

internal expect fun platformImageSourceLoader(): A2UIComposeImageSourceLoader?
