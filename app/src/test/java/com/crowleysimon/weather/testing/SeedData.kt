package com.crowleysimon.weather.testing

import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.GeoResult
import com.crowleysimon.weather.data.LocationEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.network.CurrentBlock
import com.crowleysimon.weather.network.DailyBlock
import com.crowleysimon.weather.network.HourlyBlock
import com.crowleysimon.weather.network.OpenMeteoForecast
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Canonical seed data for the real-graph tier.
 *
 * Every integration test needs *rows*, not a fake: a test whose screen renders
 * nothing passes just as happily as one that renders the right thing. So the seed
 * goes through the real repositories and therefore the real Room DAOs, and the
 * payload is deliberately small so the assertions can name the exact row text.
 *
 * The dates are fixed strings rather than "now" because the graph's `Clock` is the
 * real system clock, so a relative seed would make the Today window and the Week
 * highlight depend on the day the suite runs. What these rows prove is the render
 * and the read; crossing local midnight is `WeekTodayHighlightTest`'s job, with a
 * `MovableClock` it can actually move.
 */
const val WOLLONGONG_ZONE = "Australia/Sydney"

/**
 * The anchor the pinned-clock suites use for both sides of the seed.
 *
 * They pin the graph's `MutableTestClock` to this instant and pass that same clock
 * to `saveSample`, so the seeded next-hour rows and Today's [now, local midnight)
 * query window share one anchor instead of drifting with the wall clock. 20:05 on
 * 2026-09-21 in Sydney matches the fixed 2026-09-21 fixtures the suite already
 * asserts, and it is daytime, so the next-hour rows stay inside today.
 */
val SAMPLE_SEED_INSTANT: Instant = Instant.parse("2026-09-21T10:05:00Z")

fun wollongong(name: String = "Wollongong") = GeoResult(
    name = name,
    admin1 = "New South Wales",
    latitude = -34.42,
    longitude = 150.89,
    timezone = WOLLONGONG_ZONE,
)

fun canberra(name: String = "Canberra") = GeoResult(
    name = name,
    admin1 = "Australian Capital Territory",
    latitude = -35.28,
    longitude = 149.13,
    timezone = WOLLONGONG_ZONE,
)

/** 9.7 °C and overcast: one hour row and one day row, so Today and Week each show a row. */
fun sampleForecast(zone: String = WOLLONGONG_ZONE): OpenMeteoForecast = OpenMeteoForecast(
    latitude = -34.42,
    longitude = 150.89,
    utcOffsetSeconds = 36000,
    timezone = zone,
    current = CurrentBlock(
        time = "2026-09-21T19:45",
        temperature2m = 9.7,
        apparentTemperature = 6.0,
        relativeHumidity2m = 81,
        precipitation = 0.0,
        weatherCode = 3,
        windSpeed10m = 19.3,
        windDirection10m = 103,
        isDay = 0,
    ),
    hourly = HourlyBlock(
        // 20:00 in Sydney is 10:00 UTC, so the rendered hour label is a constant.
        time = listOf("2026-09-21T20:00"),
        temperature2m = listOf(9.7),
        precipitationProbability = listOf(35),
        precipitation = listOf(0.1),
        weatherCode = listOf(51),
        isDay = listOf(0),
    ),
    daily = DailyBlock(
        time = listOf("2026-09-21"),
        weatherCode = listOf(3),
        temperature2mMax = listOf(19.8),
        temperature2mMin = listOf(8.2),
        precipitationSum = listOf(0.2),
        precipitationProbabilityMax = listOf(29),
    ),
)

