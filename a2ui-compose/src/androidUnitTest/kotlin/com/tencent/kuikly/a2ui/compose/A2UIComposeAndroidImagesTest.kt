package com.tencent.kuikly.a2ui.compose

import kotlinx.coroutines.*
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.*

class A2UIComposeAndroidImagesTest {
    @Test fun localHttpFetchReturnsBytesAndEnforcesContentLengthLimit() = runBlocking {
        for (limit in listOf(8, 2)) {
            ServerSocket(0).use { server ->
                val thread = Thread {
                    server.accept().use { socket ->
                        socket.soTimeout = 3000
                        val reader = socket.getInputStream().bufferedReader()
                        while (!reader.readLine().isNullOrEmpty()) Unit
                        socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 4\r\nConnection: close\r\n\r\ndata".toByteArray())
                        socket.getOutputStream().flush()
                    }
                }
                thread.start()
                try {
                    if (limit == 8) assertEquals("data", androidImageBytes("http://127.0.0.1:${server.localPort}/image", limit).decodeToString())
                    else assertFailsWith<IllegalArgumentException> { androidImageBytes("http://127.0.0.1:${server.localPort}/image", limit) }
                } finally { thread.join(4000) }
                assertFalse(thread.isAlive)
            }
        }
    }

    @Test fun cancelAbortsAnActualPendingHttpResponseWithoutDeliveringBytes() = runBlocking {
        ServerSocket(0).use { server ->
            val ready = CountDownLatch(1)
            val ended = CountDownLatch(1)
            val error = AtomicReference<Throwable?>()
            val thread = Thread {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout = 5000
                        val reader = socket.getInputStream().bufferedReader()
                        while (!reader.readLine().isNullOrEmpty()) Unit
                        socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n".toByteArray())
                        socket.getOutputStream().flush()
                        ready.countDown()
                        assertEquals(-1, socket.getInputStream().read())
                    }
                } catch (failure: Throwable) { error.set(failure) }
                finally { ended.countDown() }
            }
            thread.start()
            var delivered = false
            val job = launch(Dispatchers.Default) {
                androidImageBytes("http://127.0.0.1:${server.localPort}/pending", 1024)
                delivered = true
            }
            try {
                assertTrue(ready.await(4, TimeUnit.SECONDS))
                job.cancel()
                withTimeout(6000) { job.join() }
                assertTrue(ended.await(6, TimeUnit.SECONDS))
                assertNull(error.get())
                assertFalse(delivered)
            } finally { job.cancel(); thread.join(6000) }
            assertFalse(thread.isAlive)
        }
    }
}
