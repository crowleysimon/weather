package com.crowleysimon.weather.testing

import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.network.ForecastSource
import com.crowleysimon.weather.network.HttpDefaults
import com.crowleysimon.weather.network.OpenMeteoClient
import com.crowleysimon.weather.network.OpenMeteoForecast
import com.crowleysimon.weather.network.PlaceSearch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

/**
 * Weather's real network boundary, on a MockWebServer.
 *
 * Guidelines §6 ask for MockWebServer plus the real client at the boundary rather
 * than a hand-written fake, and this app is the one in the family that genuinely
 * has one: Open-Meteo for forecasts and place search. The flow tests swap this in
 * and exercise [OpenMeteoClient] itself — its URLs, its headers, its JSON decoding,
 * its `IOException` on a non-2xx — with only the host rewritten. Faking the payload
 * instead would test the test, not the app.
 *
 * The rewrite is an interceptor rather than a production seam precisely because
 * there is no production seam to add: `OpenMeteoClient` builds absolute URLs, and
 * the test points them at a local socket. That keeps `app/src/main` untouched and
 * keeps the client under test byte-for-byte the shipping one.
 */
class ForecastTestServer : AutoCloseable {
    private val server = MockWebServer().apply { start() }

    /**
     * Every request the real client made, in order, headers and query intact.
     *
     * Copy-on-write because the interceptor appends on OkHttp's thread while a
     * test iterates it; a plain ArrayList makes that iteration throw
     * ConcurrentModificationException as a request lands mid-scan.
     */
    val requests: MutableList<Request> = CopyOnWriteArrayList()

    /**
     * When set, the client holds its next request here before it is sent — the
     * in-flight seam that makes a refresh observable while it runs. The test
     * releases it with `countDown()`; [close] releases it defensively so a failing
     * test cannot wedge teardown. Default null, so every other test's request goes
     * straight through.
     */
    @Volatile
    var requestGate: CountDownLatch? = null

    val client: OpenMeteoClient = OpenMeteoClient(
        // Built from the production defaults and only *extended* with the host
        // rewrite, so the headers the app really sends — the identifying User-Agent
        // OSM's tile policy requires — are on the wire in tests too.
        HttpDefaults.client().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                requests += request
                requestGate?.await(10, TimeUnit.SECONDS)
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
            .build(),
    )

    fun enqueue(body: String) {
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
    }

    fun enqueueError(code: Int = 500) {
        server.enqueue(MockResponse().setResponseCode(code).setBody("upstream is unwell"))
    }

    override fun close() {
        requestGate?.countDown()
        server.shutdown()
    }
}

/** The live Open-Meteo payloads the network tests serve, recorded from the real API. */
fun realForecastFixture(): String = testFixture("openmeteo_forecast_canberra.json")

fun realGeocodeFixture(): String = testFixture("openmeteo_geocode_wollongong.json")

fun realManlyGeocodeFixture(): String = testFixture("openmeteo_geocode_manly.json")

private fun testFixture(name: String): String =
    checkNotNull(ForecastTestServer::class.java.classLoader?.getResourceAsStream(name)) {
        "missing fixture $name"
    }.bufferedReader().readText()

/**
 * The graph's [ForecastSource] and [PlaceSearch], delegating to the real
 * [OpenMeteoClient] whenever a test has attached a [ForecastTestServer].
 *
 * With no server attached it answers from [sampleForecast] and an empty result
 * list, which is what the rest of the flow tests want: a deterministic, offline
 * graph. The seam is a mutable field rather than a second `@TestInstallIn` module
 * because Hilt replaces a module once per test source set, and a test that wants
 * the network boundary has to opt in without disturbing its neighbours.
 */
@Singleton
class TestOpenMeteo @Inject constructor() : ForecastSource, PlaceSearch {
    @Volatile
    var server: ForecastTestServer? = null

    override suspend fun forecast(
        latitude: Double,
        longitude: Double,
        timezone: String,
    ): OpenMeteoForecast = server?.client?.forecast(latitude, longitude, timezone)
        ?: sampleForecast(timezone)

    override suspend fun search(query: String): List<GeoResult> =
        server?.client?.search(query) ?: emptyList()
}
