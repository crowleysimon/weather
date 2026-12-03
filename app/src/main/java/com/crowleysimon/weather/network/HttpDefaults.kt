package com.crowleysimon.weather.network

import okhttp3.OkHttpClient

/**
 * Shared HTTP defaults. The identifying User-Agent is required by the OSM tile
 * usage policy and polite everywhere else; tests build clients through the same
 * path so the header is verified where it is set.
 */
object HttpDefaults {
    const val USER_AGENT = "Weather/1.0 (Android; keypad phone) com.crowleysimon.weather"

    fun client(): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .build(),
            )
        }
        .build()
}
