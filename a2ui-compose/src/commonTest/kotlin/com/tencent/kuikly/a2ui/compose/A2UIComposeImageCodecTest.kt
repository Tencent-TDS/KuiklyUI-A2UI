package com.tencent.kuikly.a2ui.compose

import kotlin.test.*

class A2UIComposeImageCodecTest {
    @Test fun nativeValidatedSourcesStayLocalAndRetainTheirBytes() {
        val jpeg = byteArrayOf(-1, -40, -1, 0)
        assertEquals("data:image/jpeg;base64,/9j/AA==", encodedImageSource(jpeg, 2, 3))
        assertEquals("image/png", imageMime(byteArrayOf(-119) + "PNG\r\n\u001a\n".encodeToByteArray()))
        assertEquals("image/gif", imageMime("GIF89a".encodeToByteArray()))
        assertEquals("image/webp", imageMime("RIFF0000WEBP".encodeToByteArray()))
        assertFailsWith<IllegalStateException> { imageMime("<html>".encodeToByteArray()) }
        assertFailsWith<IllegalArgumentException> { encodedImageSource(byteArrayOf(), 2, 3) }
    }
    @Test fun pixelBudgetPreventsOversizedDecodeAndOverflow() {
        validateImageDimensions(4096, 4096)
        for ((width, height) in listOf(0 to 1, 1 to -1, 4097 to 4096, Int.MAX_VALUE to Int.MAX_VALUE))
            assertFailsWith<IllegalArgumentException> { validateImageDimensions(width, height) }
    }
}
