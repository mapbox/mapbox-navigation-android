// VisibleForTests: this file is the test-facing entry point to SdkDispatchers' test hooks, so
// it is the one place outside test source sets allowed to call them.
@file:Suppress("ForbiddenImport", "VisibleForTests")
@file:OptIn(MapboxExperimental::class)

package com.mapbox.common.dispatchers

import com.mapbox.annotation.MapboxExperimental

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/**
 * Overrides [SdkDispatchers.Default] and [SdkDispatchers.IO] with [dispatcher] for the duration
 * of a test. Call [SdkDispatchers.resetTestDispatchers] in `@After` to restore the SDK's real
 * dispatchers, or use [SdkDispatchersTestRule] to handle all four dispatchers automatically.
 */
fun SdkDispatchers.setTestDispatchers(dispatcher: CoroutineDispatcher) =
    setTestDispatcher(dispatcher)

/**
 * Restores [SdkDispatchers.Default] and [SdkDispatchers.IO] to the SDK's real dispatchers after
 * a test override installed by [SdkDispatchers.setTestDispatchers].
 */
fun SdkDispatchers.resetTestDispatchers() = resetTestDispatcher()

/**
 * Overrides [SdkDispatchers.Main] (i.e. `Dispatchers.Main`) with [dispatcher] for the duration
 * of a test. Call [SdkDispatchers.resetTestMain] in `@After`, or use [SdkDispatchersTestRule]
 * to handle all four dispatchers automatically.
 */
@ExperimentalCoroutinesApi
fun SdkDispatchers.setTestMain(dispatcher: TestDispatcher) = Dispatchers.setMain(dispatcher)

/**
 * Restores [SdkDispatchers.Main] to the real main dispatcher after a test override installed by
 * [SdkDispatchers.setTestMain].
 */
@ExperimentalCoroutinesApi
fun SdkDispatchers.resetTestMain() = Dispatchers.resetMain()

/**
 * Overrides [SdkDispatchers.Mapbox] with [dispatcher] for the duration of a test, so code
 * reading [SdkDispatchers.Mapbox] doesn't resolve the real `mapboxThread` (which needs an
 * initialized app context). Code that reads `mapboxThread` or `mapboxThreadProvider` directly
 * doesn't see this override. Call [SdkDispatchers.resetTestMapbox] in `@After`, or use
 * [SdkDispatchersTestRule].
 */
fun SdkDispatchers.setTestMapbox(dispatcher: MainCoroutineDispatcher) =
    setTestMapboxDispatcher(dispatcher)

/**
 * Restores [SdkDispatchers.Mapbox] to the real Mapbox thread dispatcher after
 * [SdkDispatchers.setTestMapbox].
 */
fun SdkDispatchers.resetTestMapbox() = resetTestMapboxDispatcher()
