package com.crowleysimon.weather.network

import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TileFetcherTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var fetcher: TileFetcher

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        fetcher = TileFetcher(
            client = HttpDefaults.client(),
            cacheDir = tempFolder.newFolder("tiles"),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun tileUrl(path: String = "/tile.png") = server.url(path).toString()

    /** Rewrites the absolute https URL onto the MockWebServer instance. */
    private fun localUrl(url: String): String {
        val parsed = url.toHttpUrl()
        return parsed.newBuilder()
            .scheme(server.url("/").scheme)
            .host(server.hostName)
            .port(server.port)
            .build()
            .toString()
    }

    @Test
    fun second_fetch_comes_from_the_disk_cache() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("tile-bytes"))
        val url = localUrl(tileUrl())

        val first = fetcher.fetch(url)
        val second = fetcher.fetch(url)

        assertArrayEquals("tile-bytes".toByteArray(), first)
        assertArrayEquals("tile-bytes".toByteArray(), second)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun not_found_returns_null_and_is_not_cached() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(404))
        val url = localUrl(tileUrl())

        assertNull(fetcher.fetch(url))
        assertNull(fetcher.fetch(url))

        assertEquals(2, server.requestCount)
    }

    @Test
    fun io_failure_returns_null() = runTest {
        val url = localUrl(tileUrl())
        server.shutdown()
        assertNull(fetcher.fetch(url))
    }

    @Test
    fun clear_cache_empties_the_directory() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("a"))
        fetcher.fetch(localUrl(tileUrl("/a.png")))
        val dir = tempFolder.root.resolve("tiles")
        assertTrue(dir.listFiles()!!.isNotEmpty())

        fetcher.clearCache()

        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test
    fun requests_carry_the_identifying_user_agent() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("a"))
        fetcher.fetch(localUrl(tileUrl()))
        val userAgent = server.takeRequest().getHeader("User-Agent")
        assertTrue(userAgent!!.contains("crowleysimon"))
        assertTrue(userAgent.contains("Android"))
    }

    @Test
    fun cache_is_trimmed_to_the_size_cap_oldest_first() = runTest {
        val dir = tempFolder.newFolder("small-tiles")
        // Pre-seed the cache with two files of known age (10 bytes each)
        val oldest = dir.resolve("aaa-oldest").apply { writeBytes(ByteArray(10)) }
        oldest.setLastModified(1_000L)
        val newer = dir.resolve("bbb-newer").apply { writeBytes(ByteArray(10)) }
        newer.setLastModified(2_000L)
        val smallFetcher = TileFetcher(client = HttpDefaults.client(), cacheDir = dir, capBytes = 25L)

        server.enqueue(MockResponse().setResponseCode(200).setBody("1234567890"))
        val url = localUrl(tileUrl("/t1.png"))
        smallFetcher.fetch(url)

        // 30 bytes total > 25 cap → oldest (mtime 1000) evicted, newer + fetched remain
        assertFalse(oldest.exists())
        assertTrue(newer.exists())
        assertTrue(dir.resolve(TileFetcher.cacheKey(url)).exists())
    }
}
