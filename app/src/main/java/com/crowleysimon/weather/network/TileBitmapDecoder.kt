package com.crowleysimon.weather.network

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlin.math.max

/** Reject hostile dimensions and cap decoded pixels before the allocating decode. */
internal object TileBitmapDecoder {
    const val MAX_DECODED_PIXELS = 512L * 512L
    private const val MAX_SOURCE_DIMENSION = 4096

    /** Zero means invalid/hostile bounds; otherwise the bounded allocating decode's sample. */
    fun sampleSize(width: Int, height: Int, targetEdgePx: Int): Int {
        if (targetEdgePx <= 0 || width <= 0 || height <= 0) return 0
        if (width > MAX_SOURCE_DIMENSION || height > MAX_SOURCE_DIMENSION) return 0
        // Android reduces non-power-of-two factors, so round the ratio *up* to
        // a power of two here instead of allowing an over-budget allocating decode.
        var samples = 1
        val largestEdge = max(width, height).toLong()
        val target = targetEdgePx.toLong()
        while ((largestEdge + samples - 1) / samples > target) samples *= 2
        while (width.toLong() * height / samples / samples > MAX_DECODED_PIXELS) samples *= 2
        return samples
    }

    fun decode(bytes: ByteArray, targetEdgePx: Int = 512): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sample = sampleSize(bounds.outWidth, bounds.outHeight, targetEdgePx)
        if (sample <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }.getOrNull()
}
