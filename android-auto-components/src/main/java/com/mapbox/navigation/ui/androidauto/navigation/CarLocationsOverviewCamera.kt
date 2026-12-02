package com.mapbox.navigation.ui.androidauto.navigation

import android.graphics.Rect
import androidx.annotation.UiThread
import com.mapbox.common.location.Location
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.extension.androidauto.MapboxCarMapObserver
import com.mapbox.maps.extension.androidauto.MapboxCarMapSurface
import com.mapbox.maps.plugin.animation.camera
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.lifecycle.MapboxNavigationApp
import com.mapbox.navigation.core.lifecycle.MapboxNavigationObserver
import com.mapbox.navigation.core.trip.session.LocationMatcherResult
import com.mapbox.navigation.core.trip.session.LocationObserver
import com.mapbox.navigation.ui.androidauto.internal.RendererUtils.dpToPx
import com.mapbox.navigation.ui.androidauto.internal.logAndroidAuto
import com.mapbox.navigation.ui.maps.camera.NavigationCamera
import com.mapbox.navigation.ui.maps.camera.data.MapboxNavigationViewportDataSource
import com.mapbox.navigation.ui.maps.camera.transition.NavigationCameraTransitionOptions

class CarLocationsOverviewCamera(
    private val initialCameraOptions: CameraOptions = CameraOptions.Builder()
        .zoom(DEFAULT_INITIAL_ZOOM)
        .build(),
) : MapboxCarMapObserver {

    internal var mapboxCarMapSurface: MapboxCarMapSurface? = null
        private set
    internal lateinit var navigationCamera: NavigationCamera
        private set
    internal lateinit var viewportDataSource: MapboxNavigationViewportDataSource
        private set
    internal var isLocationInitialized = false
        private set
    private var overviewPaddingPx = 0

    // The points to frame. Kept while detached, so a call before the map is attached is applied
    // when it is.
    private var pointsToFrame: List<Point> = emptyList()

    private val locationObserver = object : LocationObserver {

        override fun onNewRawLocation(rawLocation: Location) {
            // no-op
        }

        override fun onNewLocationMatcherResult(locationMatcherResult: LocationMatcherResult) {
            // Initialize the camera at the current location. The next location will
            // transition into the overview mode.
            viewportDataSource.onLocationChanged(locationMatcherResult.enhancedLocation)
            viewportDataSource.evaluate()
            if (!isLocationInitialized) {
                isLocationInitialized = true
                val instantTransition = NavigationCameraTransitionOptions.Builder()
                    .maxDuration(0)
                    .build()

                navigationCamera.requestNavigationCameraToOverview(
                    stateTransitionOptions = instantTransition,
                )
            }
        }
    }

    private val navigationObserver = object : MapboxNavigationObserver {
        override fun onAttached(mapboxNavigation: MapboxNavigation) {
            mapboxNavigation.registerLocationObserver(locationObserver)
        }

        override fun onDetached(mapboxNavigation: MapboxNavigation) {
            mapboxNavigation.unregisterLocationObserver(locationObserver)
        }
    }

    override fun onAttached(mapboxCarMapSurface: MapboxCarMapSurface) {
        super.onAttached(mapboxCarMapSurface)
        this.mapboxCarMapSurface = mapboxCarMapSurface
        overviewPaddingPx = mapboxCarMapSurface.carContext.dpToPx(OVERVIEW_PADDING_DP)
        logAndroidAuto("LocationsOverviewCamera loaded $mapboxCarMapSurface")

        val mapboxMap = mapboxCarMapSurface.mapSurface.getMapboxMap().also {
            it.setCamera(initialCameraOptions)
        }
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxCarMapSurface.mapSurface.getMapboxMap(),
        )
        navigationCamera = NavigationCamera(
            mapboxMap,
            mapboxCarMapSurface.mapSurface.camera,
            viewportDataSource,
        )

        MapboxNavigationApp.registerObserver(navigationObserver)
        framePoints()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect, edgeInsets: EdgeInsets) {
        super.onVisibleAreaChanged(visibleArea, edgeInsets)
        logAndroidAuto("LocationsOverviewCamera visibleAreaChanged $visibleArea $edgeInsets")

        viewportDataSource.overviewPadding = EdgeInsets(
            edgeInsets.top + overviewPaddingPx,
            edgeInsets.left + overviewPaddingPx,
            edgeInsets.bottom + overviewPaddingPx,
            edgeInsets.right + overviewPaddingPx,
        )

        viewportDataSource.evaluate()
    }

    override fun onDetached(mapboxCarMapSurface: MapboxCarMapSurface) {
        super.onDetached(mapboxCarMapSurface)
        logAndroidAuto("LocationsOverviewCamera detached $mapboxCarMapSurface")

        MapboxNavigationApp.unregisterObserver(navigationObserver)
        // The map surface outlives this camera when a screen unregisters it, so release what the
        // camera and its data source registered on the map. Guarded: a detach can arrive without
        // a preceding attach.
        if (this::navigationCamera.isInitialized) navigationCamera.onDestroy()
        if (this::viewportDataSource.isInitialized) viewportDataSource.onDestroy()
        this.mapboxCarMapSurface = null
        isLocationInitialized = false
    }

    /**
     * Frames [points] in the overview. A call before the map is attached is applied once it is.
     */
    @UiThread
    fun updateWithLocations(points: List<Point>) {
        if (points.isNotEmpty()) {
            logAndroidAuto("LocationsOverviewCamera updateWithLocations")
            pointsToFrame = points
            framePoints()
        }
    }

    private fun framePoints() {
        if (mapboxCarMapSurface == null || pointsToFrame.isEmpty()) return
        viewportDataSource.additionalPointsToFrameForOverview(pointsToFrame)
        viewportDataSource.clearRouteData()
        viewportDataSource.evaluate()
    }

    private companion object {
        private const val OVERVIEW_PADDING_DP = 15
        const val DEFAULT_INITIAL_ZOOM = 15.0
    }
}
