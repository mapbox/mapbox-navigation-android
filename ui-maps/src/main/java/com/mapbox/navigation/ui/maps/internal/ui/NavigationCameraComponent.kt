package com.mapbox.navigation.ui.maps.internal.ui

import androidx.annotation.RestrictTo
import com.mapbox.maps.MapView
import com.mapbox.maps.plugin.animation.camera
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.internal.extensions.flowLocationMatcherResult
import com.mapbox.navigation.core.internal.extensions.flowRouteProgress
import com.mapbox.navigation.ui.base.lifecycle.UIComponent
import com.mapbox.navigation.ui.maps.camera.NavigationCamera
import com.mapbox.navigation.ui.maps.camera.data.MapboxNavigationViewportDataSource
import kotlinx.coroutines.flow.map

/**
 * Drives [navigationCamera] by feeding location and route progress into [viewportDataSource].
 *
 * A camera or data source that the component creates itself is released on detach and set up
 * again on the next attach: the camera stops listening to the data source, so a data source that
 * outlives the component doesn't keep the camera and its map alive, and the data source is
 * destroyed and later resumed. A camera or data source passed in is left untouched: its owner
 * releases it, and it may be shared.
 *
 * Use [create]; the constructor is for tests that inject both objects.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
class NavigationCameraComponent internal constructor(
    val viewportDataSource: MapboxNavigationViewportDataSource,
    val navigationCamera: NavigationCamera,
    internal val releaseNavigationCameraOnDetach: Boolean,
    internal val releaseViewportDataSourceOnDetach: Boolean,
) : UIComponent() {

    override fun onAttached(mapboxNavigation: MapboxNavigation) {
        super.onAttached(mapboxNavigation)
        if (releaseViewportDataSourceOnDetach) {
            // onDetached destroys the data source; a re-attached component must undo that. No-op
            // on the first attach.
            viewportDataSource.resume()
        }
        if (releaseNavigationCameraOnDetach) {
            navigationCamera.attachToViewportDataSource()
        }

        mapboxNavigation.flowRouteProgress(tag = "NavigationCameraComponent").observe {
            viewportDataSource.onRouteProgressChanged(it)
            viewportDataSource.evaluate()
        }

        mapboxNavigation.flowLocationMatcherResult(tag = "NavigationCameraComponent")
            .map { it.enhancedLocation }.observe {
                viewportDataSource.onLocationChanged(it)
                viewportDataSource.evaluate()
            }
    }

    override fun onDetached(mapboxNavigation: MapboxNavigation) {
        super.onDetached(mapboxNavigation)
        if (releaseNavigationCameraOnDetach) {
            navigationCamera.detachFromViewportDataSource()
        }
        if (releaseViewportDataSourceOnDetach) {
            viewportDataSource.onDestroy()
        }
    }

    companion object {

        /**
         * Creates a component that drives the camera of [mapView].
         *
         * @param mapView the map the camera drives
         * @param viewportDataSource the data source to feed, or null to create one on [mapView]
         * @param navigationCamera the camera to drive, or null to create one on [mapView] that
         * listens to the data source
         */
        fun create(
            mapView: MapView,
            viewportDataSource: MapboxNavigationViewportDataSource? = null,
            navigationCamera: NavigationCamera? = null,
        ): NavigationCameraComponent {
            val dataSource =
                viewportDataSource ?: MapboxNavigationViewportDataSource(mapView.mapboxMap)
            val camera = navigationCamera ?: NavigationCamera(
                mapboxMap = mapView.mapboxMap,
                cameraPlugin = mapView.camera,
                viewportDataSource = dataSource,
            )
            return NavigationCameraComponent(
                viewportDataSource = dataSource,
                navigationCamera = camera,
                releaseNavigationCameraOnDetach = navigationCamera == null,
                releaseViewportDataSourceOnDetach = viewportDataSource == null,
            )
        }
    }
}