/**
 * [sampleForecast] with its hourly and daily windows moved to the future.
 *
 * This is not a convenience, it is a requirement. `ForecastRepository.save`
 * prunes rows the window no longer needs — hourly before (local midnight − 24 h),
 * daily before local midnight — and the repository reads the graph's `Clock`. So a
 * fixed 2026-09-21 payload is *deleted by its own save call* once that day has
 * passed: the Week screen would render "No forecast yet" and Today "No hours to
 * show" while every assertion in the file still passed against Home. Relative
 * windows are what make a row survive its own write.
 *
 * [clock] defaults to the system clock, so existing callers are unchanged. A suite
 * that pins the graph's clock before seeding passes that same clock here, and then
 * the seed and the query window are anchored to one instant rather than two clocks.
 * Because Today only shows [now, local midnight), that anchor should be daytime;
 * if it is not, the first row moves to the next representable minute so the day's
 * last hour still has a visible row instead of "No hours to show".
 *
 * The hour *labels* therefore move with the anchor, so assertions on Today use
 * a substring; the values, and Week's "Today" marker, do not.
 */
fun liveSampleForecast(
    zone: String = WOLLONGONG_ZONE,
    temperatureC: Double = 9.7,
    clock: Clock = Clock.systemUTC(),
): OpenMeteoForecast {
    val zoneId = ZoneId.of(zone)
    val now = ZonedDateTime.now(clock.withZone(zoneId))
    val midnight = now.toLocalDate().plusDays(1).atStartOfDay(zoneId)
    val nextHour = now.withMinute(0).withSecond(0).withNano(0).plusHours(1)
    // The last hour of the local day: the next whole hour is already tomorrow, so
    // observeHourlyFromNow's [now, midnight) window would drop every seeded row.
    // Anchor the first row at the next minute the payload can express instead.
    val firstHour = if (nextHour.isBefore(midnight)) {
        nextHour
    } else if (now.second == 0 && now.nano == 0) {
        now
    } else {
        now.withSecond(0).withNano(0).plusMinutes(1)
    }
    val today = now.toLocalDate()
    val local = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
    val hours = listOf(temperatureC, temperatureC + 0.7, temperatureC + 1.4)
    return OpenMeteoForecast(
        latitude = -34.42,
        longitude = 150.89,
        utcOffsetSeconds = 36000,
        timezone = zone,
        current = CurrentBlock(
            time = firstHour.minusHours(1).format(local),
            temperature2m = temperatureC,
            apparentTemperature = temperatureC - 3.7,
            relativeHumidity2m = 81,
            precipitation = 0.0,
            weatherCode = 3,
            windSpeed10m = 19.3,
            windDirection10m = 103,
            isDay = 0,
        ),
        hourly = HourlyBlock(
            time = (0L..2L).map { firstHour.plusHours(it).format(local) },
            temperature2m = hours,
            precipitationProbability = listOf(35, 20, 10),
            precipitation = listOf(0.1, 0.0, 0.0),
            weatherCode = listOf(51, 3, 1),
            isDay = listOf(1, 1, 1),
        ),
        daily = DailyBlock(
            time = (0L..2L).map { today.plusDays(it).toString() },
            weatherCode = listOf(3, 61, 0),
            temperature2mMax = listOf(19.8, 21.3, 17.0),
            temperature2mMin = listOf(8.2, 9.0, 6.5),
            precipitationSum = listOf(0.2, 4.1, 0.0),
            precipitationProbabilityMax = listOf(29, 80, 5),
        ),
    )
}

/** Adds a saved location through the real repository and returns its id. */
suspend fun LocationRepository.addSample(name: String = "Wollongong"): String =
    add(wollongong(name))

suspend fun LocationRepository.addCanberra(): String = add(canberra())

/** Writes the sample forecast through the real repository, so Room holds real rows. */
suspend fun ForecastRepository.saveSample(location: LocationEntity, clock: Clock = Clock.systemUTC()) {
    save(location, liveSampleForecast(location.timezone, clock = clock))
}

/**
 * The same window at a different temperature.
 *
 * A flow test that seeds two locations from one payload cannot tell them apart on
 * screen, so "Home follows the active location" would pass against a Home that
 * ignored the setting entirely. Giving the second location a distinct reading makes
 * the switch observable as a *number* changing, which is the only way to prove the
 * app re-read rather than re-rendered.
 */
suspend fun ForecastRepository.saveSampleAt(
    location: LocationEntity,
    temperatureC: Double,
    clock: Clock = Clock.systemUTC(),
) {
    save(location, liveSampleForecast(location.timezone, temperatureC, clock))
}
