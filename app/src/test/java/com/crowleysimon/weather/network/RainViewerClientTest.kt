package com.crowleysimon.weather.network

import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RainViewerClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: RainViewerClient
    private lateinit var lastRequest: Request

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val httpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                lastRequest = request
                chain.proceed(
                    request.newBuilder()
                        .url(
                            request.url.newBuilder()
                                .scheme(server.url("/").scheme)
                                .host(server.hostName)
                                .port(server.port)
                                .build(),
                        )
                        .build(),
                )
            }
            .build()
        client = RainViewerClient(httpClient)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun fixture(name: String): String =
        checkNotNull(javaClass.classLoader?.getResourceAsStream(name)) { "missing fixture $name" }
            .bufferedReader()
            .readText()

    @Test
    fun weather_maps_parses_the_live_fixture() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(fixture("rainviewer_weather_maps.json")))

        val maps = client.weatherMaps()

        assertEquals("https://tilecache.rainviewer.com", maps.host)
        assertEquals(13, maps.pastFrames.size)
        val times = maps.pastFrames.map { it.timeSec }
        assertEquals(times.sorted(), times)
        assertEquals("/v2/radar/5080e1327dad", maps.pastFrames.first().path)
        assertTrue(maps.pastFrames.all { it.path.startsWith("/v2/radar/") })
    }

    @Test
    fun empty_past_frames_are_tolerated() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"version":"2.0","generated":1,"host":"https://tilecache.rainviewer.com",
                   "radar":{"past":[],"nowcast":[]},"satellite":{"infrared":[]}}""",
            ),
        )
        val maps = client.weatherMaps()
        assertEquals("https://tilecache.rainviewer.com", maps.host)
        assertTrue(maps.pastFrames.isEmpty())
    }

    @Test
    fun http_error_throws_io_exception() {
        server.enqueue(MockResponse().setResponseCode(503).setBody("nope"))
        assertThrows(IOException::class.java) {
            runBlocking { client.weatherMaps() }
        }
    }

    @Test
    fun request_goes_to_the_public_weather_maps_endpoint() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"host":"https://h"}"""))
        client.weatherMaps()
        assertEquals("/public/weather-maps.json", lastRequest.url.encodedPath)
    }
}
