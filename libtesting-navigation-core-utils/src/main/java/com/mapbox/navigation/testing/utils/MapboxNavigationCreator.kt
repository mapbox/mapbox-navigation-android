@file:OptIn(ExperimentalMapboxNavigationAPI::class)

package com.mapbox.navigation.testing.utils

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.mapbox.bindgen.Value
import com.mapbox.common.TileStore
import com.mapbox.navigation.base.ExperimentalMapboxNavigationAPI
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.base.options.DeviceProfile
import com.mapbox.navigation.base.options.DeviceType
import com.mapbox.navigation.base.options.DomainTilesOptions
import com.mapbox.navigation.base.options.LocationOptions
import com.mapbox.navigation.base.options.NavigationOptions
import com.mapbox.navigation.base.options.RerouteDisabled
import com.mapbox.navigation.base.options.RerouteOptions
import com.mapbox.navigation.base.options.RerouteStrategyForMapMatchedRoutes
import com.mapbox.navigation.base.options.RoutingTilesOptions
import com.mapbox.navigation.base.route.RouteAlternativesOptions
import com.mapbox.navigation.base.route.RouteRefreshOptions
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.MapboxNavigationProvider
import com.mapbox.navigation.testing.utils.history.MapboxHistoryTestRule
import com.mapbox.navigation.testing.utils.offline.clearTileStore
import com.mapbox.navigation.testing.ui.BaseCoreNoCleanUpTest
import com.mapbox.navigation.testing.ui.utils.coroutines.stopRecording
import java.net.URI

@OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
suspend inline fun BaseCoreNoCleanUpTest.withMapboxNavigation(
    useRealTiles: Boolean = false,
    tileStore: TileStore? = null,
    tilesVersion: String? = null,
    hdTilesVersion: String? = null,
    deviceType: DeviceType = DeviceType.HANDHELD,
    historyRecorderRule: MapboxHistoryTestRule? = null, // TODO: copy features to new infra
    customConfig: String? = null,
    routeRefreshOptions: RouteRefreshOptions? = null,
    rerouteStrategyForMapMatchedRoutes: RerouteStrategyForMapMatchedRoutes = RerouteDisabled,
    locationOptions: LocationOptions? = mockLocationUpdatesRule.locationOptions,
    navigatorPredictionMillis: Long? = null,
    avoidManeuverSeconds: Int? = null,
    deprecatedAlternativesAvoidManeuverSeconds: Int? = null,
    block: (navigation: MapboxNavigation) -> Unit,
) {
    if (!useRealTiles && tileStore == null && tilesVersion == null) {
        context.clearTileStore()
    }
    val navigation = MapboxNavigationProvider.create(
        NavigationOptions.Builder(
            InstrumentationRegistry.getInstrumentation().targetContext
        ).apply {
            if (locationOptions != null) {
                locationOptions(locationOptions)
            }
            val routingTilesOptions = RoutingTilesOptions.Builder()
                .apply {
                    if (!useRealTiles) {
                        tilesBaseUri(URI(mockWebServerRule.baseUrl))
                    }
                    if (tilesVersion != null) {
                        tilesVersion(tilesVersion)
                    }
                    if (hdTilesVersion != null) {
                        hdTilesOptions(
                            DomainTilesOptions.defaultHdTilesOptionsBuilder()
                                .apply {
                                    if (!useRealTiles) {
                                        tilesBaseUri(URI(mockWebServerRule.baseUrl))
                                    }
                                    tilesVersion(hdTilesVersion)
                                }
                                .build(),
                        )
                    }
                }
                .tileStore(tileStore)
                .build()
            routingTilesOptions(routingTilesOptions)
            customConfig?.let {
                deviceProfile(
                    DeviceProfile.Builder()
                        .customConfig(customConfig)
                        .deviceType(deviceType)
                        .build()
                )
            }
            rerouteOptions(
                RerouteOptions.Builder()
                    .rerouteStrategyForMapMatchedRoutes(rerouteStrategyForMapMatchedRoutes)
                    .apply { avoidManeuverSeconds?.let { avoidManeuverSeconds(it) } }
                    .build()
            )
            deprecatedAlternativesAvoidManeuverSeconds?.let { seconds ->
                @Suppress("DEPRECATION")
                routeAlternativesOptions(
                    RouteAlternativesOptions.Builder().avoidManeuverSeconds(seconds).build()
                )
            }
            if (routeRefreshOptions != null) {
                routeRefreshOptions(routeRefreshOptions)
            }
            if (navigatorPredictionMillis != null) {
                navigatorPredictionMillis(navigatorPredictionMillis)
            }
        }
            .build()
    )
    historyRecorderRule?.historyRecorder = navigation.historyRecorder
    navigation.historyRecorder.startRecording()
    try {
        block(navigation)
    } finally {
        val path = navigation.historyRecorder.stopRecording()
        Log.i("Test history file", "history file recorder: $path")
        MapboxNavigationProvider.destroy()
    }
}

fun createTileStore(): TileStore {
    return TileStore.create()
}

/**
 * Creates a [TileStore] whose tile download retry backoff is shrunk, so that tests relying on
 * real navigation tiles don't time out while waiting for a retry.
 *
 * On CI there is a chance that tiles won't be downloaded because of a couple of unlucky
 * transient network errors, for example while re-downloading online tiles after an offline
 * window. Retries are delayed exponentially, so with the production backoff a single wait can
 * eat a whole test timeout even though the SDK is still retrying correctly in the background.
 * Shrinking the backoff timer lets more retry attempts land inside the test timeout window.
 */
fun createTileStoreWithFastRetryBackoff(): TileStore {
    return TileStore.create().apply {
        setOption("backoff-timer-scale", Value(0.1))
        setOption("backoff-timer-base", Value(1.5))
    }
}
