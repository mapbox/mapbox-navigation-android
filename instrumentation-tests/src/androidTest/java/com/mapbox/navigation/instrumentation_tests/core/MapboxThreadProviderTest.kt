package com.mapbox.navigation.instrumentation_tests.core

import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import com.mapbox.annotation.MapboxExperimental
import com.mapbox.common.mapboxThread
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * Checks that the Mapbox SDKs run on the thread this test run is meant to cover.
 *
 * The thread comes from the `com.mapbox.common.MapboxThreadProvider` manifest meta-data, which
 * the build fills from `-PmapboxThreadProvider`. The run names the provider it expects in the
 * `mapboxThreadProvider` instrumentation argument: `main`, also when the argument is absent, or
 * `one`. A run meant for the dedicated thread whose APK lost the meta-data override would
 * otherwise pass on the main thread, with nothing showing that it covered the wrong thread.
 */
@OptIn(MapboxExperimental::class)
class MapboxThreadProviderTest {

    @Test
    fun mapboxThreadIsTheOneThisRunExpects() {
        val expectedProvider = InstrumentationRegistry.getArguments()
            .getString(PROVIDER_ARGUMENT, MAIN_PROVIDER)
        val expectsMainThread = when (expectedProvider) {
            MAIN_PROVIDER -> true
            ONE_PROVIDER -> false
            else -> {
                fail("Unknown $PROVIDER_ARGUMENT '$expectedProvider', use 'main' or 'one'")
                return
            }
        }

        val mapboxLooper = mapboxThread.handler.looper

        assertEquals(
            "With the '$expectedProvider' provider the Mapbox thread must " +
                (if (expectsMainThread) "be" else "not be") +
                " the main thread, but it is ${mapboxLooper.thread.name}",
            expectsMainThread,
            mapboxLooper == Looper.getMainLooper(),
        )
    }

    private companion object {
        const val PROVIDER_ARGUMENT = "mapboxThreadProvider"
        const val MAIN_PROVIDER = "main"
        const val ONE_PROVIDER = "one"
    }
}
