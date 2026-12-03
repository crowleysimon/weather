package com.crowleysimon.weather.status

import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.family.ui.status.FamilyStatusContract
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.data.WeatherDatabase
import com.crowleysimon.weather.testing.SAMPLE_SEED_INSTANT
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.saveSample
import com.crowleysimon.weather.testing.testSettingsStore
import java.time.Clock
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class WeatherStatusProviderTest {
    private lateinit var context: Context
    private lateinit var provider: WeatherStatusProvider

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(WeatherStatusSnapshotStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        provider = Robolectric.setupContentProvider(
            WeatherStatusProvider::class.java,
            FamilyStatusContract.Weather.AUTHORITY,
        )
    }

    @Test
    fun query_returns_empty_cursor_when_no_snapshot_is_cached() {
        val cursor = provider.query(
            FamilyStatusContract.Weather.CONTENT_URI,
            null,
            null,
            null,
            null,
        )
        cursor.use {
            assertEquals(0, it.count)
            assertFalse(it.moveToFirst())
        }
    }

    @Test
    fun query_returns_populated_row_with_rain() {
        WeatherStatusSnapshotStore.write(
            context,
            WeatherStatusSnapshot(
                text = "18° · Rain 15:00",
                tempLabel = "18°",
                nextRainLabel = "Rain 15:00",
                updatedAtMs = 1_700_000_000_000L,
            ),
        )

        val cursor = provider.query(
            FamilyStatusContract.Weather.CONTENT_URI,
            FamilyStatusContract.Weather.PROJECTION,
            null,
            null,
            null,
        )
        cursor.use {
            assertEquals(1, it.count)
            assertTrue(it.moveToFirst())
            assertEquals("18° · Rain 15:00", it.getString(it.getColumnIndexOrThrow(FamilyStatusContract.COL_TEXT)))
            assertEquals("18°", it.getString(it.getColumnIndexOrThrow(FamilyStatusContract.Weather.COL_TEMP_LABEL)))
            assertEquals(
                "Rain 15:00",
                it.getString(it.getColumnIndexOrThrow(FamilyStatusContract.Weather.COL_NEXT_RAIN_LABEL)),
            )
            assertEquals(
                1_700_000_000_000L,
                it.getLong(it.getColumnIndexOrThrow(FamilyStatusContract.Weather.COL_UPDATED_AT_MS)),
            )
        }
    }

    @Test
    fun query_returns_populated_row_without_rain() {
        WeatherStatusSnapshotStore.write(
            context,
            WeatherStatusSnapshot(
                text = "22°",
                tempLabel = "22°",
                nextRainLabel = null,
                updatedAtMs = 1_700_000_001_000L,
            ),
        )

        val cursor = provider.query(
            FamilyStatusContract.Weather.CONTENT_URI,
            null,
            null,
            null,
            null,
        )
        cursor.use {
            assertEquals(1, it.count)
            assertTrue(it.moveToFirst())
            assertEquals("22°", it.getString(it.getColumnIndexOrThrow(FamilyStatusContract.COL_TEXT)))
            assertEquals("22°", it.getString(it.getColumnIndexOrThrow(FamilyStatusContract.Weather.COL_TEMP_LABEL)))
            assertNull(it.getString(it.getColumnIndexOrThrow(FamilyStatusContract.Weather.COL_NEXT_RAIN_LABEL)))
        }
    }

    @Test
    fun query_honours_custom_projection() {
        WeatherStatusSnapshotStore.write(
            context,
            WeatherStatusSnapshot(
                text = "18°",
                tempLabel = "18°",
                nextRainLabel = null,
                updatedAtMs = 42L,
            ),
        )

        val cursor = provider.query(
            FamilyStatusContract.Weather.CONTENT_URI,
            arrayOf(FamilyStatusContract.COL_TEXT),
            null,
            null,
            null,
        )
        cursor.use {
            assertEquals(1, it.columnCount)
            assertTrue(it.moveToFirst())
            assertEquals("18°", it.getString(0))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun query_rejects_unknown_uri() {
        provider.query(
            Uri.parse("content://${FamilyStatusContract.Weather.AUTHORITY}/other"),
            null,
            null,
            null,
            null,
        )
    }

    @Test(expected = UnsupportedOperationException::class)
    fun insert_throws_unsupported() {
        provider.insert(FamilyStatusContract.Weather.CONTENT_URI, ContentValues())
    }

    @Test(expected = UnsupportedOperationException::class)
    fun update_throws_unsupported() {
        provider.update(FamilyStatusContract.Weather.CONTENT_URI, ContentValues(), null, null)
    }

    @Test(expected = UnsupportedOperationException::class)
    fun delete_throws_unsupported() {
        provider.delete(FamilyStatusContract.Weather.CONTENT_URI, null, null)
    }

    @Test
    fun publisher_updates_snapshot_and_notifies_content_resolver() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val db = Room.inMemoryDatabaseBuilder(context, WeatherDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val clock = Clock.fixed(SAMPLE_SEED_INSTANT, ZoneOffset.UTC)
            val locations = LocationRepository(db.locationDao(), db.forecastDao(), clock)
            val forecasts = ForecastRepository(db.forecastDao(), clock)
            val settings = testSettingsStore(context, scope)
            val snapshotStore = WeatherStatusSnapshotStore(context)
            val publisher = WeatherStatusPublisher(locations, forecasts, settings, snapshotStore)

            var notified = false
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    notified = true
                }
            }
            context.contentResolver.registerContentObserver(
                FamilyStatusContract.Weather.CONTENT_URI,
                true,
                observer,
            )

            try {
                val id = locations.addSample()
                forecasts.saveSample(locations.get(id)!!, clock)

                publisher.publishCurrent()
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                assertTrue("Expected notifyChange on Weather status URI", notified)
                val snapshot = snapshotStore.read()
                assertNotNull(snapshot)
                assertEquals("10°", snapshot!!.tempLabel)
            } finally {
                context.contentResolver.unregisterContentObserver(observer)
            }
        } finally {
            db.close()
            scope.cancel()
        }
    }
}
