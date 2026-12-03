package com.crowleysimon.weather.di

import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Replaces [AppModule] so a test can move the graph's clock across a local
 * midnight (`WeekTodayHighlightTest` does it at the ViewModel tier; N16 does it
 * through the running screen). [MutableTestClock] delegates to the system clock
 * until it is pinned, so every other test is behaviour-identical.
 *
 * The `IoDispatcher` provider is moved across from [AppModule] verbatim — the
 * only substitution is the clock.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AppModule::class])
object TestAppModule {
    @Provides
    @Singleton
    fun provideClock(): MutableTestClock = MutableTestClock()

    /** The same instance under the production key, so production injections are unchanged. */
    @Provides
    fun provideClockAsClock(clock: MutableTestClock): Clock = clock

    @Provides
    @Singleton
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}

/**
 * A [Clock] a test can pin to an instant, with zones honoured the way
 * `Clock.systemUTC().withZone(...)` honours them. Until [set] is called it reads the
 * system clock, and the overridden instant applies to every zone view.
 */
class MutableTestClock : Clock() {
    @Volatile
    private var pinned: Instant? = null

    fun set(instant: Instant) {
        pinned = instant
    }

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun instant(): Instant = pinned ?: Clock.systemUTC().instant()

    override fun withZone(zone: ZoneId?): Clock = object : Clock() {
        override fun getZone(): ZoneId = zone ?: ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this@MutableTestClock.withZone(zone)
        override fun instant(): Instant = this@MutableTestClock.instant()
    }
}
