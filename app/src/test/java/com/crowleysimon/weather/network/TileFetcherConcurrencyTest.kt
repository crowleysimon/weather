package com.crowleysimon.weather.network

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Actual IO requests—not the former sequential-ready path—exercise atomic cache ownership. */
class TileFetcherConcurrencyTest {
    private lateinit var server: MockWebServer
    private lateinit var dir: File

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
        dir = kotlin.io.path.createTempDirectory("tile-concurrency-test").toFile()
    }

    @After fun tearDown() {
        TileCacheFilePublisher.forceRenameFallback = false
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun blockingClient(started: CountDownLatch, release: CountDownLatch): OkHttpClient =
        OkHttpClient.Builder().addInterceptor(object : Interceptor {
            override fun intercept(chain: Interceptor.Chain): Response {
                started.countDown()
                check(release.await(10, TimeUnit.SECONDS)) { "Timed out waiting for test response" }
                return chain.proceed(chain.request())
            }
        }).build()

    @Test fun concurrent_same_url_fetches_once_and_publishes_one_populated_entry() = runTest {
        val firstHttp = CountDownLatch(1)
        val releaseHttp = CountDownLatch(1)
        val callersJoined = CountDownLatch(2)
        val finishJoining = CompletableDeferred<Unit>()
        val target = TileFetcher(
            client = blockingClient(firstHttp, releaseHttp),
            cacheDir = dir,
            afterAdmission = { callersJoined.countDown(); finishJoining.await() },
        )
        val url = server.url("/tile").toString()
        server.enqueue(MockResponse().setBody("tile-payload"))
        server.enqueue(MockResponse().setBody("served-out-of-order"))

        val first = async(Dispatchers.IO) { target.fetch(url) }
        val second = async(Dispatchers.IO) { target.fetch(url) }
        assertTrue("both calls must join before either downloads", callersJoined.await(10, TimeUnit.SECONDS))
        finishJoining.complete(Unit)
        assertTrue(firstHttp.await(10, TimeUnit.SECONDS))
        releaseHttp.countDown()

        val bytes = "tile-payload".encodeToByteArray()
        assertArrayEquals(bytes, first.await())
        assertArrayEquals(bytes, second.await())
        assertEquals("same-key waiters share one underlying URL fetch", 1, server.requestCount)
        assertArrayEquals(bytes, File(dir, TileFetcher.cacheKey(url)).readBytes())
        assertEquals(listOf(TileFetcher.cacheKey(url), "${TileFetcher.cacheKey(url)}.access"),
            dir.listFiles()!!.map(File::getName).sorted())
    }

    @Test fun cancelled_joiners_retire_key_ownership_and_permit_retry() = runTest {
        // A physical deadline complements runTest: these jobs participate on real IO threads.
        withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(20_000) {
            val joined = CountDownLatch(2)
            val releaseJoiners = CompletableDeferred<Unit>()
            val target = TileFetcher(
                client = OkHttpClient(),
                cacheDir = dir,
                afterAdmission = { joined.countDown(); releaseJoiners.await() },
            )
            val url = server.url("/after-cancel").toString()
            val first = async(Dispatchers.IO) { target.fetch(url) }
            val second = async(Dispatchers.IO) { target.fetch(url) }
            assertTrue(joined.await(10, TimeUnit.SECONDS))
            first.cancel()
            second.cancel()
            first.join()
            second.join()
            releaseJoiners.complete(Unit)

            server.enqueue(MockResponse().setBody("after-cancel"))
            assertArrayEquals("after-cancel".encodeToByteArray(), target.fetch(url))
            assertEquals(1, server.requestCount)
            assertArrayEquals("after-cancel".encodeToByteArray(), File(dir, TileFetcher.cacheKey(url)).readBytes())
            assertFalse(dir.listFiles()!!.any { it.name.endsWith(".part") })
            }
        }
    }

    @Test fun different_urls_download_concurrently() = runTest {
        val started = CountDownLatch(2)
        val release = CountDownLatch(1)
        val target = TileFetcher(blockingClient(started, release), dir)
        server.enqueue(MockResponse().setBody("a"))
        server.enqueue(MockResponse().setBody("b"))
        val first = async(Dispatchers.IO) { target.fetch(server.url("/a").toString()) }
        val second = async(Dispatchers.IO) { target.fetch(server.url("/b").toString()) }

        assertTrue("distinct cache keys must not wait for the first network request",
            started.await(10, TimeUnit.SECONDS))
        release.countDown()
        assertEquals(setOf("a", "b"), setOf(first.await()!!.decodeToString(), second.await()!!.decodeToString()))
        assertEquals(2, server.requestCount)
    }

    @Test fun failed_request_cleans_artifacts_and_a_later_call_retries() = runTest {
        val target = TileFetcher(OkHttpClient(), dir)
        val url = server.url("/retry").toString()
        server.enqueue(MockResponse().setResponseCode(500))
        assertNull(target.fetch(url))
        assertTrue(dir.listFiles()?.isEmpty() ?: true)

        server.enqueue(MockResponse().setBody("recovered"))
        assertArrayEquals("recovered".encodeToByteArray(), target.fetch(url))
        assertEquals(2, server.requestCount)
        assertEquals("recovered".length.toLong(), File(dir, TileFetcher.cacheKey(url)).length())
        assertFalse(dir.listFiles()!!.any { it.name.endsWith(".part") })
    }

    @Test fun publish_failure_cleans_own_temp_without_a_zero_destination_and_retry_succeeds() = runTest {
        TileCacheFilePublisher.forceRenameFallback = true
        val target = TileFetcher(OkHttpClient(), dir)
        val url = server.url("/rename-failure").toString()
        // Renaming a file over a directory fails. This is a real filesystem failure, not a
        // false early cache hit, and production must retire its own uniquely named temp.
        File(dir, TileFetcher.cacheKey(url)).mkdirs()
        server.enqueue(MockResponse().setBody("not-published"))
        assertArrayEquals("not-published".encodeToByteArray(), target.fetch(url))
        assertFalse(File(dir, TileFetcher.cacheKey(url)).exists())
        assertFalse(dir.listFiles()!!.any { it.name.endsWith(".part") || it.length() == 0L })

        TileCacheFilePublisher.forceRenameFallback = false
        server.enqueue(MockResponse().setBody("recovered"))
        assertArrayEquals("recovered".encodeToByteArray(), target.fetch(url))
        assertEquals(2, server.requestCount)
        assertArrayEquals("recovered".encodeToByteArray(), File(dir, TileFetcher.cacheKey(url)).readBytes())
        assertFalse(dir.listFiles()!!.any { it.name.endsWith(".part") || it.length() == 0L })
    }

    @Test fun clear_during_download_cannot_resurrect_the_cache() = runTest {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val target = TileFetcher(blockingClient(started, release), dir)
        val url = server.url("/old").toString()
        server.enqueue(MockResponse().setBody("old-response"))
        val inFlight = async(Dispatchers.IO) { target.fetch(url) }
        assertTrue(started.await(10, TimeUnit.SECONDS))

        target.clearCache()
        release.countDown()
        assertArrayEquals("old-response".encodeToByteArray(), inFlight.await())
        assertTrue("the pre-clear caller gets its bytes but cannot restore a cache entry",
            dir.listFiles()?.isEmpty() ?: true)
    }

    @Test fun empty_existing_entry_is_removed_before_recovery() = runTest {
        val target = TileFetcher(OkHttpClient(), dir)
        val url = server.url("/empty").toString()
        dir.mkdirs()
        File(dir, TileFetcher.cacheKey(url)).writeBytes(ByteArray(0))
        File(dir, "${TileFetcher.cacheKey(url)}.access").writeText("7")
        server.enqueue(MockResponse().setBody("valid"))

        assertArrayEquals("valid".encodeToByteArray(), target.fetch(url))
        assertArrayEquals("valid".encodeToByteArray(), File(dir, TileFetcher.cacheKey(url)).readBytes())
        assertFalse(dir.listFiles()!!.any { it.name.endsWith(".part") || it.length() == 0L })
    }

    @Test fun compatible_rename_fallback_publishes_complete_payload_and_survives_clear() = runTest {
        TileCacheFilePublisher.forceRenameFallback = true
        val target = TileFetcher(OkHttpClient(), dir)
        val url = server.url("/fallback").toString()
        server.enqueue(MockResponse().setBody("whole-payload"))
        assertArrayEquals("whole-payload".encodeToByteArray(), target.fetch(url))
        assertArrayEquals("whole-payload".encodeToByteArray(), File(dir, TileFetcher.cacheKey(url)).readBytes())
        assertFalse(dir.listFiles()!!.any { it.name.endsWith(".part") })
        target.clearCache()
        assertTrue(dir.listFiles()?.isEmpty() ?: true)
    }
}
