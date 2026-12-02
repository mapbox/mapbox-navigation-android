package com.mapbox.navigation.ui.maps

import com.mapbox.maps.MapView
import com.mapbox.maps.MapboxMap
import com.mapbox.maps.plugin.animation.CameraAnimationsPlugin
import com.mapbox.maps.plugin.animation.camera
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.testing.LoggingFrontendTestRule
import com.mapbox.navigation.ui.maps.camera.NavigationCamera
import com.mapbox.navigation.ui.maps.camera.data.MapboxNavigationViewportDataSource
import com.mapbox.navigation.ui.maps.internal.ui.NavigationCameraComponent
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
class NavigationCameraComponentInstallerTest {

    @get:Rule
    val loggerRule = LoggingFrontendTestRule()

    private val mapboxMap = mockk<MapboxMap>(relaxed = true)
    private val mapView = mockk<MapView>(relaxed = true)
    private val viewportDataSource = mockk<MapboxNavigationViewportDataSource>(relaxed = true)

    @Before
    fun setUp() {
        mockkStatic("com.mapbox.maps.plugin.animation.CameraAnimationsUtils")
        every { mapView.mapboxMap } returns mapboxMap
        every { mapView.camera } returns mockk<CameraAnimationsPlugin>(relaxed = true)
    }

    @After
    fun tearDown() {
        unmockkStatic("com.mapbox.maps.plugin.animation.CameraAnimationsUtils")
    }

    @Test
    fun `component owns the camera it creates`() {
        val component = NavigationCameraComponent.create(mapView, viewportDataSource)

        assertTrue(component.releaseNavigationCameraOnDetach)
        assertSame(viewportDataSource, component.viewportDataSource)
    }

    @Test
    fun `component owns only a data source it creates`() {
        val passedIn = NavigationCameraComponent.create(mapView, viewportDataSource)
        val created = NavigationCameraComponent.create(mapView)

        assertFalse(passedIn.releaseViewportDataSourceOnDetach)
        assertTrue(created.releaseViewportDataSourceOnDetach)
    }

    @Test
    fun `component does not own a camera passed in by the integrator`() {
        val userCamera = mockk<NavigationCamera>(relaxed = true)
        val component = NavigationCameraComponent.create(mapView, viewportDataSource, userCamera)

        assertFalse(component.releaseNavigationCameraOnDetach)
        assertSame(userCamera, component.navigationCamera)
    }

    @Test
    fun `each installation creates its own camera on a shared data source`() {
        val first = NavigationCameraComponent.create(mapView, viewportDataSource)
        val second = NavigationCameraComponent.create(mapView, viewportDataSource)

        assertNotSame(first.navigationCamera, second.navigationCamera)
        assertTrue(
            first.releaseNavigationCameraOnDetach && second.releaseNavigationCameraOnDetach,
        )
    }
}
