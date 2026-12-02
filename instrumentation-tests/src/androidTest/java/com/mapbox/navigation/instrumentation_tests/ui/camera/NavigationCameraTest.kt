package com.mapbox.navigation.instrumentation_tests.ui.camera

import android.animation.ValueAnimator
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.mapbox.common.location.Location
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.CameraState
import com.mapbox.maps.plugin.animation.camera
import com.mapbox.navigation.instrumentation_tests.ui.SimpleMapViewNavigationTest
import com.mapbox.navigation.testing.ui.utils.coroutines.sdkTest
import com.mapbox.navigation.testing.ui.utils.executeShellCommandBlocking
import com.mapbox.navigation.ui.maps.camera.NavigationCamera
import com.mapbox.navigation.ui.maps.camera.data.MapboxNavigationViewportDataSource
import com.mapbox.navigation.ui.maps.camera.state.NavigationCameraState
import com.mapbox.navigation.ui.maps.camera.transition.NavigationCameraTransitionOptions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.min

class NavigationCameraTest : SimpleMapViewNavigationTest() {

    /**
     * https://github.com/mapbox/mapbox-navigation-android/issues/4453
     * https://github.com/mapbox/mapbox-navigation-android/pull/4575
     * https://cs.android.com/android/_/android/platform/frameworks/base/+/3dbaae1ef4f221b3626810f4ba19eec068dd6304
     *
     * Checks for an issue where Android Animators where running into a cancellation loop
     * on some API levels (definitely 21-24, maybe later) and caused stack overflow.
     */
    @Test
    fun navigation_camera_mode_changes_completes() = sdkTest {
        withSimpleMapViewNavigation { mapboxNavigation ->
            addNavigationCamera(mapboxNavigation)

            navigationCamera.requestNavigationCameraToFollowing()
            navigationCamera.requestNavigationCameraToOverview()
            navigationCamera.requestNavigationCameraToFollowing()
        }
    }

    /**
     * A camera that is asked to follow before the viewport data source has computed its first
     * frame must not fly towards the placeholders of that frame: that zooms the map out and back
     * in once the first frame arrives.
     */
    @Test
    fun following_requested_before_the_first_frame_does_not_zoom_out() = sdkTest {
        val mapboxMap = activity.mapboxMap
        val position = Point.fromLngLat(53.8949337, 27.5558128)
        mapboxMap.setCamera(
            CameraOptions.Builder()
                .center(position)
                .zoom(START_ZOOM)
                .bearing(0.0)
                .pitch(0.0)
                .build(),
        )
        val viewportDataSource = MapboxNavigationViewportDataSource(mapboxMap)
        val camera = NavigationCamera(mapboxMap, activity.binding.mapView.camera, viewportDataSource)
        var lowestZoom = mapboxMap.cameraState.zoom
        val subscription = mapboxMap.subscribeCameraChanged {
            lowestZoom = min(lowestZoom, mapboxMap.cameraState.zoom)
        }

        // the position is known, but evaluate() has not computed the first frame yet
        viewportDataSource.onLocationChanged(
            Location.Builder()
                .longitude(position.longitude())
                .latitude(position.latitude())
                .build(),
        )
        camera.requestNavigationCameraToFollowing()
        delay(UNEVALUATED_WAIT_MS)
        viewportDataSource.evaluate()
        delay(EVALUATED_WAIT_MS)
        subscription.cancel()

        assertTrue(
            "the zoom dropped to $lowestZoom from $START_ZOOM",
            lowestZoom >= START_ZOOM - ZOOM_TOLERANCE,
        )
    }

    /**
     * Nothing is known about where to go: the camera must stay where the map is.
     */
    @Test
    fun following_requested_with_nothing_known_does_not_move_the_camera() = sdkTest {
        val mapboxMap = activity.mapboxMap
        mapboxMap.setCamera(
            CameraOptions.Builder()
                .center(Point.fromLngLat(0.0, 0.0))
                .zoom(NOTHING_KNOWN_ZOOM)
                .bearing(0.0)
                .pitch(0.0)
                .build(),
        )
        val viewportDataSource = MapboxNavigationViewportDataSource(mapboxMap)
        val camera = NavigationCamera(mapboxMap, activity.binding.mapView.camera, viewportDataSource)
        val before = mapboxMap.cameraState

        camera.requestNavigationCameraToFollowing()
        delay(UNEVALUATED_WAIT_MS)

        val after = mapboxMap.cameraState
        assertEquals(before.zoom, after.zoom, ZOOM_TOLERANCE)
        assertEquals(before.center.longitude(), after.center.longitude(), CENTER_TOLERANCE)
        assertEquals(before.center.latitude(), after.center.latitude(), CENTER_TOLERANCE)
    }

