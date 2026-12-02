package com.mapbox.navigation.ui.androidauto.navigation

import android.graphics.Rect
import androidx.annotation.UiThread
import androidx.annotation.VisibleForTesting
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.ScreenCoordinate
import com.mapbox.maps.dsl.cameraOptions
import com.mapbox.maps.extension.androidauto.DefaultMapboxCarMapGestureHandler
import com.mapbox.maps.extension.androidauto.MapboxCarMap
import com.mapbox.maps.extension.androidauto.MapboxCarMapObserver
import com.mapbox.maps.extension.androidauto.MapboxCarMapSurface
import com.mapbox.maps.plugin.animation.camera
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.lifecycle.MapboxNavigationApp
import com.mapbox.navigation.core.lifecycle.MapboxNavigationObserver
import com.mapbox.navigation.core.trip.session.LocationMatcherResult
import com.mapbox.navigation.core.trip.session.LocationObserver
import com.mapbox.navigation.core.trip.session.RouteProgressObserver
import com.mapbox.navigation.ui.androidauto.internal.RendererUtils.dpToPx
import com.mapbox.navigation.ui.androidauto.internal.logAndroidAuto
import com.mapbox.navigation.ui.androidauto.routes.CarRoutesProvider
import com.mapbox.navigation.ui.androidauto.routes.NavigationCarRoutesProvider
import com.mapbox.navigation.ui.maps.camera.NavigationCamera
import com.mapbox.navigation.ui.maps.camera.data.MapboxNavigationViewportDataSource
import com.mapbox.navigation.ui.maps.camera.transition.NavigationCameraTransitionOptions
import com.mapbox.navigation.ui.maps.internal.camera.FollowingFramingModeHolder
import com.mapbox.navigation.ui.maps.internal.camera.InternalRouteOverviewOptions
import com.mapbox.navigation.ui.maps.internal.camera.MapboxNavigationViewportDataSourceFactory
import com.mapbox.navigation.ui.maps.internal.camera.OverviewMode
import com.mapbox.navigation.ui.maps.internal.camera.PointsOverviewViewportDataSource
import com.mapbox.navigation.ui.maps.internal.camera.RouteOverviewViewportDataSource
import com.mapbox.navigation.ui.maps.internal.camera.requestNavigationCameraToPointsOverview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.properties.Delegates

private const val DEFAULT_INITIAL_ZOOM = 15.0

/**
 * Integrates the Android Auto [MapboxCarMapSurface] with the [NavigationCamera].
 *
 * @param initialCarCameraMode defines the initial [CarCameraMode]
 * @param alternativeCarCameraMode is an optional toggle [CarCameraMode]
 * @param carRoutesProvider provides routes that can adjust the camera view port
 * @param initialCameraOptions set camera options when the camera is attached
 */
