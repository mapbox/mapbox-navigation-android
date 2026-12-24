package com.mapbox.navigation.instrumentation_tests.core

import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import com.mapbox.annotation.MapboxExperimental
import com.mapbox.common.mapboxThread
import com.mapbox.navigation.testing.ui.utils.coroutines.SDK_TEST_THREAD_ARGUMENT
import com.mapbox.navigation.testing.ui.utils.coroutines.SDK_TEST_THREAD_MAIN
import com.mapbox.navigation.testing.ui.utils.coroutines.SDK_TEST_THREAD_MAPBOX
import com.mapbox.navigation.testing.ui.utils.coroutines.runOnSdkTestThread
import com.mapbox.navigation.testing.ui.utils.coroutines.sdkTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Checks that [sdkTest] and [runOnSdkTestThread] run their blocks, where the tests and the test
 * rules call the SDK, on the thread this test run is meant to cover.
 *
 * The run names the thread in the `sdkTestThread` instrumentation argument: `main` or `mapbox`.
 * With the Mapbox SDKs on the main thread the two are the same thread and the argument may be
 * absent. With the SDKs on a dedicated thread the run has to name one: a run meant to call the
 * SDK on the Mapbox thread that lost the argument would otherwise pass with its calls made on
 * the main thread, with nothing showing that it covered the wrong thread.
 */
@OptIn(MapboxExperimental::class)
class SdkTestThreadTest {

    @Test
    fun sdkTestRunsItsBlockOnTheThreadThisRunExpects() {
        var blockLooper: Looper? = null
        sdkTest {
            blockLooper = Looper.myLooper()
        }

        assertRanOnExpectedThread("sdkTest", blockLooper)
    }

    @Test
    fun runOnSdkTestThreadRunsItsBlockOnTheThreadThisRunExpects() {
        var blockLooper: Looper? = null
        runOnSdkTestThread {
            blockLooper = Looper.myLooper()
        }

        assertRanOnExpectedThread("runOnSdkTestThread", blockLooper)
    }

    private fun assertRanOnExpectedThread(function: String, blockLooper: Looper?) {
        val mainLooper = Looper.getMainLooper()
        val mapboxLooper = mapboxThread.handler.looper
        val expectedThread = InstrumentationRegistry.getArguments()
            .getString(SDK_TEST_THREAD_ARGUMENT)
        if (mapboxLooper != mainLooper) {
            assertNotNull(
                "The Mapbox SDKs run on a dedicated thread, so the run has to name the thread " +
                    "its tests call them from: pass $SDK_TEST_THREAD_ARGUMENT=" +
                    "$SDK_TEST_THREAD_MAIN or $SDK_TEST_THREAD_MAPBOX",
                expectedThread,
            )
        }
        val expectedLooper = when (expectedThread) {
            null, SDK_TEST_THREAD_MAIN -> mainLooper
            SDK_TEST_THREAD_MAPBOX -> mapboxLooper
            else -> throw IllegalArgumentException(
                "Unknown $SDK_TEST_THREAD_ARGUMENT '$expectedThread', " +
                    "use '$SDK_TEST_THREAD_MAIN' or '$SDK_TEST_THREAD_MAPBOX'",
            )
        }

        assertEquals(
            "With $SDK_TEST_THREAD_ARGUMENT '$expectedThread' the block of $function must run " +
                "on ${expectedLooper.thread.name}, but it ran on ${blockLooper?.thread?.name}",
            expectedLooper,
            blockLooper,
        )
    }
}
