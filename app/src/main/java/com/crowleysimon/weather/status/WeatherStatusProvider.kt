package com.crowleysimon.weather.status

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import com.crowleysimon.family.ui.status.FamilyStatusContract

/**
 * Read-only exported ContentProvider exposing Weather's glanceable status summary
 * under [FamilyStatusContract.Weather.CONTENT_URI].
 */
class WeatherStatusProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        if (URI_MATCHER.match(uri) != CODE_SUMMARY) {
            throw IllegalArgumentException("Unsupported URI: $uri")
        }
        val columns = projection?.takeIf { it.isNotEmpty() }
            ?: FamilyStatusContract.Weather.PROJECTION
        val cursor = MatrixCursor(columns)
        val ctx = context
        val snapshot = ctx?.let { WeatherStatusSnapshotStore.read(it) }
        if (snapshot != null) {
            val row = Array<Any?>(columns.size) { index ->
                when (columns[index]) {
                    FamilyStatusContract.COL_TEXT -> snapshot.text
                    FamilyStatusContract.Weather.COL_TEMP_LABEL -> snapshot.tempLabel
                    FamilyStatusContract.Weather.COL_NEXT_RAIN_LABEL -> snapshot.nextRainLabel
                    FamilyStatusContract.Weather.COL_UPDATED_AT_MS -> snapshot.updatedAtMs
                    else -> null
                }
            }
            cursor.addRow(row)
        }
        ctx?.contentResolver?.let { resolver ->
            cursor.setNotificationUri(resolver, FamilyStatusContract.Weather.CONTENT_URI)
        }
        return cursor
    }

    override fun getType(uri: Uri): String? = when (URI_MATCHER.match(uri)) {
        CODE_SUMMARY -> MIME_SUMMARY
        else -> null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        throw UnsupportedOperationException("WeatherStatusProvider is read-only")
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        throw UnsupportedOperationException("WeatherStatusProvider is read-only")
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int {
        throw UnsupportedOperationException("WeatherStatusProvider is read-only")
    }

    companion object {
        private const val CODE_SUMMARY = 1
        private const val MIME_SUMMARY =
            "vnd.android.cursor.item/vnd.${FamilyStatusContract.Weather.AUTHORITY}.${FamilyStatusContract.PATH_SUMMARY}"

        private val URI_MATCHER = UriMatcher(UriMatcher.NO_MATCH).apply {
            addURI(
                FamilyStatusContract.Weather.AUTHORITY,
                FamilyStatusContract.PATH_SUMMARY,
                CODE_SUMMARY,
            )
        }
    }
}
