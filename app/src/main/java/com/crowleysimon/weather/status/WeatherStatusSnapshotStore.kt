package com.crowleysimon.weather.status

import android.content.Context
import com.crowleysimon.family.ui.status.FamilyStatusContract
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lightweight SharedPreferences cache backing [WeatherStatusProvider] so the Launcher
 * can query the latest summary without spinning up Room on a cold ContentProvider bind.
 */
@Singleton
class WeatherStatusSnapshotStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun read(): WeatherStatusSnapshot? = read(context)

    fun write(snapshot: WeatherStatusSnapshot?) {
        write(context, snapshot)
    }

    companion object {
        const val PREFS_NAME = "weather_status_snapshot"
        private const val KEY_TEXT = "text"
        private const val KEY_TEMP_LABEL = "temp_label"
        private const val KEY_NEXT_RAIN_LABEL = "next_rain_label"
        private const val KEY_UPDATED_AT_MS = "updated_at_ms"

        fun read(context: Context): WeatherStatusSnapshot? {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val text = prefs.getString(KEY_TEXT, null) ?: return null
            val tempLabel = prefs.getString(KEY_TEMP_LABEL, null) ?: return null
            val nextRainLabel = prefs.getString(KEY_NEXT_RAIN_LABEL, null)
            val updatedAtMs = prefs.getLong(KEY_UPDATED_AT_MS, 0L)
            return WeatherStatusSnapshot(
                text = text,
                tempLabel = tempLabel,
                nextRainLabel = nextRainLabel,
                updatedAtMs = updatedAtMs,
            )
        }

        fun write(context: Context, snapshot: WeatherStatusSnapshot?) {
            val previous = read(context)
            if (previous == snapshot) return
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().apply {
                if (snapshot == null) {
                    clear()
                } else {
                    putString(KEY_TEXT, snapshot.text)
                    putString(KEY_TEMP_LABEL, snapshot.tempLabel)
                    if (snapshot.nextRainLabel != null) {
                        putString(KEY_NEXT_RAIN_LABEL, snapshot.nextRainLabel)
                    } else {
                        remove(KEY_NEXT_RAIN_LABEL)
                    }
                    putLong(KEY_UPDATED_AT_MS, snapshot.updatedAtMs)
                }
            }.apply()
            context.contentResolver.notifyChange(FamilyStatusContract.Weather.CONTENT_URI, null)
        }
    }
}
