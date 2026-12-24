@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.tencent.kuikly.a2ui.compose

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.*
import platform.UIKit.UIImage
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Download tasks cancel owned transport; the temporary file is read only within its completion callback. */
fun iosImageSourceLoader(maxBytes: Int = 8 * 1024 * 1024): A2UIComposeImageSourceLoader {
    require(maxBytes in 1..32 * 1024 * 1024)
    return A2UIComposeImageSourceLoader { url -> iosImageSource(url, maxBytes) }
}
private val defaultImageLoader by lazy { iosImageSourceLoader() }
internal actual fun platformImageSourceLoader(): A2UIComposeImageSourceLoader? = defaultImageLoader

private class ImageDownloadPolicy(private val maxBytes: Int) : NSObject(), NSURLSessionDownloadDelegateProtocol {
    override fun URLSession(session: NSURLSession, downloadTask: NSURLSessionDownloadTask,
        didWriteData: Long, totalBytesWritten: Long, totalBytesExpectedToWrite: Long) {
        if (totalBytesWritten > maxBytes || totalBytesExpectedToWrite > maxBytes) downloadTask.cancel()
    }
    override fun URLSession(session: NSURLSession, downloadTask: NSURLSessionDownloadTask, didFinishDownloadingToURL: NSURL) = Unit
    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, willPerformHTTPRedirection: NSHTTPURLResponse,
        newRequest: NSURLRequest, completionHandler: (NSURLRequest?) -> Unit) { completionHandler(null) }
}

private suspend fun iosImageSource(url: String, maxBytes: Int): String = suspendCancellableCoroutine { continuation ->
    require(safeMarkdownLink(url) != null && url.substringBefore(':').lowercase() in setOf("http", "https")) { "iOS images support safe HTTP/HTTPS only" }
    val configuration = NSURLSessionConfiguration.ephemeralSessionConfiguration.apply {
        timeoutIntervalForRequest = 15.0; timeoutIntervalForResource = 30.0
    }
    val session = NSURLSession.sessionWithConfiguration(configuration, ImageDownloadPolicy(maxBytes), null)
    val task = session.downloadTaskWithURL(requireNotNull(NSURL.URLWithString(url))) { location, response, error ->
        try {
            if (!continuation.isActive) return@downloadTaskWithURL
            check(error == null) { error?.localizedDescription ?: "iOS image download failed" }
            val http = response as? NSHTTPURLResponse
            check(http != null && http.statusCode in 200L..299L) { "Image HTTP ${http?.statusCode}" }
            require(http.URL?.absoluteString == url) { "Image redirects require host policy" }
            val file = requireNotNull(location)
            val attributes = NSFileManager.defaultManager.attributesOfItemAtPath(requireNotNull(file.path), null)
            val length = (attributes?.get(NSFileSize) as? NSNumber)?.longLongValue
            require(length != null && length in 1..maxBytes.toLong()) { "Image exceeds byte limit" }
            val data = requireNotNull(NSData.dataWithContentsOfURL(file)) { "Image download has no data" }
            require(data.length > 0u && data.length <= maxBytes.toULong()) { "Image exceeds byte limit" }
            val bytes = ByteArray(data.length.toInt())
            bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
            imageMime(bytes)
            val image = requireNotNull(UIImage.imageWithData(data)) { "Invalid image pixels" }
            val painter = image.size.useContents { encodedImageSource(bytes, (width * image.scale).toInt(), (height * image.scale).toInt()) }
            if (continuation.isActive) continuation.resume(painter)
        } catch (failure: Exception) { if (continuation.isActive) continuation.resumeWithException(failure) }
        finally { session.finishTasksAndInvalidate() }
    }
    continuation.invokeOnCancellation { task.cancel(); session.invalidateAndCancel() }
    if (continuation.isActive) task.resume() else session.invalidateAndCancel()
}