    /**
     * The center that the app overrides is where the camera goes before the first frame is
     * computed, without zooming out on the way.
     */
    @Test
    fun following_requested_before_the_first_frame_goes_to_the_overridden_center() = sdkTest {
        val mapboxMap = activity.mapboxMap
        val start = Point.fromLngLat(53.8949337, 27.5558128)
        val overriddenCenter = Point.fromLngLat(53.8959337, 27.5568128)
        mapboxMap.setCamera(
            CameraOptions.Builder()
                .center(start)
                .zoom(START_ZOOM)
                .bearing(0.0)
                .pitch(0.0)
                .build(),
        )
        val viewportDataSource = MapboxNavigationViewportDataSource(mapboxMap)
        val camera = NavigationCamera(mapboxMap, activity.binding.mapView.camera, viewportDataSource)
        var lowestZoom = mapboxMap.cameraState.zoom
        val subscription = mapboxMap.subscribeCameraChanged {
            lowestZoom = min(lowestZoom, mapboxMap.cameraState.zoom)
        }

        viewportDataSource.followingCenterPropertyOverride(overriddenCenter)
        camera.requestNavigationCameraToFollowing()
        delay(UNEVALUATED_WAIT_MS)
        subscription.cancel()

        val center = mapboxMap.cameraState.center
        assertEquals(overriddenCenter.longitude(), center.longitude(), CENTER_TOLERANCE)
        assertEquals(overriddenCenter.latitude(), center.latitude(), CENTER_TOLERANCE)
        assertTrue(
            "the zoom dropped to $lowestZoom from $START_ZOOM",
            lowestZoom >= START_ZOOM - ZOOM_TOLERANCE,
        )
    }

    /**
     * An overview that has no points to frame has nowhere to move the camera to.
     */
    @Test
    fun overview_requested_before_the_first_frame_does_not_move_the_camera() = sdkTest {
        val mapboxMap = activity.mapboxMap
        mapboxMap.setCamera(
            CameraOptions.Builder()
                .center(Point.fromLngLat(0.0, 0.0))
                .zoom(NOTHING_KNOWN_ZOOM)
                .bearing(0.0)
                .pitch(0.0)
                .build(),
        )
        val viewportDataSource = MapboxNavigationViewportDataSource(mapboxMap)
        val camera = NavigationCamera(mapboxMap, activity.binding.mapView.camera, viewportDataSource)
        val before = mapboxMap.cameraState

        camera.requestNavigationCameraToOverview()
        delay(UNEVALUATED_WAIT_MS)

        val after = mapboxMap.cameraState
        assertEquals(before.zoom, after.zoom, ZOOM_TOLERANCE)
        assertEquals(before.center.longitude(), after.center.longitude(), CENTER_TOLERANCE)
        assertEquals(before.center.latitude(), after.center.latitude(), CENTER_TOLERANCE)
    }

    /**
     * Destroying the camera in the middle of a transition stops the map where it is: the camera
     * goes idle and the transition is reported as cancelled, instead of carrying on to its target
     * on a map that may already belong to a new camera.
     *
     * The camera is destroyed on the first map frame of the transition, not after a fixed delay:
     * on a slow device a fixed delay can outlast the whole transition. After that, any camera
     * change that moves the map fails the test, for as long as the transition would have run.
     * Animators are switched on for the test: test devices often run with them off, and then the
     * transition ends on its first frame.
     */
    @Test
    fun destroying_the_camera_during_a_transition_stops_the_map() = sdkTest {
        val mapboxMap = activity.mapboxMap
        mapboxMap.setCamera(cameraAt(TRANSITION_START))
        val viewportDataSource = MapboxNavigationViewportDataSource(mapboxMap)
        val camera = NavigationCamera(mapboxMap, activity.binding.mapView.camera, viewportDataSource)
        viewportDataSource.followingCenterPropertyOverride(TRANSITION_TARGET)
        viewportDataSource.followingZoomPropertyOverride(TARGET_ZOOM)
        viewportDataSource.evaluate()
        val endResults = mutableListOf<Boolean>()
        val cameraAtDestroy = CompletableDeferred<CameraState>()
        val movedAfterDestroy = CompletableDeferred<CameraState>()
        var stop: CameraState? = null
        val subscription = mapboxMap.subscribeCameraChanged {
            val state = mapboxMap.cameraState
            val stoppedAt = stop
            if (stoppedAt != null) {
                if (state.movedFrom(stoppedAt)) movedAfterDestroy.complete(state)
            } else if (camera.state == NavigationCameraState.TRANSITION_TO_FOLLOWING) {
                camera.onDestroy()
                stop = mapboxMap.cameraState
                cameraAtDestroy.complete(mapboxMap.cameraState)
            }
        }

        val moved = try {
            withAnimatorsEnabled {
                camera.requestNavigationCameraToFollowing(
                    stateTransitionOptions = LONG_TRANSITION,
                    transitionEndListener = { isCanceled -> endResults.add(isCanceled) },
                )
                withTimeout(LONG_TRANSITION_MS) { cameraAtDestroy.await() }
                withTimeoutOrNull(LONG_TRANSITION_MS) { movedAfterDestroy.await() }
            }
        } finally {
            subscription.cancel()
        }

        assertNull("the map moved from $stop to $moved after onDestroy()", moved)
        assertEquals(NavigationCameraState.IDLE, camera.state)
        assertEquals(listOf(true), endResults)
        viewportDataSource.onDestroy()
    }

