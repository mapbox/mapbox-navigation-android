package com.mapbox.navigation.ui.androidauto.navigation

import androidx.annotation.VisibleForTesting
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.TravelEstimate
import androidx.lifecycle.lifecycleScope
import com.mapbox.api.directions.v5.models.BannerInstructions
import com.mapbox.bindgen.Expected
import com.mapbox.maps.extension.androidauto.MapboxCarMapObserver
import com.mapbox.maps.extension.androidauto.MapboxCarMapSurface
import com.mapbox.navigation.base.trip.model.RouteProgress
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.lifecycle.MapboxNavigationApp
import com.mapbox.navigation.core.trip.session.BannerInstructionsObserver
import com.mapbox.navigation.core.trip.session.RouteProgressObserver
import com.mapbox.navigation.tripdata.maneuver.api.MapboxManeuverApi
import com.mapbox.navigation.tripdata.maneuver.model.Maneuver
import com.mapbox.navigation.tripdata.maneuver.model.ManeuverError
import com.mapbox.navigation.tripdata.shield.model.RouteShield
import com.mapbox.navigation.ui.androidauto.internal.extensions.mapboxNavigationForward
import com.mapbox.navigation.ui.androidauto.internal.logAndroidAuto
import com.mapbox.navigation.ui.maps.guidance.junction.api.MapboxJunctionApi
import com.mapbox.navigation.ui.maps.guidance.junction.model.JunctionValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * Provides the [NavigationTemplate.NavigationInfo] and [TravelEstimate] populated with Mapbox
 * navigation data. This can be used with a [Screen] that shows a [NavigationTemplate].
 *
 * @see [ActiveGuidanceScreen] for an example.
 */
