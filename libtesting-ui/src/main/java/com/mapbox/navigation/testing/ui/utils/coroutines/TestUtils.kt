package com.mapbox.navigation.testing.ui.utils.coroutines

import android.annotation.SuppressLint
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.mapbox.annotation.MapboxExperimental
import com.mapbox.common.dispatchers.SdkDispatchers
import com.mapbox.navigation.base.route.NavigationRoute
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.RoutesSetCallback
import com.mapbox.navigation.core.directions.session.RoutesExtra
import com.mapbox.navigation.core.directions.session.RoutesObserver
import com.mapbox.navigation.core.directions.session.RoutesUpdatedResult
import com.mapbox.navigation.core.trip.session.NavigationSessionState
import com.mapbox.navigation.core.trip.session.NavigationSessionStateObserver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

const val DEFAULT_MAX_TIME_TO_UPDATE_ROUTE = 5_000L
const val DEFAULT_TIMEOUT_FOR_SDK_TEST = 30_000L

/**
 * Instrumentation argument that names the thread the tests call the SDK from, for a whole test
 * run: [SDK_TEST_THREAD_MAIN], also when the argument is absent, or [SDK_TEST_THREAD_MAPBOX].
 * [sdkTest] and [runOnSdkTestThread] run their blocks on it.
 */
const val SDK_TEST_THREAD_ARGUMENT = "sdkTestThread"

/**
 * The Android main thread. When the Mapbox SDKs run on a dedicated thread, this is an app that
 * did not move its calls to the Mapbox thread.
 */
const val SDK_TEST_THREAD_MAIN = "main"

/**
 * The Mapbox thread: the main thread by default, or the dedicated thread when the app is built
 * with one. A block that touches views has to switch to the main thread for that.
 */
const val SDK_TEST_THREAD_MAPBOX = "mapbox"

/**
 * Runs [block] and waits for it, failing after [timeout].
 *
 * The block is where a test calls the SDK, so its thread is the thread an app would call the
 * SDK from. A test run chooses it with [SDK_TEST_THREAD_ARGUMENT].
 */
fun sdkTest(
    timeout: Long = DEFAULT_TIMEOUT_FOR_SDK_TEST,
    block: suspend CoroutineScope.() -> Unit
) {
    runBlocking(sdkTestDispatcher()) {
        withTimeout(timeout) {
            block()
        }
    }
}

/**
 * Runs [block] on the thread [sdkTest] runs its block on, and waits for it. For code that calls
 * the SDK outside of [sdkTest], such as a test rule.
 */
@OptIn(MapboxExperimental::class)
fun runOnSdkTestThread(block: () -> Unit) {
    when (sdkTestThread()) {
        SDK_TEST_THREAD_MAPBOX -> runBlocking(SdkDispatchers.Mapbox.immediate) { block() }
        else -> InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
    }
}

@OptIn(MapboxExperimental::class)
private fun sdkTestDispatcher(): CoroutineDispatcher =
    when (sdkTestThread()) {
        SDK_TEST_THREAD_MAPBOX -> SdkDispatchers.Mapbox.immediate
        else -> SdkDispatchers.Main.immediate
    }

private fun sdkTestThread(): String {
    val thread = InstrumentationRegistry.getArguments()
        .getString(SDK_TEST_THREAD_ARGUMENT, SDK_TEST_THREAD_MAIN)
    require(thread == SDK_TEST_THREAD_MAIN || thread == SDK_TEST_THREAD_MAPBOX) {
        "Unknown $SDK_TEST_THREAD_ARGUMENT '$thread', " +
            "use '$SDK_TEST_THREAD_MAIN' or '$SDK_TEST_THREAD_MAPBOX'"
    }
    return thread
}

@OptIn(ExperimentalCoroutinesApi::class)
private suspend fun MapboxNavigation.executeActionAndWaitForSessionState(
    stateClass: Class<out NavigationSessionState>,
    action: MapboxNavigation.() -> Unit
) {
    suspendCancellableCoroutine<Unit?> {
        val observer = object : NavigationSessionStateObserver {
            override fun onNavigationSessionStateChanged(
                navigationSession: NavigationSessionState
            ) {
                if (navigationSession.javaClass == stateClass) {
                    unregisterNavigationSessionStateObserver(this)
                    it.resume(null) {}
                }
            }
        }
        it.invokeOnCancellation { unregisterNavigationSessionStateObserver(observer) }
        registerNavigationSessionStateObserver(observer)
        action()
    }
}