    /**
     * A destroyed camera never moves the map again: a later transition request only reports
     * that it was cancelled. Any camera change that moves the map fails the test, for as long as
     * a transition would have run.
     */
    @Test
    fun a_destroyed_camera_does_not_move_the_map() = sdkTest {
        val mapboxMap = activity.mapboxMap
        mapboxMap.setCamera(cameraAt(TRANSITION_START))
        val viewportDataSource = MapboxNavigationViewportDataSource(mapboxMap)
        val camera = NavigationCamera(mapboxMap, activity.binding.mapView.camera, viewportDataSource)
        viewportDataSource.followingCenterPropertyOverride(TRANSITION_TARGET)
        viewportDataSource.followingZoomPropertyOverride(TARGET_ZOOM)
        viewportDataSource.evaluate()
        val endResults = mutableListOf<Boolean>()
        val start = mapboxMap.cameraState
        val movedAfterDestroy = CompletableDeferred<CameraState>()
        val subscription = mapboxMap.subscribeCameraChanged {
            val state = mapboxMap.cameraState
            if (state.movedFrom(start)) movedAfterDestroy.complete(state)
        }

        val moved = try {
            camera.onDestroy()
            camera.requestNavigationCameraToFollowing(
                stateTransitionOptions = LONG_TRANSITION,
                transitionEndListener = { isCanceled -> endResults.add(isCanceled) },
            )
            withTimeoutOrNull(LONG_TRANSITION_MS) { movedAfterDestroy.await() }
        } finally {
            subscription.cancel()
        }

        assertNull("the map moved from $start to $moved after onDestroy()", moved)
        assertEquals(NavigationCameraState.IDLE, camera.state)
        assertEquals(listOf(true), endResults)
        viewportDataSource.onDestroy()
    }

    /**
     * Runs [block] with animators at normal speed and restores the previous setting afterwards.
     * With animators off, a camera transition ends on its first frame.
     */
    private suspend fun <T> withAnimatorsEnabled(block: suspend () -> T): T {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val previous = String(
            uiAutomation.executeShellCommandBlocking("settings get global $ANIMATOR_SCALE"),
        ).trim()
        uiAutomation.executeShellCommandBlocking("settings put global $ANIMATOR_SCALE 1")
        return try {
            // the app process gets the new setting asynchronously
            withTimeout(ANIMATOR_SCALE_TIMEOUT_MS) {
                while (!ValueAnimator.areAnimatorsEnabled()) delay(ANIMATOR_SCALE_CHECK_MS)
            }
            block()
        } finally {
            val restore = if (previous.isEmpty() || previous == "null") {
                "delete global $ANIMATOR_SCALE"
            } else {
                "put global $ANIMATOR_SCALE $previous"
            }
            uiAutomation.executeShellCommandBlocking("settings $restore")
        }
    }

    private fun CameraState.movedFrom(other: CameraState): Boolean =
        abs(center.longitude() - other.center.longitude()) > CENTER_TOLERANCE ||
            abs(center.latitude() - other.center.latitude()) > CENTER_TOLERANCE ||
            abs(zoom - other.zoom) > ZOOM_TOLERANCE

    private fun cameraAt(center: Point): CameraOptions = CameraOptions.Builder()
        .center(center)
        .zoom(START_ZOOM)
        .bearing(0.0)
        .pitch(0.0)
        .build()

    private companion object {
        const val START_ZOOM = 15.0
        const val TARGET_ZOOM = 17.0
        const val NOTHING_KNOWN_ZOOM = 5.0
        const val ZOOM_TOLERANCE = 0.05
        const val CENTER_TOLERANCE = 1e-6
        const val UNEVALUATED_WAIT_MS = 600L
        const val EVALUATED_WAIT_MS = 2_000L
        const val LONG_TRANSITION_MS = 3_000L
        const val ANIMATOR_SCALE = "animator_duration_scale"
        const val ANIMATOR_SCALE_TIMEOUT_MS = 5_000L
        const val ANIMATOR_SCALE_CHECK_MS = 50L
        val TRANSITION_START: Point = Point.fromLngLat(53.8949337, 27.5558128)
        val TRANSITION_TARGET: Point = Point.fromLngLat(53.9449337, 27.5958128)
        val LONG_TRANSITION: NavigationCameraTransitionOptions =
            NavigationCameraTransitionOptions.Builder().maxDuration(LONG_TRANSITION_MS).build()
    }
}
