package com.crowleysimon.weather.network

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalSerializationApi::class)
class NetworkPayloadBoundsTest {
    private lateinit var server: MockWebServer
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var forecastJson: OpenMeteoForecast
    private val http = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val url = chain.request().url.newBuilder().scheme("http")
                .host("localhost").port(server.port).build()
            chain.proceed(chain.request().newBuilder().url(url).build())
        }.build()

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
        forecastJson = json.decodeFromString(fixture("openmeteo_forecast_canberra.json"))
    }
    @After fun tearDown() { server.shutdown() }

    @Test fun declared_oversize_bodies_are_rejected_as_permanent() = runTest {
        server.enqueue(MockResponse().setBody("{}")
            .setHeader("Content-Length", OpenMeteoClient.MAX_RESPONSE_BYTES + 1))
        val error = expectRequestFailure { OpenMeteoClient(http).forecast(-35.28, 149.13, "Australia/Sydney") }
        assertEquals(false, error.retryable)
    }

    @Test fun chunked_oversize_bodies_are_stopped_by_the_counting_stream() = runTest {
        val body = " ".repeat(OpenMeteoClient.MAX_RESPONSE_BYTES.toInt() + 1)
        server.enqueue(MockResponse().setChunkedBody(body, 256))
        val error = expectRequestFailure { OpenMeteoClient(http).forecast(-35.28, 149.13, "Australia/Sydney") }
        assertEquals(false, error.retryable)
    }

    @Test fun normal_null_dto_decoding_remains_null() = runTest {
        val value = forecastJson.copy(
            current = forecastJson.current!!.copy(precipitation = null, isDay = null),
            hourly = forecastJson.hourly!!.copy(
                precipitationProbability = List(168) { null },
                precipitation = List(168) { null },
                isDay = List(168) { null },
            ),
            daily = forecastJson.daily!!.copy(
                precipitationProbabilityMax = List(7) { null }, precipitationSum = List(7) { null },
            ),
        )
        server.enqueue(forecast(value))
        val parsed = OpenMeteoClient(http).forecast(-35.28, 149.13, "Australia/Sydney")
        assertEquals(168, parsed.hourly!!.precipitationProbability.size)
        assertNull(parsed.current!!.precipitation)
        assertNull(parsed.current!!.isDay)
        assertNull(parsed.hourly.precipitation.first())
        assertNull(parsed.hourly.precipitationProbability.first())
        assertNull(parsed.hourly.isDay.first())
        assertNull(parsed.daily!!.precipitationSum.first())
        assertNull(parsed.daily!!.precipitationProbabilityMax.first())
    }

    @Test fun a_valid_json_prefix_cannot_bypass_the_body_cap() = runTest {
        val body = json.encodeToString(forecastJson) + " ".repeat(OpenMeteoClient.MAX_RESPONSE_BYTES.toInt() + 1)
        server.enqueue(MockResponse().setChunkedBody(body, 1024))
        val error = expectRequestFailure { OpenMeteoClient(http).forecast(-35.28, 149.13, "Australia/Sydney") }
        assertEquals(false, error.retryable)
    }

    @Test fun rainviewer_oversize_body_is_not_transient() = runTest {
        server.enqueue(MockResponse().setBody("{}")
            .setHeader("Content-Length", RainViewerClient.MAX_RESPONSE_BYTES + 1))
        val error = expectRequestFailure { RainViewerClient(http).weatherMaps() }
        assertEquals(false, error.retryable)
    }

    @Test fun transport_failures_remain_retryable_for_both_clients() {
        val offline = OkHttpClient.Builder()
            .addInterceptor { throw java.io.IOException("offline") }
            .build()
        assertEquals(true, expectRequestFailure {
            OpenMeteoClient(offline).forecast(-35.28, 149.13, "Australia/Sydney")
        }.retryable)
        assertEquals(true, expectRequestFailure { RainViewerClient(offline).weatherMaps() }.retryable)
    }

    private fun expectRequestFailure(block: suspend () -> Unit): NetworkRequestException =
        assertThrows(NetworkRequestException::class.java) { runBlocking { block() } }

    private fun forecast(value: OpenMeteoForecast) = MockResponse().setBody(json.encodeToString(value))
    private fun fixture(name: String): String = checkNotNull(javaClass.classLoader?.getResourceAsStream(name))
        .bufferedReader().readText()
}
