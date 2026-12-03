package com.crowleysimon.weather.network

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenMeteoClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OpenMeteoClient
    private lateinit var lastRequest: Request

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val httpClient = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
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
        client = OpenMeteoClient(httpClient)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun fixture(name: String): String =
        checkNotNull(javaClass.classLoader?.getResourceAsStream(name)) { "missing fixture $name" }
            .bufferedReader()
            .readText()

    private fun enqueueJson(body: String) {
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
    }

    @Test
    fun forecast_parses_the_live_fixture() = runTest {
        enqueueJson(fixture("openmeteo_forecast_canberra.json"))

        val forecast = client.forecast(-35.2833, 149.2167, "Australia/Sydney")

        assertEquals("Australia/Sydney", forecast.timezone)
        assertEquals(8.7, forecast.current!!.temperature2m, 0.001)
        assertEquals(5.6, forecast.current.apparentTemperature, 0.001)
        assertEquals(80, forecast.current.relativeHumidity2m)
        assertEquals(3, forecast.current.weatherCode)
        assertEquals(13.7, forecast.current.windSpeed10m, 0.001)
        assertEquals(103, forecast.current.windDirection10m)
        assertEquals(0, forecast.current.isDay)
        assertEquals(168, forecast.hourly!!.time.size)
        assertEquals(168, forecast.hourly.precipitationProbability.size)
        assertEquals(168, forecast.hourly.weatherCode.size)
        assertEquals(168, forecast.hourly.isDay.size)
        assertEquals(0, forecast.hourly.isDay[0])
        assertEquals(1, forecast.hourly.isDay[12])
        assertEquals(7, forecast.daily!!.time.size)
        assertEquals(7, forecast.daily.precipitationProbabilityMax.size)
    }

    @Test
    fun forecast_requests_the_documented_parameters() = runTest {
        enqueueJson(fixture("openmeteo_forecast_canberra.json"))

        client.forecast(-35.2833, 149.2167, "Australia/Sydney")

        val url = lastRequest.url
        assertEquals("/v1/forecast", url.encodedPath)
        assertEquals("temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,weather_code,wind_speed_10m,wind_direction_10m,is_day", url.queryParameter("current"))
        assertEquals("temperature_2m,precipitation_probability,precipitation,weather_code,is_day", url.queryParameter("hourly"))
        assertEquals("weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max", url.queryParameter("daily"))
        assertEquals("7", url.queryParameter("forecast_days"))
        assertEquals("Australia/Sydney", url.queryParameter("timezone"))
        assertEquals("-35.2833", url.queryParameter("latitude"))
        assertEquals("149.2167", url.queryParameter("longitude"))
    }

    @Test
    fun search_parses_and_maps_results() = runTest {
        enqueueJson(fixture("openmeteo_geocode_wollongong.json"))

        val results = client.search("Wollongong")

        assertEquals(2, results.size)
        val first = results.first()
        assertEquals("Wollongong", first.name)
        assertEquals("New South Wales", first.admin1)
        assertEquals(-34.424, first.latitude, 0.0001)
        assertEquals(150.89345, first.longitude, 0.0001)
        assertEquals("Australia/Sydney", first.timezone)
        assertEquals("AU", lastRequest.url.queryParameter("countryCode"))
        assertNull(lastRequest.url.queryParameter("country_code"))
        assertEquals("8", lastRequest.url.queryParameter("count"))
    }

    /**
     * The live API honours `countryCode`, not `country_code`: the same Manly query
     * returns US first when the key is wrong. This dispatcher reproduces that so
     * the assertion fails if the client ever regresses to the misspelled key.
     */
    @Test
    fun search_returns_only_australian_results_for_manly() = runTest {
        val australian = fixture("openmeteo_geocode_manly.json")
        val unfiltered = fixture("openmeteo_geocode_manly_unfiltered.json")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val filtered = request.requestUrl?.queryParameter("countryCode") == "AU"
                return MockResponse()
                    .setResponseCode(200)
                    .setBody(if (filtered) australian else unfiltered)
            }
        }

        val results = client.search("Manly")

        assertEquals(8, results.size)
        results.forEach { result ->
            assertTrue(
                "${result.name}, ${result.admin1} is not in Australia",
                result.timezone.startsWith("Australia/"),
            )
        }
    }

    /**
     * The live API answers "Melbourne" with two rows that render identically as
     * "Melbourne Airport, Victoria · Hume": a PPLX suburb and the AIRP airport
     * 0.7 km apart. Numbered rows the user cannot tell apart must collapse to the
     * first (the API's preferred) hit rather than spend two of nine slots on it.
     */
    @Test
    fun search_collapses_hits_that_render_the_same_label() = runTest {
        enqueueJson(fixture("openmeteo_geocode_melbourne.json"))

        val results = client.search("Melbourne")

        assertEquals(
            listOf("Melbourne", "Melbourne CBD", "Melbourne Park", "Melbourne Airport"),
            results.map { it.name },
        )
        val airport = results.single { it.name == "Melbourne Airport" }
        assertEquals(-37.67427, airport.latitude, 0.00001)
        assertEquals(144.85182, airport.longitude, 0.00001)
    }

    @Test
    fun search_without_results_returns_empty() = runTest {
        enqueueJson("""{"generationtime_ms":0.1}""")
        assertTrue(client.search("Nowhere").isEmpty())
    }

    @Test
    fun http_error_throws_io_exception() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))
        assertThrows(IOException::class.java) {
            runBlocking { client.forecast(-35.0, 149.0, "Australia/Sydney") }
        }
    }

    @Test
    fun non_json_body_throws_serialization_exception() {
        enqueueJson("not json at all")
        assertThrows(SerializationException::class.java) {
            runBlocking { client.forecast(-35.0, 149.0, "Australia/Sydney") }
        }
    }
}
