package com.crowleysimon.weather.network

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TileResourceBoundsTest {
    private lateinit var server: MockWebServer
    private lateinit var dir: File

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
        dir = kotlin.io.path.createTempDirectory("tile-resource-test").toFile()
    }
    @After fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    @Test fun disk_cache_evicts_least_recently_accessed_not_oldest_created() = runTest {
        var timestamp = 0L
        val target = TileFetcher(OkHttpClient(), dir, capBytes = 24) { timestamp }
        server.enqueue(MockResponse().setChunkedBody("0123456789", 5))
        server.enqueue(MockResponse().setChunkedBody("abcdefghij", 5))
        server.enqueue(MockResponse().setBody("klmno"))
        val old = server.url("/old").toString()
        val next = server.url("/next").toString()
        val last = server.url("/last").toString()
        assertArrayEquals("0123456789".encodeToByteArray(), target.fetch(old))
        File(dir, TileFetcher.cacheKey(old)).setLastModified(0)
        assertArrayEquals("abcdefghij".encodeToByteArray(), target.fetch(next))
        val hitsBefore = server.requestCount
        assertArrayEquals("0123456789".encodeToByteArray(), target.fetch(old))
        assertEquals(hitsBefore, server.requestCount)
        assertTrue("a hit records access recency", File(dir, "${TileFetcher.cacheKey(old)}.access").isFile)
        assertArrayEquals("klmno".encodeToByteArray(), target.fetch(last))
        val filesBeforeHit = dir.listFiles()!!.joinToString {
            "${it.name}:${if (it.name.endsWith(".access")) it.readText() else it.length()}"
        }
        assertTrue("accessed tile must survive insertion; $filesBeforeHit",
            File(dir, TileFetcher.cacheKey(old)).isFile)
        assertTrue("unaccessed newer tile must be evicted; $filesBeforeHit",
            !File(dir, TileFetcher.cacheKey(next)).isFile)
        // Prove a used-but-evicted tile does not leave recency metadata behind.
        // Once it is gone, the newly fetched frame is the oldest retained access.
        assertTrue("an evicted tile must discard its access marker",
            !File(dir, "${TileFetcher.cacheKey(next)}.access").exists())
        server.enqueue(MockResponse().setBody("vwxyz0123456789"))
        assertArrayEquals("vwxyz0123456789".encodeToByteArray(), target.fetch(server.url("/extra").toString()))
        val requestsAfterExtra = server.requestCount
        assertEquals("each additional cache miss is one request", hitsBefore + 2, requestsAfterExtra)
        assertTrue("a real LRU evicts the oldest retained access",
            !File(dir, TileFetcher.cacheKey(old)).isFile)
        assertTrue("the most recent retained access survives",
            File(dir, TileFetcher.cacheKey(last)).isFile)
        server.enqueue(MockResponse().setBody("0123456789"))
        assertArrayEquals("0123456789".encodeToByteArray(), target.fetch(old))
        val files = dir.listFiles()!!.joinToString { "${it.name}:${it.length()}" }
        assertEquals("the evicted tile is refetched; $files", requestsAfterExtra + 1, server.requestCount)
        assertTrue("tile bytes are bounded, sidecars excluded; $files",
            dir.listFiles()!!.filter { !it.name.endsWith(".access") }.sumOf(File::length) <= 24)
    }

    @Test fun access_order_survives_recreation_and_a_reversed_clock() = runTest {
        var timestamp = 1_000L
        val first = TileFetcher(OkHttpClient(), dir, capBytes = 24) { timestamp }
        val old = server.url("/old").toString()
        val newer = server.url("/next").toString()
        server.enqueue(MockResponse().setBody("0123456789"))
        server.enqueue(MockResponse().setBody("abcdefghij"))
        server.enqueue(MockResponse().setBody("klmno"))
        first.fetch(old)
        first.fetch(newer)

        timestamp = -10_000L
        val restarted = TileFetcher(OkHttpClient(), dir, capBytes = 24) { timestamp }
        assertArrayEquals("0123456789".encodeToByteArray(), restarted.fetch(old))
        assertArrayEquals("klmno".encodeToByteArray(), restarted.fetch(server.url("/last").toString()))
        assertTrue("newer, unaccessed entry must still be evicted",
            !File(dir, TileFetcher.cacheKey(newer)).isFile)
        assertTrue("the cache must resume after its persisted access counter",
            File(dir, "${TileFetcher.cacheKey(old)}.access").readText().toLong() > 1_000L)
    }

    @Test fun oversized_chunked_tile_is_rejected_without_cache_artifacts() = runTest {
        val body = ByteArray(TileFetcher.MAX_TILE_BYTES.toInt() + 1) { 'x'.code.toByte() }
        server.enqueue(MockResponse().setChunkedBody(okio.Buffer().write(body), 8192))
        assertNull(TileFetcher(OkHttpClient(), dir).fetch(server.url("/tile").toString()))
        assertTrue(dir.listFiles()?.isEmpty() ?: true)
    }

    @Test fun oversized_existing_cache_entry_is_not_read_into_memory() = runTest {
        val url = server.url("/old").toString()
        val file = File(dir, TileFetcher.cacheKey(url))
        file.parentFile!!.mkdirs()
        file.writeBytes(ByteArray(TileFetcher.MAX_TILE_BYTES.toInt() + 1))
        server.enqueue(MockResponse().setBody("fresh"))

        assertArrayEquals("fresh".encodeToByteArray(), TileFetcher(OkHttpClient(), dir).fetch(url))
        assertEquals(1, server.requestCount)
        assertEquals(5, File(dir, TileFetcher.cacheKey(url)).length())
    }

    @Test fun oversized_bitmap_dimensions_fail_safely_before_allocation() {
        assertEquals(0, TileBitmapDecoder.sampleSize(2_139_062_143, 4, 512))
        assertEquals(0, TileBitmapDecoder.sampleSize(0, 512, 512))
        assertEquals(32, TileBitmapDecoder.sampleSize(4096, 4096, 128))
        assertEquals(4, TileBitmapDecoder.sampleSize(1536, 1536, 512))
        val source = ByteArrayOutputStream().also {
            Bitmap.createBitmap(1536, 1536, Bitmap.Config.ARGB_8888)
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val decoded = TileBitmapDecoder.decode(source, 512)!!
        assertTrue("Android power-of-two sampling must actually cap allocation: " +
            "${decoded.width}x${decoded.height}", decoded.width <= 512 && decoded.height <= 512)
        // A tiny valid PNG declares an enormous source edge. The JVM shadow would
        // allocate it if bounds-only decoding were bypassed; it must never do so.
        val image = ByteArrayOutputStream()
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
            .compress(Bitmap.CompressFormat.PNG, 100, image)
        val bytes = image.toByteArray()
        bytes[16] = 0; bytes[17] = 127; bytes[18] = 255.toByte(); bytes[19] = 255.toByte()
        assertNull(TileBitmapDecoder.decode(bytes, 512))
        assertEquals(1, TileBitmapDecoder.sampleSize(256, 512, 512))
    }
}