class CarNavigationInfoProvider
@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
internal constructor(
    private val distanceFormatter: CarDistanceFormatter,
    private val services: CarNavigationInfoServices,
) : MapboxCarMapObserver {
    /**
     * Public constructor and the internal constructor is for unit testing.
     *
     * @param distanceFormatter formats the step and destination distances. Pass
     * [com.mapbox.navigation.ui.androidauto.MapboxCarContext.distanceFormatter] to format the same
     * way the SDK screens do, including a formatter set with
     * [com.mapbox.navigation.ui.androidauto.MapboxCarOptions.Customization.distanceFormatter].
     */
    constructor(
        distanceFormatter: CarDistanceFormatter,
    ) : this(distanceFormatter, CarNavigationInfoServices())

    private val mapUserStyleObserver = services.mapUserStyleObserver()
    private val routeProgressObserver = RouteProgressObserver(this::onRouteProgress)
    private val bannerInstructionsObserver =
        BannerInstructionsObserver(this::onNewBannerInstructions)
    private val navigationObserver = mapboxNavigationForward(this::onAttached, this::onDetached)
    private val _carNavigationInfo = MutableStateFlow(CarNavigationInfo())
    private var currentShields = emptyList<RouteShield>()
    private var latestRouteProgress: RouteProgress? = null
    private var latestManeuvers: Expected<ManeuverError, List<Maneuver>>? = null
    private var currentJunctionValue: JunctionValue? = null
    private var publishedDisplayKey: CarNavigationInfoDisplayKey? = null
    private var shouldShowLaneGuidance = true

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal var carContext: CarContext? = null

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal var navigationInfoMapper: CarNavigationInfoMapper? = null

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal var navigationEtaMapper: CarNavigationEtaMapper? = null

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal var maneuverApi: MapboxManeuverApi? = null

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal var junctionApi: MapboxJunctionApi? = null

    /**
     * Contains data that helps populate the [NavigationTemplate] with navigation data.
     */
    val carNavigationInfo: StateFlow<CarNavigationInfo> = _carNavigationInfo.asStateFlow()

    /**
     * When you have a [NavigationTemplate.Builder], you can set the navigation info and travel
     * estimate
     */
    fun setNavigationInfo(builder: NavigationTemplate.Builder): NavigationTemplate.Builder {
        with(carNavigationInfo.value) {
            navigationInfo?.let {
                builder.setNavigationInfo(it)
            }
            destinationTravelEstimate?.let {
                builder.setDestinationTravelEstimate(it)
            }
        }
        return builder
    }

    /**
     * Shows or hides lane guidance in [carNavigationInfo] until it is set again.
     * Lanes are shown by default. Call it on the main thread.
     */
    fun setLaneGuidanceVisible(visible: Boolean) {
        if (shouldShowLaneGuidance == visible) return
        shouldShowLaneGuidance = visible
        val maneuvers = latestManeuvers ?: return
        val routeProgress = latestRouteProgress ?: return
        updateNavigationInfo(maneuvers, routeProgress)
    }

    /**
     * Helper function to allow you to hook up the provider to a screen. The screen will be
     * invalidated when the data changes, and you can populate the [NavigationTemplate] with
     * the navigation info inside [Screen.onGetTemplate].
     */
    fun invalidateOnChange(screen: Screen) = apply {
        carNavigationInfo.drop(1).onEach {
            screen.invalidate()
        }.launchIn(screen.lifecycleScope)
    }

    /**
     * MapboxCarMapSurface is attached
     */
    override fun onAttached(mapboxCarMapSurface: MapboxCarMapSurface) {
        this.carContext = mapboxCarMapSurface.carContext
        mapUserStyleObserver.onAttached(mapboxCarMapSurface)
        MapboxNavigationApp.registerObserver(navigationObserver)
        logAndroidAuto("CarRouteProgressObserver onAttached")
    }

    /**
     * MapboxCarMapSurface is detached
     */
    override fun onDetached(mapboxCarMapSurface: MapboxCarMapSurface) {
        mapUserStyleObserver.onDetached(mapboxCarMapSurface)
        MapboxNavigationApp.unregisterObserver(navigationObserver)
        this.carContext = null
        logAndroidAuto("CarRouteProgressObserver onDetached")
    }

    private fun onAttached(mapboxNavigation: MapboxNavigation) {
        val carContext = carContext!!
        maneuverApi = services.maneuverApi(mapboxNavigation)
        junctionApi = services.junctionApi()
        navigationEtaMapper = services.carNavigationEtaMapper(carContext, distanceFormatter)
        navigationInfoMapper = services.carNavigationInfoMapper(
            carContext,
            mapboxNavigation,
            distanceFormatter,
        )
        mapboxNavigation.registerRouteProgressObserver(routeProgressObserver)
        mapboxNavigation.registerBannerInstructionsObserver(bannerInstructionsObserver)
    }

    private fun onDetached(mapboxNavigation: MapboxNavigation) {
        maneuverApi!!.cancel()
        junctionApi!!.cancelAll()
        mapboxNavigation.unregisterRouteProgressObserver(routeProgressObserver)
        mapboxNavigation.unregisterBannerInstructionsObserver(bannerInstructionsObserver)
        maneuverApi = null
        junctionApi = null
        currentJunctionValue = null
        currentShields = emptyList()
        latestRouteProgress = null
        latestManeuvers = null
        navigationEtaMapper = null
        navigationInfoMapper = null
        publishedDisplayKey = null
        _carNavigationInfo.value = CarNavigationInfo()
    }

    private fun onRouteProgress(routeProgress: RouteProgress) {
        val expectedManeuvers = maneuverApi?.getManeuvers(routeProgress) ?: return
        latestRouteProgress = routeProgress
        latestManeuvers = expectedManeuvers
        updateNavigationInfo(expectedManeuvers, routeProgress)

        expectedManeuvers.onValue { maneuvers ->
            maneuverApi?.getRoadShields(
                // Empty ids mean the style has no Mapbox user and style ids to load designed
                // shields from; the shield API skips them only when they are null.
                mapUserStyleObserver.userId.ifEmpty { null },
                mapUserStyleObserver.styleId.ifEmpty { null },
                maneuvers,
            ) { shieldResult ->
                val newShields = shieldResult.mapNotNull { it.value?.shield }
                // Shields can arrive after newer route progress, or after detaching. Render the
                // latest progress so a late callback never brings back an older distance, ETA or
                // maneuver. Shields of an older request can still replace newer ones until the
                // next route progress requests them again.
                val latestProgress = latestRouteProgress ?: return@getRoadShields
                val latestExpectedManeuvers = latestManeuvers ?: return@getRoadShields
                if (currentShields != newShields) {
                    currentShields = newShields
                    updateNavigationInfo(latestExpectedManeuvers, latestProgress)
                }
            }
        }
    }

    private fun onNewBannerInstructions(bannerInstructions: BannerInstructions) {
        junctionApi?.generateJunction(bannerInstructions) {
            currentJunctionValue = it.value
        }
    }

    // Route progress arrives about once a second, but the host shows rounded distances and
    // times. Publishing only when something the host shows changes avoids invalidating the
    // screen, and sending a new template, on every route progress.
    private fun updateNavigationInfo(
        maneuvers: Expected<ManeuverError, List<Maneuver>>,
        routeProgress: RouteProgress,
    ) {
        val junctionValue = currentJunctionValue
        val navigationInfo = navigationInfoMapper
            ?.mapNavigationInfo(maneuvers, currentShields, routeProgress, junctionValue, shouldShowLaneGuidance)
        val travelEstimate = navigationEtaMapper?.getDestinationTravelEstimate(routeProgress)
        val displayKey = CarNavigationInfoDisplayKey.create(
            maneuver = maneuvers.value?.firstOrNull(),
            shields = currentShields,
            junctionValue = junctionValue,
            shouldShowLaneGuidance = shouldShowLaneGuidance,
            routeProgress = routeProgress,
            navigationInfo = navigationInfo,
            travelEstimate = travelEstimate,
        )
        if (displayKey == publishedDisplayKey) return
        publishedDisplayKey = displayKey
        _carNavigationInfo.value = CarNavigationInfo(
            navigationInfo = navigationInfo,
            destinationTravelEstimate = travelEstimate,
        )
    }
}
