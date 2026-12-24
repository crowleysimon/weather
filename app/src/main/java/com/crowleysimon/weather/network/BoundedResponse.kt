package com.crowleysimon.weather.network

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import okhttp3.ResponseBody

/** An oversized or prematurely bounded payload cannot be healed by a retry. */
class PayloadTooLargeException(message: String) : IOException(message)

/** Provider response classification, shared with the background-refresh policy. */
class NetworkRequestException(
    message: String,
    val retryable: Boolean,
    cause: Throwable? = null,
) : IOException(message, cause)

internal fun isRetryableHttp(code: Int): Boolean = code == 408 || code == 429 || code >= 500

/** Reject false Content-Length claims too; the stream's own read count is authoritative. */
internal fun ResponseBody.limitedStream(maxBytes: Long): InputStream {
    if (contentLength() > maxBytes) throw PayloadTooLargeException("Response body exceeds $maxBytes bytes")
    val delegate = byteStream()
    return object : FilterInputStream(delegate) {
        private var count = 0L

        override fun read(): Int {
            if (count >= maxBytes) {
                val overflow = delegate.read()
                if (overflow != -1) throw PayloadTooLargeException("Response body exceeds $maxBytes bytes")
                return -1
            }
            val value = delegate.read()
            if (value != -1) count++
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (count >= maxBytes) {
                val overflow = delegate.read()
                if (overflow != -1) throw PayloadTooLargeException("Response body exceeds $maxBytes bytes")
                return -1
            }
            val allowed = minOf(length.toLong(), maxBytes - count).toInt()
            val read = delegate.read(buffer, offset, allowed)
            if (read > 0) count += read
            return read
        }
    }
}

internal fun ResponseBody.readLimitedBytes(maxBytes: Long): ByteArray =
    limitedStream(maxBytes).use { it.readBytes() }

internal fun Throwable.hasPayloadTooLargeCause(): Boolean =
    generateSequence(this) { it.cause }.any { it is PayloadTooLargeException }

@OptIn(ExperimentalSerializationApi::class)
internal fun <T> Json.decodeLimitedResponse(
    serializer: KSerializer<T>,
    body: ResponseBody,
    maxBytes: Long,
): T = limitedJsonInput(body, maxBytes).use { input ->
    decodeFromStream(serializer, input).also {
        // Decoders may finish at the root object's closing brace. Drain the
        // counted stream too, so a malicious unbounded suffix cannot bypass
        // the response cap merely because parsing its prefix succeeded. This
        // buffer is bounded by the stream, not by a claimed Content-Length.
        input.readBytes()
    }
}

private fun limitedJsonInput(body: ResponseBody, maxBytes: Long): InputStream = body.limitedStream(maxBytes)