@SuppressLint("MissingPermission")
suspend fun MapboxNavigation.startTripSessionAndWaitForFreeDriveState() {
    check(getNavigationRoutes().isEmpty()) {
        "startTripSessionAndWaitForFreeDriveState should not be invoked " +
            "when routes have previously been set to MapboxNavigation"
    }

    executeActionAndWaitForSessionState(NavigationSessionState.FreeDrive::class.java) {
        startTripSession()
    }
}

@SuppressLint("MissingPermission")
suspend fun MapboxNavigation.startTripSessionAndWaitForActiveGuidanceState() {
    check(getNavigationRoutes().isNotEmpty()) {
        "startTripSessionAndWaitForActiveGuidanceState should only be invoked " +
            "when routes have previously been set to MapboxNavigation"
    }

    executeActionAndWaitForSessionState(NavigationSessionState.ActiveGuidance::class.java) {
        startTripSession()
    }
}

suspend fun MapboxNavigation.stopTripSessionAndWaitForIdleState() {
    executeActionAndWaitForSessionState(NavigationSessionState.Idle::class.java) {
        stopTripSession()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
suspend fun MapboxNavigation.clearNavigationRoutesAndWaitForUpdate() =
    withTimeout(DEFAULT_MAX_TIME_TO_UPDATE_ROUTE) {
        suspendCancellableCoroutine<Unit?> {
            val observer = object : RoutesObserver {
                override fun onRoutesChanged(result: RoutesUpdatedResult) {
                    if (result.reason == RoutesExtra.ROUTES_UPDATE_REASON_CLEAN_UP) {
                        unregisterRoutesObserver(this)
                        it.resume(null) {}
                    }
                }
            }
            it.invokeOnCancellation { unregisterRoutesObserver(observer) }
            val hadRoutes = getNavigationRoutes().isNotEmpty()
            registerRoutesObserver(observer)
            setNavigationRoutes(emptyList())
            if (!hadRoutes) {
                unregisterRoutesObserver(observer)
                it.resume(null) {}
            }
        }
    }

suspend fun MapboxNavigation.setNavigationRoutesAndWaitForUpdate(routes: List<NavigationRoute>, timeout: Long = DEFAULT_MAX_TIME_TO_UPDATE_ROUTE) {
    if (routes.isEmpty()) {
        throw IllegalArgumentException(
            "For empty routes use `clearNavigationRoutesAndWaitForUpdate` instead"
        )
    }
    withTimeout(30000) {
        coroutineScope {
            launch {
                waitForNewRoute()
            }
            setNavigationRoutes(routes)
        }
    }
}

suspend fun MapboxNavigation.setNavigationRoutesAndAwaitError(
    routes: List<NavigationRoute>,
    legIndex: Int
) = withTimeout(DEFAULT_MAX_TIME_TO_UPDATE_ROUTE) {
    suspendCancellableCoroutine<Unit?> { continuation ->
        val callback = RoutesSetCallback {
            if (it.isError) {
                continuation.resume(null)
            } else {
                continuation.resumeWithException(
                    IllegalStateException("Expected error, but got success")
                )
            }
        }
        setNavigationRoutes(routes, legIndex, callback)
    }
}

suspend fun MapboxNavigation.setNavigationRoutesAndWaitForAlternativesUpdate(
    routes: List<NavigationRoute>,
    initialLegIndex: Int = 0,
) =
    withTimeout(DEFAULT_MAX_TIME_TO_UPDATE_ROUTE) {
        setNavigationRoutes(routes, initialLegIndex)
        waitForAlternativeRoute()
    }

suspend fun MapboxNavigation.waitForNewRoute() {
    waitForRoutesUpdate(RoutesExtra.ROUTES_UPDATE_REASON_NEW)
}

suspend fun MapboxNavigation.waitForAlternativeRoute() {
    waitForRoutesUpdate(RoutesExtra.ROUTES_UPDATE_REASON_ALTERNATIVE)
}

private suspend fun MapboxNavigation.waitForRoutesUpdate(
    @RoutesExtra.RoutesUpdateReason reason: String
) {
    routesUpdates()
        .filter { it.reason == reason }
        .first()
}

suspend fun MapboxNavigation.resetTripSessionAndWaitForResult() =
    suspendCancellableCoroutine<Unit> { cont ->
        resetTripSession { cont.resume(Unit) }
    }

inline fun <T> withLogOnTimeout(message: String, body: () -> T): T {
    try {
        return body()
    } catch (ce: TimeoutCancellationException) {
        Log.e("sdk-test", "timeout: $message")
        throw ce
    }
}