@UiThread
class CarNavigationCamera(
    private val initialCarCameraMode: CarCameraMode,
    private val alternativeCarCameraMode: CarCameraMode?,
    private val carRoutesProvider: CarRoutesProvider = NavigationCarRoutesProvider(),
    private val initialCameraOptions: CameraOptions? = CameraOptions.Builder()
        .zoom(DEFAULT_INITIAL_ZOOM)
        .build(),
) : MapboxCarMapObserver {

    private var mapboxCarMapSurface: MapboxCarMapSurface? = null
    private lateinit var navigationCamera: NavigationCamera
    private lateinit var pointsOverviewDataSource: PointsOverviewViewportDataSource

    @VisibleForTesting
    internal lateinit var viewportDataSource: MapboxNavigationViewportDataSource
        private set

    private var overviewPaddingPx by Delegates.notNull<Int>()
    private var placesOverviewPaddingPx by Delegates.notNull<Int>()
    private var followingPaddingPx by Delegates.notNull<Int>()
    private lateinit var coroutineScope: CoroutineScope

    private val _nextCameraMode = MutableStateFlow(alternativeCarCameraMode)

    /**
     * Allow you to observe what the next camera mode will be. The navigation camera lets you
     * toggle between the [initialCarCameraMode] and [alternativeCarCameraMode].
     *
     * For example, if your initial camera mode is [CarCameraMode.FOLLOWING] and the alternative
     * camera mode is [CarCameraMode.OVERVIEW]; if the current mode is overview, the
     * [nextCameraMode] is following.
     */
    val nextCameraMode: StateFlow<CarCameraMode?> = _nextCameraMode

    private var isLocationInitialized = false
    private var requestedCameraMode: CarCameraMode? = null
    private var primaryRouteId: String? = null
    private var overviewPoints = emptyList<Point>()
    private var modeBeforePlacesOverview: CarCameraMode? = null
    private var isPlacesZoomOverrideEnabled = false

    // Kept outside the viewport data source, which is only created on attach, so the setting can
    // be changed before the map surface is attached. It is reset on detach: attaching again
    // resets the camera zoom, so automatic zoom must be back on to leave that zoom level.
    private val zoomUpdatesAllowedMutable = MutableStateFlow(true)

    /**
     * Observes [followingZoomUpdatesAllowed], so the map action strip can refresh when automatic
     * zoom is turned back on, for example after the map surface is re-attached.
     */
    internal val zoomUpdatesAllowedFlow: StateFlow<Boolean> = zoomUpdatesAllowedMutable

    /**
     * True while a map surface is attached, so camera actions such as zoom have an effect.
     */
    internal val isMapSurfaceAttached: Boolean
        get() = mapboxCarMapSurface != null

    private val locationObserver = object : LocationObserver {

        override fun onNewRawLocation(rawLocation: com.mapbox.common.location.Location) {
            // no-op
        }

        override fun onNewLocationMatcherResult(locationMatcherResult: LocationMatcherResult) {
            // Initialize the camera at the current location. The next location will
            // transition into the following or overview mode.
            viewportDataSource.onLocationChanged(locationMatcherResult.enhancedLocation)
            viewportDataSource.evaluate()
            if (!isLocationInitialized) {
                isLocationInitialized = true
                val instantTransition = NavigationCameraTransitionOptions.Builder()
                    .maxDuration(0)
                    .build()
                when (requestedCameraMode ?: initialCarCameraMode) {
                    CarCameraMode.IDLE -> navigationCamera.requestNavigationCameraToIdle()
                    CarCameraMode.FOLLOWING -> navigationCamera.requestNavigationCameraToFollowing(
                        stateTransitionOptions = instantTransition,
                    )

                    CarCameraMode.OVERVIEW -> if (overviewPoints.isNotEmpty()) {
                        navigationCamera.requestNavigationCameraToPointsOverview(
                            stateTransitionOptions = instantTransition,
                        )
                    } else {
                        navigationCamera.requestNavigationCameraToOverview(
                            stateTransitionOptions = instantTransition,
                        )
                    }
                }
            }
        }
    }

    private val routeProgressObserver = RouteProgressObserver { routeProgress ->
        if (primaryRouteId != routeProgress.navigationRoute.id) return@RouteProgressObserver
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.evaluate()
    }

    private val navigationObserver = object : MapboxNavigationObserver {
        override fun onAttached(mapboxNavigation: MapboxNavigation) {
            mapboxNavigation.registerLocationObserver(locationObserver)
            mapboxNavigation.registerRouteProgressObserver(routeProgressObserver)
        }

        override fun onDetached(mapboxNavigation: MapboxNavigation) {
            mapboxNavigation.unregisterLocationObserver(locationObserver)
            mapboxNavigation.unregisterRouteProgressObserver(routeProgressObserver)
        }
    }

    /**
     * Connect the gesture handler to the map with [MapboxCarMap.setGestureHandler].
     */
    val gestureHandler = object : DefaultMapboxCarMapGestureHandler() {
        override fun onScroll(
            mapboxCarMapSurface: MapboxCarMapSurface,
            visibleCenter: ScreenCoordinate,
            distanceX: Float,
            distanceY: Float,
        ) {
            updateCameraMode(CarCameraMode.IDLE)
            super.onScroll(mapboxCarMapSurface, visibleCenter, distanceX, distanceY)
        }

        override fun onScale(
            mapboxCarMapSurface: MapboxCarMapSurface,
            focusX: Float,
            focusY: Float,
            scaleFactor: Float,
        ) {
            updateCameraMode(CarCameraMode.IDLE)
            val fromZoom = mapboxCarMapSurface.mapSurface.getMapboxMap().cameraState.zoom
            val toZoom = fromZoom - (1.0 - scaleFactor.toDouble())
            val outOfBounds = toZoom.coerceIn(MIN_ZOOM_OUT, MAX_ZOOM_IN) != toZoom
            if (!outOfBounds) {
                super.onScale(mapboxCarMapSurface, focusX, focusY, scaleFactor)
            }
        }
    }

    override fun onAttached(mapboxCarMapSurface: MapboxCarMapSurface) {
        super.onAttached(mapboxCarMapSurface)
        coroutineScope = MainScope()
        this.mapboxCarMapSurface = mapboxCarMapSurface
        this.followingPaddingPx = mapboxCarMapSurface.carContext.dpToPx(
            FOLLOWING_OVERVIEW_PADDING_DP,
        )
        this.overviewPaddingPx = mapboxCarMapSurface.carContext.dpToPx(OVERVIEW_PADDING_DP)
        this.placesOverviewPaddingPx = mapboxCarMapSurface.carContext.dpToPx(
            PLACES_OVERVIEW_PADDING_DP,
        )
        logAndroidAuto("CarNavigationCamera loaded $mapboxCarMapSurface")

        val mapboxMap = mapboxCarMapSurface.mapSurface.getMapboxMap()
        initialCameraOptions?.let { mapboxMap.setCamera(it) }
        pointsOverviewDataSource = PointsOverviewViewportDataSource(mapboxMap).apply {
            additionalPointsToFrame(overviewPoints)
        }
        viewportDataSource = MapboxNavigationViewportDataSourceFactory.create(
            mapboxMap,
            FollowingFramingModeHolder(),
            RouteOverviewViewportDataSource(
                mapboxMap,
                InternalRouteOverviewOptions(
                    overviewMode = OverviewMode.ACTIVE_LEG,
                    overviewAlternatives = false,
                ),
            ),
            pointsOverviewDataSource,
        )
        applyZoomUpdatesAllowed()
        navigationCamera = NavigationCamera(
            mapboxMap,
            mapboxCarMapSurface.mapSurface.camera,
            viewportDataSource,
        )

        MapboxNavigationApp.registerObserver(navigationObserver)

        coroutineScope.launch {
            carRoutesProvider.navigationRoutes.collect { routes ->
                primaryRouteId = routes.firstOrNull()?.id
                if (routes.isEmpty()) {
                    viewportDataSource.clearRouteData()
                } else {
                    viewportDataSource.onRouteChanged(routes.first())
                }
                viewportDataSource.evaluate()
            }
        }
        if (overviewPoints.isNotEmpty()) {
            viewportDataSource.evaluate()
            updateCameraMode(CarCameraMode.OVERVIEW)
        }
    }

    override fun onVisibleAreaChanged(visibleArea: Rect, edgeInsets: EdgeInsets) {
        super.onVisibleAreaChanged(visibleArea, edgeInsets)
        logAndroidAuto("CarNavigationCamera visibleAreaChanged $visibleArea $edgeInsets")

        viewportDataSource.overviewPadding = EdgeInsets(
            edgeInsets.top + overviewPaddingPx,
            edgeInsets.left + overviewPaddingPx,
            edgeInsets.bottom + overviewPaddingPx,
            edgeInsets.right + overviewPaddingPx,
        )
        pointsOverviewDataSource.padding = EdgeInsets(
            edgeInsets.top + placesOverviewPaddingPx,
            edgeInsets.left + placesOverviewPaddingPx,
            edgeInsets.bottom + placesOverviewPaddingPx,
            edgeInsets.right + placesOverviewPaddingPx,
        )

        val visibleHeight = visibleArea.bottom - visibleArea.top
        viewportDataSource.followingPadding = EdgeInsets(
            edgeInsets.top + followingPaddingPx,
            edgeInsets.left + followingPaddingPx,
            edgeInsets.bottom + visibleHeight * BOTTOM_FOLLOWING_FRACTION,
            edgeInsets.right + followingPaddingPx,
        )

        viewportDataSource.evaluate()
    }

    fun updateCameraMode(carCameraMode: CarCameraMode) {
        requestedCameraMode = carCameraMode
        _nextCameraMode.value = if (carCameraMode != initialCarCameraMode) {
            initialCarCameraMode
        } else {
            alternativeCarCameraMode
        }
        if (mapboxCarMapSurface == null || !this::navigationCamera.isInitialized) return
        when (carCameraMode) {
            CarCameraMode.IDLE -> navigationCamera.requestNavigationCameraToIdle()
            CarCameraMode.FOLLOWING -> navigationCamera.requestNavigationCameraToFollowing()
            CarCameraMode.OVERVIEW -> if (overviewPoints.isNotEmpty()) {
                navigationCamera.requestNavigationCameraToPointsOverview()
            } else {
                navigationCamera.requestNavigationCameraToOverview()
            }
        }
    }

    internal fun updateOverviewPoints(points: List<Point>) {
        if (overviewPoints == points) return
        if (overviewPoints.isEmpty() && points.isNotEmpty()) {
            modeBeforePlacesOverview = requestedCameraMode ?: initialCarCameraMode
            isPlacesZoomOverrideEnabled = true
        } else if (points.isEmpty()) {
            isPlacesZoomOverrideEnabled = false
        }
        overviewPoints = points
        if (mapboxCarMapSurface != null) {
            pointsOverviewDataSource.additionalPointsToFrame(points)
            applyZoomUpdatesAllowed()
            viewportDataSource.evaluate()
        }
        if (points.isNotEmpty()) {
            updateCameraMode(CarCameraMode.OVERVIEW)
        } else {
            modeBeforePlacesOverview?.let(::updateCameraMode)
            modeBeforePlacesOverview = null
        }
    }

    /**
     * Function dedicated to zoom in map action buttons.
     */
    fun zoomInAction() = scaleEaseBy(ZOOM_ACTION_DELTA)

    /**
     * Function dedicated to zoom in map action buttons.
     */
    fun zoomOutAction() = scaleEaseBy(-ZOOM_ACTION_DELTA)

    /**
     * If true the camera may recalculate and update the zoom level. If false
     * the feature is disabled.
     */
    fun zoomUpdatesAllowed(allowed: Boolean) {
        isPlacesZoomOverrideEnabled = false
        zoomUpdatesAllowedMutable.value = allowed
        applyZoomUpdatesAllowed()
    }

    /**
     * Indicates whether the following camera is configured to recalculate and update the zoom level.
     */
    fun followingZoomUpdatesAllowed(): Boolean = zoomUpdatesAllowedMutable.value

    private fun applyZoomUpdatesAllowed() {
        if (!this::viewportDataSource.isInitialized) return
        val allowed = zoomUpdatesAllowedMutable.value
        viewportDataSource.options.followingFrameOptions.zoomUpdatesAllowed = allowed
        viewportDataSource.options.overviewFrameOptions.zoomUpdatesAllowed = allowed
        pointsOverviewDataSource.options.zoomUpdatesAllowed =
            allowed || isPlacesZoomOverrideEnabled
    }

    private fun scaleEaseBy(delta: Double) {
        val mapSurface = mapboxCarMapSurface?.mapSurface
        val fromZoom = mapSurface?.getMapboxMap()?.cameraState?.zoom ?: return
        val toZoom = (fromZoom + delta).coerceIn(MIN_ZOOM_OUT, MAX_ZOOM_IN)
        mapSurface.camera.easeTo(cameraOptions { zoom(toZoom) })
    }

    override fun onDetached(mapboxCarMapSurface: MapboxCarMapSurface) {
        logAndroidAuto("CarNavigationCamera detached $mapboxCarMapSurface")
        this.mapboxCarMapSurface = null
        MapboxNavigationApp.unregisterObserver(navigationObserver)
        // The map surface outlives this camera when a screen unregisters it, so release what the
        // camera and its data source registered on the map. Guarded: a detach can arrive without
        // a preceding attach.
        if (this::navigationCamera.isInitialized) navigationCamera.onDestroy()
        if (this::viewportDataSource.isInitialized) viewportDataSource.onDestroy()
        isLocationInitialized = false
        primaryRouteId = null
        zoomUpdatesAllowedMutable.value = true
        if (this::coroutineScope.isInitialized) coroutineScope.cancel()
    }

    private companion object {
        /**
         * While following the location puck, inset the bottom by 1/3 of the screen.
         */
        private const val BOTTOM_FOLLOWING_FRACTION = 1.0 / 3.0

        /**
         * The following state will go into a zero-pitch state which requires padding for the left
         * top and right edges.
         */
        private const val FOLLOWING_OVERVIEW_PADDING_DP = 5

        /**
         * While overviewing a route, add padding to the viewport.
         */
        private const val OVERVIEW_PADDING_DP = 5
        private const val PLACES_OVERVIEW_PADDING_DP = 15

        /**
         * When zooming the camera by a delta, this is an estimated min-zoom.
         */
        private const val MIN_ZOOM_OUT = 6.0

        /**
         * When zooming the camera by a delta, this is an estimated max-zoom.
         */
        private const val MAX_ZOOM_IN = 20.0

        /**
         * Simple zoom delta to associate with the zoom action buttons.
         */
        private const val ZOOM_ACTION_DELTA = 0.5
    }
}
