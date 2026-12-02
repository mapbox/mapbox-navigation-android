package com.mapbox.navigation.ui.maps.camera.data

import com.mapbox.annotation.MapboxDelicateApi
import com.mapbox.api.directions.v5.models.DirectionsRoute
import com.mapbox.common.Cancelable
import com.mapbox.common.location.Location
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.CameraState
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.MapboxMap
import com.mapbox.maps.ScreenBox
import com.mapbox.maps.ScreenCoordinate
import com.mapbox.maps.Size
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.base.internal.route.routeOptions
import com.mapbox.navigation.base.internal.utils.isSameRoute
import com.mapbox.navigation.base.route.NavigationRoute
import com.mapbox.navigation.base.trip.model.RouteLegProgress
import com.mapbox.navigation.base.trip.model.RouteProgress
import com.mapbox.navigation.base.trip.model.RouteStepProgress
import com.mapbox.navigation.testing.LoggingFrontendTestRule
import com.mapbox.navigation.ui.maps.camera.data.MapboxFollowingCameraFramingStrategy.getPointsToFrameAfterCurrentManeuver
import com.mapbox.navigation.ui.maps.camera.data.MapboxFollowingCameraFramingStrategy.getPointsToFrameOnCurrentStep
import com.mapbox.navigation.ui.maps.camera.data.MapboxNavigationViewportDataSource.Companion.BEARING_NORTH
import com.mapbox.navigation.ui.maps.camera.data.MapboxNavigationViewportDataSource.Companion.EMPTY_EDGE_INSETS
import com.mapbox.navigation.ui.maps.camera.data.MapboxNavigationViewportDataSource.Companion.NULL_ISLAND_POINT
import com.mapbox.navigation.ui.maps.camera.data.MapboxNavigationViewportDataSource.Companion.ZERO_PITCH
import com.mapbox.navigation.ui.maps.camera.data.ViewportDataSourceProcessor.getMapAnchoredPaddingFromUserPadding
import com.mapbox.navigation.ui.maps.camera.data.ViewportDataSourceProcessor.getRemainingPointsOnRoute
import com.mapbox.navigation.ui.maps.camera.data.ViewportDataSourceProcessor.getScreenBoxForFraming
import com.mapbox.navigation.ui.maps.camera.data.ViewportDataSourceProcessor.getSmootherBearingForMap
import com.mapbox.navigation.ui.maps.camera.data.ViewportDataSourceProcessor.isFramingManeuver
import com.mapbox.navigation.ui.maps.camera.data.ViewportDataSourceProcessor.processRouteForPostManeuverFramingGeometry
import com.mapbox.navigation.ui.maps.camera.data.ViewportDataSourceProcessor.processRouteIntersections
import com.mapbox.navigation.ui.maps.camera.data.ViewportDataSourceProcessor.processRoutePoints
import com.mapbox.navigation.ui.maps.camera.data.debugger.MapboxNavigationViewportDataSourceDebugger
import com.mapbox.navigation.ui.maps.internal.camera.FollowingFramingModeHolder
import com.mapbox.navigation.ui.maps.internal.camera.OverviewMode
import com.mapbox.navigation.ui.maps.internal.camera.PointsOverviewViewportDataSource
import com.mapbox.navigation.ui.maps.internal.camera.RouteOverviewViewportDataSource
import com.mapbox.navigation.utils.internal.toPoint
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class MapboxNavigationViewportDataSourceTest {

    @get:Rule
    val loggerRule = LoggingFrontendTestRule()

    private val mapboxMap: MapboxMap = mockk(relaxed = true)
    private val followingFrameModeHolder = mockk<FollowingFramingModeHolder>(relaxed = true)
    private val emptyCameraState = CameraState(
        NULL_ISLAND_POINT,
        EMPTY_EDGE_INSETS,
        0.0,
        BEARING_NORTH,
        ZERO_PITCH,
    )
    private val mapSize = Size(1000f, 1000f)
    private val singlePixelEdgeInsets = EdgeInsets(1.0, 2.0, 3.0, 4.0)
    private val followingScreenBox = ScreenBox(
        ScreenCoordinate(1.0, 2.0),
        ScreenCoordinate(3.0, 4.0),
    )
    private val smoothedBearing = 333.0

    private val route: DirectionsRoute = mockk(relaxed = true) {
        every { routeIndex() } returns "0"
        every { routeOptions() } returns mockk()
    }

    private val navigationRoute: NavigationRoute = mockk(relaxed = true) {
        every { id } returns "first_response#0"
        every { routeOptions } returns route.routeOptions()!!
        every { directionsRoute } returns route
    }
    private val navigationRoute2: NavigationRoute = mockk(relaxed = true) {
        every { id } returns "first_response#1"
    }
    private val otherResponseNavigationRoute: NavigationRoute = mockk(relaxed = true) {
        every { id } returns "second_response#0"
        every { routeOptions } returns route.routeOptions()!!
        every { directionsRoute } returns route
    }

    private val routeProgress: RouteProgress = mockk()
    private val completeRoutePoints: List<List<List<Point>>> =
        // legs
        listOf(
            // steps
            listOf(
                // points
                listOf(Point.fromLngLat(1.0, 2.0)),
                listOf(Point.fromLngLat(3.0, 4.0)),
                listOf(Point.fromLngLat(5.0, 6.0)),
            ),
            listOf(
                // points
                listOf(Point.fromLngLat(7.0, 8.0)),
                listOf(Point.fromLngLat(9.0, 10.0)),
            ),
        )
    private val completeRoutePointsFlat: List<Point> = completeRoutePoints.flatten().flatten()
    private val averageIntersectionDistancesOnRoute: List<List<Double>> =
        // legs
        listOf(
            // steps
            listOf(1.0, 2.0, 3.0),
            listOf(4.0, 5.0),
        )

    private val postManeuverFramingPoints: List<List<List<Point>>> =
        // legs
        listOf(
            // steps
            listOf(
                // points
                listOf(Point.fromLngLat(11.0, 12.0)),
                listOf(Point.fromLngLat(13.0, 14.0)),
                listOf(Point.fromLngLat(15.0, 16.0)),
            ),
            listOf(
                // points
                listOf(Point.fromLngLat(17.0, 18.0)),
                listOf(Point.fromLngLat(19.0, 20.0)),
            ),
        )
    private val pointsToFrameOnCurrentStep: List<Point> = listOf(
        Point.fromLngLat(30.0, 31.0),
        Point.fromLngLat(32.0, 33.0),
    )
    private val pointsToFrameAfterCurrentStep: List<Point> = listOf(
        Point.fromLngLat(40.0, 41.0),
        Point.fromLngLat(42.0, 43.0),
    )
    private val remainingPointsOnRoute: List<Point> = listOf(
        Point.fromLngLat(50.0, 51.0),
        Point.fromLngLat(52.0, 53.0),
    )

    private lateinit var viewportDataSource: MapboxNavigationViewportDataSource

    @Before
    fun setup() {
        every { mapboxMap.cameraState } returns emptyCameraState
        every { mapboxMap.getSize() } returns mapSize
        val actionSlot = slot<() -> Unit>()
        every {
            mapboxMap.whenSizeReady(
                capture(actionSlot),
            )
        } answers {
            actionSlot.captured()
            mockk<Cancelable>(relaxed = true)
        }

        viewportDataSource = MapboxNavigationViewportDataSource(mapboxMap)
        // the overview frames the active leg by default, the tests expect the entire route
        setOverviewMode(OverviewMode.ENTIRE_ROUTE)
        every { routeProgress.navigationRoute } returns navigationRoute

        mockkObject(ViewportDataSourceProcessor)
        mockkObject(MapboxFollowingCameraFramingStrategy)
        every {
            getMapAnchoredPaddingFromUserPadding(mapSize, any(), any())
        } returns singlePixelEdgeInsets
        every {
            getScreenBoxForFraming(mapSize, any(), any(), any())
        } returns followingScreenBox
        every {
            getSmootherBearingForMap(
                viewportDataSource.options.followingFrameOptions.bearingSmoothing.enabled,
                viewportDataSource.options.followingFrameOptions.bearingSmoothing
                    .maxBearingAngleDiff,
                any(),
                any(),
                any(),
            )
        } returns smoothedBearing
        every { processRoutePoints(route) } returns completeRoutePoints
        every {
            processRouteIntersections(
                viewportDataSource.options.followingFrameOptions.intersectionDensityCalculation
                    .enabled,
                viewportDataSource.options.followingFrameOptions.intersectionDensityCalculation
                    .minimumDistanceBetweenIntersections,
                route,
                completeRoutePoints,
            )
        } returns averageIntersectionDistancesOnRoute
        every {
            processRouteForPostManeuverFramingGeometry(
                viewportDataSource.options.followingFrameOptions.frameGeometryAfterManeuver.enabled,
                viewportDataSource.options.followingFrameOptions.frameGeometryAfterManeuver
                    .distanceToCoalesceCompoundManeuvers,
                viewportDataSource.options.followingFrameOptions.frameGeometryAfterManeuver
                    .distanceToFrameAfterManeuver,
                route,
                completeRoutePoints,
            )
        } returns postManeuverFramingPoints
        every {
            isFramingManeuver(
                any(),
                any(),
            )
        } returns false
        every {
            getPointsToFrameOnCurrentStep(
                any(),
                viewportDataSource.options.followingFrameOptions,
                averageIntersectionDistancesOnRoute,
            )
        } returns pointsToFrameOnCurrentStep
        every {
            getPointsToFrameAfterCurrentManeuver(
                any(),
                viewportDataSource.options.followingFrameOptions,
                postManeuverFramingPoints,
            )
        } returns pointsToFrameAfterCurrentStep
        every {
            getRemainingPointsOnRoute(
                completeRoutePoints,
                any(),
                any(),
                any(),
                any(),
            )
        } returns remainingPointsOnRoute
    }

    @Test
    fun publicConstructorUsesSameOverviewFrameOptionsForDataSourceAndOverview() {
        viewportDataSource = MapboxNavigationViewportDataSource(mapboxMap)

        assertTrue(
            viewportDataSource.options.overviewFrameOptions ===
                viewportDataSource.routeOverviewViewportDataSource.options,
        )
    }

    @Test
    fun internalConstructorUsesSameOverviewFrameOptionsForDataSourceAndOverview() {
        val overviewFrameOptions = mockk<OverviewFrameOptions>(relaxed = true)
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(
            relaxed = true,
        ) {
            every { this@mockk.options } returns overviewFrameOptions
        }
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        assertTrue(viewportDataSource.options.overviewFrameOptions === overviewFrameOptions)
        assertTrue(
            viewportDataSource.routeOverviewViewportDataSource === routeOverviewViewportDataSource,
        )
    }

    @Test
    fun sanity() {
        assertNotNull(viewportDataSource)
    }

    // region mocked RouteOverviewViewportDataSource
    @OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
    @Test
    fun settingDebuggerSetsItToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val debugger = mockk<MapboxNavigationViewportDataSourceDebugger>(relaxed = true)
        viewportDataSource.debugger = debugger

        verify { routeOverviewViewportDataSource.debugger = debugger }
    }

    @Test
    fun settingOverviewPaddingSetsItToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val padding = EdgeInsets(1.0, 2.0, 3.0, 4.0)
        viewportDataSource.overviewPadding = padding

        verify { routeOverviewViewportDataSource.padding = padding }
    }

    @Test
    fun initialOverviewViewportDataIsTakenFromOverviewDataSource() {
        val overviewOptions = CameraOptions.Builder().zoom(1.0).build()
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(
            relaxed = true,
        ) {
            every { cameraOptions } returns overviewOptions
        }
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        assertEquals(overviewOptions, viewportDataSource.getViewportData().cameraForOverview)
    }

    @Test
    fun evaluateUsesOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        clearMocks(routeOverviewViewportDataSource)

        val overviewOptions = CameraOptions.Builder().zoom(1.0).build()
        every { routeOverviewViewportDataSource.cameraOptions } returns overviewOptions

        viewportDataSource.evaluate()

        verifyOrder {
            routeOverviewViewportDataSource.evaluate()
            routeOverviewViewportDataSource.cameraOptions
        }

        assertEquals(overviewOptions, viewportDataSource.getViewportData().cameraForOverview)
    }

    @Test
    fun evaluateUsesPointsOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        val pointsOverviewViewportDataSource =
            mockk<PointsOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
            pointsOverviewViewportDataSource,
        )

        clearMocks(pointsOverviewViewportDataSource)

        val pointsOverviewOptions = CameraOptions.Builder().zoom(1.0).build()
        every { pointsOverviewViewportDataSource.cameraOptions } returns pointsOverviewOptions

        viewportDataSource.evaluate()

        verifyOrder {
            pointsOverviewViewportDataSource.evaluate()
            pointsOverviewViewportDataSource.cameraOptions
        }

        assertEquals(
            pointsOverviewOptions,
            viewportDataSource.getViewportData().cameraForPointsOverview,
        )
    }

    /**
     * Regression: a points-overview-only change (route and following frames unchanged, i.e. the
     * vehicle is standing still) used to be swallowed by the standstill check, so the camera kept
     * transitioning to a stale points frame.
     */
    @Test
    fun pointsOverviewOnlyChangeIsPublishedToObservers() {
        val routeOverviewOptions = CameraOptions.Builder()
            .center(Point.fromLngLat(1.0, 2.0))
            .zoom(10.0)
            .bearing(0.0)
            .pitch(0.0)
            .build()
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(
            relaxed = true,
        ) {
            every { cameraOptions } returns routeOverviewOptions
        }
        val pointsOverviewViewportDataSource =
            mockk<PointsOverviewViewportDataSource>(relaxed = true) {
                every { cameraOptions } returns routeOverviewOptions
            }
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
            pointsOverviewViewportDataSource,
        )
        // settle the following frame so that only the points frame changes below
        viewportDataSource.evaluate()

        val observedData = mutableListOf<ViewportData>()
        viewportDataSource.registerUpdateObserver { observedData.add(it) }
        observedData.clear()

        val newPointsOverviewOptions = CameraOptions.Builder()
            .center(Point.fromLngLat(30.0, 40.0))
            .zoom(12.0)
            .bearing(0.0)
            .pitch(0.0)
            .build()
        every { pointsOverviewViewportDataSource.cameraOptions } returns newPointsOverviewOptions

        viewportDataSource.evaluate()

        assertEquals(
            newPointsOverviewOptions,
            viewportDataSource.getViewportData().cameraForPointsOverview,
        )
        assertEquals(1, observedData.size)
        assertEquals(newPointsOverviewOptions, observedData.first().cameraForPointsOverview)
    }

    @OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
    @Test
    fun debuggerIsPassedToPointsOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        val pointsOverviewViewportDataSource =
            mockk<PointsOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
            pointsOverviewViewportDataSource,
        )
        val debugger = mockk<MapboxNavigationViewportDataSourceDebugger>(relaxed = true)

        viewportDataSource.debugger = debugger

        verify { pointsOverviewViewportDataSource.debugger = debugger }
    }

    @Test
    fun onRouteProgressChangedIsNotPassedToOverviewDataSourceIfNoRouteIsSet() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val legProgress = mockk<RouteLegProgress> {
            every { currentStepProgress } returns mockk()
        }
        every { routeProgress.currentLegProgress } returns legProgress

        viewportDataSource.onRouteProgressChanged(routeProgress)

        verify(exactly = 0) {
            routeOverviewViewportDataSource.onRouteProgressChanged(any())
        }
    }

    @Test
    fun onRouteProgressChangedIsNotPassedToOverviewDataSourceIfDifferentRouteIsSet() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val legProgress = mockk<RouteLegProgress> {
            every { currentStepProgress } returns mockk()
        }
        every { routeProgress.currentLegProgress } returns legProgress

        viewportDataSource.onRouteChanged(navigationRoute)
        clearMocks(routeOverviewViewportDataSource)

        every { routeProgress.navigationRoute } returns otherResponseNavigationRoute
        viewportDataSource.onRouteProgressChanged(routeProgress)

        verify(exactly = 0) {
            routeOverviewViewportDataSource.onRouteProgressChanged(any())
        }
    }

    @Test
    fun onRouteProgressChangedIsNotPassedToOverviewDataSourceIfStepProgressIsNull() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val legProgress = mockk<RouteLegProgress> {
            every { currentStepProgress } returns null
        }
        every { routeProgress.currentLegProgress } returns legProgress

        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)

        verify(exactly = 0) {
            routeOverviewViewportDataSource.onRouteProgressChanged(any())
        }
    }

    @Test
    fun onRouteProgressChangedIsPassedToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )
        viewportDataSource.options.followingFrameOptions.framingStrategy = mockk(relaxed = true) {
            every {
                getPointsToFrameOnCurrentStep(routeProgress, any(), any())
            } returns pointsToFrameOnCurrentStep
        }

        val legProgress = mockk<RouteLegProgress> {
            every { currentStepProgress } returns mockk()
        }
        every { routeProgress.currentLegProgress } returns legProgress

        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)

        verify {
            routeOverviewViewportDataSource.onRouteProgressChanged(
                routeProgress,
            )
        }
    }

    @Test
    fun onLocationChangedIsPassedToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val location = createLocation(1.0, 2.0)
        viewportDataSource.onLocationChanged(location)

        verify { routeOverviewViewportDataSource.onLocationChanged(location) }
    }

    @Test
    fun clearRouteDataClearsOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        viewportDataSource.clearRouteData()

        verify { routeOverviewViewportDataSource.clearRouteData() }
    }

    @Test
    fun onRouteChangedIsPassedToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        viewportDataSource.onRouteChanged(navigationRoute)

        verify { routeOverviewViewportDataSource.onRoutesChanged(listOf(navigationRoute)) }
    }

    @Test
    fun onRoutesChangedArePassedToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val routes = listOf(navigationRoute, navigationRoute2)
        viewportDataSource.onRoutesChanged(routes)

        verify { routeOverviewViewportDataSource.onRoutesChanged(routes) }
    }

    @Test
    fun onRouteChangedIsNotPassedToOverviewDataSourceIfSame() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        viewportDataSource.onRouteChanged(navigationRoute)

        clearMocks(routeOverviewViewportDataSource)

        viewportDataSource.onRouteChanged(navigationRoute)

        verify(exactly = 0) { routeOverviewViewportDataSource.onRoutesChanged(any()) }
    }

    @Test
    fun onRoutesChangedAreNotPassedToOverviewDataSourceIfSame() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val routes = listOf(navigationRoute, navigationRoute2)
        viewportDataSource.onRoutesChanged(routes)

        clearMocks(routeOverviewViewportDataSource)

        viewportDataSource.onRoutesChanged(routes)

        verify(exactly = 0) { routeOverviewViewportDataSource.onRoutesChanged(any()) }
    }

    @Test
    fun onlyAlternativesChangedReappliesProgressToOverview() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )
        viewportDataSource.options.followingFrameOptions.framingStrategy = mockk(relaxed = true)
        every { routeProgress.currentLegProgress } returns mockk {
            every { currentStepProgress } returns mockk()
        }
        viewportDataSource.onRoutesChanged(listOf(navigationRoute, navigationRoute2))
        viewportDataSource.onRouteProgressChanged(routeProgress)
        clearMocks(routeOverviewViewportDataSource)

        viewportDataSource.onRoutesChanged(listOf(navigationRoute))

        // the overview frames the remainder of the route right away, not the complete route
        verifyOrder {
            routeOverviewViewportDataSource.onRoutesChanged(listOf(navigationRoute))
            routeOverviewViewportDataSource.onRouteProgressChanged(routeProgress)
        }
        verify(exactly = 0) {
            routeOverviewViewportDataSource.clearRouteData()
            routeOverviewViewportDataSource.clearProgressData()
        }
    }

    @Test
    fun newPrimaryRouteWithSameGeometryRebuildsFollowingData() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )
        every { route.geometry() } returns "same_geometry"
        every { route.requestUuid() } returns "first_response"
        val sameGeometryRoute: DirectionsRoute = mockk(relaxed = true) {
            every { geometry() } returns "same_geometry"
            every { requestUuid() } returns "second_response"
            every { routeIndex() } returns "0"
        }
        // the geometry-based comparison would treat both routes as the same one
        assertTrue(route.isSameRoute(sameGeometryRoute))
        val sameGeometryNavigationRoute: NavigationRoute = mockk(relaxed = true) {
            every { id } returns "second_response#0"
            every { directionsRoute } returns sameGeometryRoute
        }
        val newCompleteRoutePoints = completeRoutePoints + listOf(
            listOf(listOf(Point.fromLngLat(21.0, 22.0))),
        )
        val newPostManeuverFramingPoints = postManeuverFramingPoints + listOf(
            listOf(listOf(Point.fromLngLat(23.0, 24.0))),
        )
        every { processRoutePoints(sameGeometryRoute) } returns newCompleteRoutePoints
        every {
            processRouteForPostManeuverFramingGeometry(any(), any(), any(), sameGeometryRoute, any())
        } returns newPostManeuverFramingPoints
        viewportDataSource.onRoutesChanged(listOf(navigationRoute))

        viewportDataSource.onRoutesChanged(listOf(sameGeometryNavigationRoute))

        verify(exactly = 1) { processRoutePoints(sameGeometryRoute) }
        assertEquals(
            newPostManeuverFramingPoints,
            viewportDataSource.postManeuverFramingPointsStateForTests(),
        )
    }

    @Test
    fun routeIsPassedToOverviewDataSourceAfterReevaluate() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        viewportDataSource.onRouteChanged(navigationRoute)

        clearMocks(routeOverviewViewportDataSource)

        viewportDataSource.reevaluateRoute()

        verify { routeOverviewViewportDataSource.onRoutesChanged(listOf(navigationRoute)) }
    }

    @Test
    fun routesArePassedToOverviewDataSourceAfterReevaluate() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val routes = listOf(navigationRoute, navigationRoute2)
        viewportDataSource.onRoutesChanged(routes)

        clearMocks(routeOverviewViewportDataSource)

        viewportDataSource.reevaluateRoute()

        verify { routeOverviewViewportDataSource.onRoutesChanged(routes) }
    }

    @Test
    fun clearProgressDataIsPassedToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        viewportDataSource.onRouteChanged(navigationRoute)
        clearMocks(routeOverviewViewportDataSource)
        every { routeProgress.currentLegProgress } returns mockk(relaxed = true)

        every { routeProgress.navigationRoute } returns otherResponseNavigationRoute
        viewportDataSource.onRouteProgressChanged(routeProgress)

        verify { routeOverviewViewportDataSource.clearProgressData() }
    }

    @Test
    fun additionalPointsToFrameForOverviewArePassedToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val points = listOf(
            Point.fromLngLat(1.0, 2.0),
            Point.fromLngLat(3.0, 4.0),
        )

        viewportDataSource.additionalPointsToFrameForOverview(points)

        verify { routeOverviewViewportDataSource.additionalPointsToFrame(points) }
    }

    @Test
    fun overviewCenterPropertyOverrideIsPassedToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val point = Point.fromLngLat(1.0, 2.0)

        viewportDataSource.overviewCenterPropertyOverride(point)

        verify { routeOverviewViewportDataSource.centerPropertyOverride(point) }
    }

    @Test
    fun overviewZoomPropertyOverrideIsPassedToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val zoom = 13.5

        viewportDataSource.overviewZoomPropertyOverride(zoom)

        verify { routeOverviewViewportDataSource.zoomPropertyOverride(zoom) }
    }

    @Test
    fun overviewBearingPropertyOverrideIsPassedToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val bearing = 13.5

        viewportDataSource.overviewBearingPropertyOverride(bearing)

        verify { routeOverviewViewportDataSource.bearingPropertyOverride(bearing) }
    }

    @Test
    fun overviewPitchPropertyOverrideIsPassedToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        val pitch = 13.5

        viewportDataSource.overviewPitchPropertyOverride(pitch)

        verify { routeOverviewViewportDataSource.pitchPropertyOverride(pitch) }
    }

    @Test
    fun clearOverviewOverridesIsPassedToOverviewDataSource() {
        val routeOverviewViewportDataSource = mockk<RouteOverviewViewportDataSource>(relaxed = true)
        viewportDataSource = MapboxNavigationViewportDataSource(
            mapboxMap,
            followingFrameModeHolder,
            routeOverviewViewportDataSource,
        )

        viewportDataSource.clearOverviewOverrides()

        verify { routeOverviewViewportDataSource.clearOverrides() }
    }

    // endregion mocked RouteOverviewViewportDataSource

    @Test
    fun `empty source has no frame to move the camera to`() {
        val data = viewportDataSource.getViewportData()

        assertEquals(CameraOptions.Builder().build(), data.cameraForFollowing)
        assertEquals(CameraOptions.Builder().build(), data.cameraForOverview)
        assertEquals(CameraOptions.Builder().build(), data.cameraForPointsOverview)
    }

    @Test
    fun `before the first frame a known location moves only the center`() {
        val location = createLocation()

        viewportDataSource.onLocationChanged(location)

        assertEquals(
            CameraOptions.Builder().center(location.toPoint()).build(),
            viewportDataSource.getViewportData().cameraForFollowing,
        )
    }

    @Test
    fun `before the first frame the overrides are used instead of the location`() {
        val overrideCenter = Point.fromLngLat(11.0, 12.0)

        viewportDataSource.onLocationChanged(createLocation())
        viewportDataSource.followingCenterPropertyOverride(overrideCenter)
        viewportDataSource.followingZoomPropertyOverride(14.0)
        viewportDataSource.followingBearingPropertyOverride(90.0)
        viewportDataSource.followingPitchPropertyOverride(30.0)

        assertEquals(
            CameraOptions.Builder()
                .center(overrideCenter)
                .zoom(14.0)
                .bearing(90.0)
                .pitch(30.0)
                .build(),
            viewportDataSource.getViewportData().cameraForFollowing,
        )
    }

    @Test
    fun `an evaluation with nothing to frame leaves the frame provisional`() {
        viewportDataSource.evaluate()

        val location = createLocation()
        viewportDataSource.onLocationChanged(location)

        // a location that arrives after that evaluation still reaches the frame
        assertEquals(
            CameraOptions.Builder().center(location.toPoint()).build(),
            viewportDataSource.getViewportData().cameraForFollowing,
        )
    }

    @Test
    fun `a frame computed from data replaces the provisional one`() {
        val location = createLocation()

        viewportDataSource.onLocationChanged(location)
        viewportDataSource.evaluate()
        val following = viewportDataSource.getViewportData().cameraForFollowing

        assertEquals(location.toPoint(), following.center)
        assertEquals(viewportDataSource.options.followingFrameOptions.maxZoom, following.zoom)
        assertEquals(viewportDataSource.options.followingFrameOptions.defaultPitch, following.pitch)
    }

    @Test
    fun `points the map cannot frame leave the following frame provisional`() {
        val location = createLocation()
        val additionalPoint = Point.fromLngLat(-30.0, -40.0)
        every {
            mapboxMap.cameraForCoordinates(
                any<List<Point>>(),
                any<CameraOptions>(),
                any<ScreenBox>(),
            )
        } returns CameraOptions.Builder().build()

        viewportDataSource.onLocationChanged(location)
        viewportDataSource.additionalPointsToFrameForFollowing(listOf(additionalPoint))
        viewportDataSource.evaluate()

        assertEquals(
            CameraOptions.Builder().center(location.toPoint()).build(),
            viewportDataSource.getViewportData().cameraForFollowing,
        )
    }

    @Test
    fun `a later evaluation that cannot frame keeps the computed following frame`() {
        val location = createLocation()
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.evaluate()
        val computed = viewportDataSource.getViewportData().cameraForFollowing
        every {
            mapboxMap.cameraForCoordinates(
                any<List<Point>>(),
                any<CameraOptions>(),
                any<ScreenBox>(),
            )
        } returns CameraOptions.Builder().build()

        viewportDataSource.additionalPointsToFrameForFollowing(
            listOf(Point.fromLngLat(-30.0, -40.0)),
        )
        viewportDataSource.evaluate()

        assertEquals(
            viewportDataSource.options.followingFrameOptions.maxZoom,
            viewportDataSource.getViewportData().cameraForFollowing.zoom,
        )
        assertEquals(computed, viewportDataSource.getViewportData().cameraForFollowing)
    }

    @Test
    fun `before the first frame center and zoom stay out when their updates are not allowed`() {
        viewportDataSource.onLocationChanged(createLocation())
        viewportDataSource.followingZoomPropertyOverride(14.0)
        viewportDataSource.followingBearingPropertyOverride(90.0)
        viewportDataSource.followingPitchPropertyOverride(30.0)
        viewportDataSource.options.followingFrameOptions.apply {
            centerUpdatesAllowed = false
            zoomUpdatesAllowed = false
        }

        assertEquals(
            CameraOptions.Builder().bearing(90.0).pitch(30.0).build(),
            viewportDataSource.getViewportData().cameraForFollowing,
        )
    }

    @Test
    fun `before the first frame bearing and pitch stay out when their updates are not allowed`() {
        val location = createLocation()
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.followingZoomPropertyOverride(14.0)
        viewportDataSource.followingBearingPropertyOverride(90.0)
        viewportDataSource.followingPitchPropertyOverride(30.0)
        viewportDataSource.options.followingFrameOptions.apply {
            bearingUpdatesAllowed = false
            pitchUpdatesAllowed = false
        }

        assertEquals(
            CameraOptions.Builder().center(location.toPoint()).zoom(14.0).build(),
            viewportDataSource.getViewportData().cameraForFollowing,
        )
    }

    @Test
    fun `verify frame - just location`() {
        val location = createLocation()
        val expectedPoints = listOf(location.toPoint())

        // following mocks
        val followingCameraOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(viewportDataSource.options.followingFrameOptions.defaultPitch)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }

        // overview mocks
        val overviewCameraOptions = createCameraOptions {
            center(location.toPoint())
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(0.0)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        verify(exactly = 1) {
            mapboxMap.cameraForCoordinates(
                expectedPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        }
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify frame - just additional points`() {
        val additionalPoint = Point.fromLngLat(-30.0, -40.0)
        val expectedPoints = listOf(additionalPoint)

        // following mocks
        val followingCameraOptions = createCameraOptions {
            center(additionalPoint)
            bearing(smoothedBearing)
            pitch(viewportDataSource.options.followingFrameOptions.defaultPitch)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }

        // overview mocks
        val overviewZoom = viewportDataSource.options.overviewFrameOptions.maxZoom
        val overviewCameraOptions = createCameraOptions {
            center(additionalPoint)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.additionalPointsToFrameForOverview(listOf(additionalPoint))
        viewportDataSource.additionalPointsToFrameForFollowing(listOf(additionalPoint))
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify frame - just routeProgress`() {
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // no frame was computed from data, so the frames stay empty
        assertEquals(CameraOptions.Builder().build(), data.cameraForFollowing)
        assertEquals(CameraOptions.Builder().build(), data.cameraForOverview)
    }

    @Test
    fun `verify frame - just route`() {
        // overview mocks
        val overviewCenter = Point.fromLngLat(5.0, 6.0)
        val overviewZoom = 10.0
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
        }
        every {
            mapboxMap.cameraForCoordinates(
                completeRoutePointsFlat,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // there is no location or progress to frame, so the following frame stays empty
        assertEquals(CameraOptions.Builder().build(), data.cameraForFollowing)

        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify frame - location + additional points`() {
        val location = createLocation()
        val additionalPoint = Point.fromLngLat(-30.0, -40.0)
        val expectedPoints = listOf(location.toPoint(), additionalPoint)

        // following mocks
        val fallbackOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(viewportDataSource.options.followingFrameOptions.defaultPitch)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }
        val followingZoom = 16.0
        val followingCameraOptions = fallbackOptions.toBuilder()
            .zoom(followingZoom)
            .build()
        every {
            mapboxMap.cameraForCoordinates(
                expectedPoints,
                fallbackOptions,
                followingScreenBox,
            )
        } returns followingCameraOptions

        // overview mocks
        val overviewCenter = Point.fromLngLat(5.0, 6.0)
        val overviewZoom = 10.0
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.additionalPointsToFrameForOverview(listOf(additionalPoint))
        viewportDataSource.additionalPointsToFrameForFollowing(listOf(additionalPoint))
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify frame - location + route + progress`() {
        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        val location = createLocation()

        // following mocks
        val expectedFollowingPoints = mutableListOf(location.toPoint()).apply {
            addAll(pointsToFrameOnCurrentStep)
        }
        val fallbackOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(viewportDataSource.options.followingFrameOptions.defaultPitch)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }
        val followingZoom = 16.0
        val followingCameraOptions = fallbackOptions.toBuilder()
            .zoom(followingZoom)
            .build()
        every {
            mapboxMap.cameraForCoordinates(
                expectedFollowingPoints,
                fallbackOptions,
                followingScreenBox,
            )
        } returns followingCameraOptions

        // overview mocks
        val expectedOverviewPoints = mutableListOf(location.toPoint()).apply {
            addAll(remainingPointsOnRoute)
        }
        val overviewCenter = Point.fromLngLat(5.0, 6.0)
        val overviewZoom = 10.0
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedOverviewPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @OptIn(MapboxDelicateApi::class, ExperimentalPreviewMapboxNavigationAPI::class)
    @Test
    fun `verify frame - location + route + progress + not framing a maneuver, but isFramingManeuver is overridden to true`() {
        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        every {
            isFramingManeuver(any(), any())
        } returns true

        val location = createLocation()

        // following mocks
        val expectedFollowingPoints = mutableListOf(location.toPoint()).apply {
            addAll(pointsToFrameOnCurrentStep)
            addAll(pointsToFrameAfterCurrentStep)
        }
        val followingZoom = 16.0
        val followingCameraOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(ZERO_PITCH)
            zoom(followingZoom)
            padding(EMPTY_EDGE_INSETS)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedFollowingPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == smoothedBearing &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns followingCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.isFramingManeuverPropertyOverride(true)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
    }

    @Test
    fun `verify frame - overview current leg only`() {
        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        val location = createLocation()

        // overview mocks

        val remainingPointsOnRouteForCurrentLeg = listOf(
            Point.fromLngLat(50.5, 51.5),
            Point.fromLngLat(52.5, 53.5),
        )

        every {
            getRemainingPointsOnRoute(
                any(),
                any(),
                OverviewMode.ACTIVE_LEG,
                any(),
                any(),
            )
        } returns remainingPointsOnRouteForCurrentLeg

        val expectedOverviewPoints = mutableListOf(location.toPoint()).apply {
            addAll(remainingPointsOnRouteForCurrentLeg)
        }
        val overviewCenter = Point.fromLngLat(5.0, 6.0)
        val overviewZoom = 10.0
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedOverviewPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        setOverviewMode(OverviewMode.ACTIVE_LEG)
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify state is not cleared if the same route is provided twice`() {
        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        val location = createLocation()

        // following mocks
        val expectedFollowingPoints = mutableListOf(location.toPoint()).apply {
            addAll(pointsToFrameOnCurrentStep)
        }
        val fallbackOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(viewportDataSource.options.followingFrameOptions.defaultPitch)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }
        val followingZoom = 16.0
        val followingCameraOptions = fallbackOptions.toBuilder()
            .zoom(followingZoom)
            .build()
        every {
            mapboxMap.cameraForCoordinates(
                expectedFollowingPoints,
                fallbackOptions,
                followingScreenBox,
            )
        } returns followingCameraOptions

        // overview mocks
        val expectedOverviewPoints = mutableListOf(location.toPoint()).apply {
            addAll(remainingPointsOnRoute)
        }
        val overviewCenter = Point.fromLngLat(5.0, 6.0)
        val overviewZoom = 10.0
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedOverviewPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.evaluate()
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify frame - location + route + progress + framing a maneuver`() {
        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        every {
            isFramingManeuver(any(), any())
        } returns true

        val location = createLocation()

        // following mocks
        val expectedFollowingPoints = mutableListOf(location.toPoint()).apply {
            addAll(pointsToFrameOnCurrentStep)
            addAll(pointsToFrameAfterCurrentStep)
        }
        val followingZoom = 16.0
        val followingCameraOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(ZERO_PITCH)
            zoom(followingZoom)
            padding(EMPTY_EDGE_INSETS)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedFollowingPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == smoothedBearing &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns followingCameraOptions

        // overview mocks
        val expectedOverviewPoints = mutableListOf(location.toPoint()).apply {
            addAll(remainingPointsOnRoute)
        }
        val overviewCenter = Point.fromLngLat(5.0, 6.0)
        val overviewZoom = 10.0
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedOverviewPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @OptIn(MapboxDelicateApi::class, ExperimentalPreviewMapboxNavigationAPI::class)
    @Test
    fun `verify frame - location + route + progress + framing a maneuver, isFramingManeuver is overridden to false`() {
        every {
            isFramingManeuver(any(), any())
        } returns true

        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        val location = createLocation()

        // following mocks
        val expectedFollowingPoints = mutableListOf(location.toPoint()).apply {
            addAll(pointsToFrameOnCurrentStep)
        }
        val fallbackOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(viewportDataSource.options.followingFrameOptions.defaultPitch)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }
        val followingZoom = 16.0
        val followingCameraOptions = fallbackOptions.toBuilder()
            .zoom(followingZoom)
            .build()
        every {
            mapboxMap.cameraForCoordinates(
                expectedFollowingPoints,
                fallbackOptions,
                followingScreenBox,
            )
        } returns followingCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.isFramingManeuverPropertyOverride(false)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        verify(exactly = 1) {
            mapboxMap.cameraForCoordinates(
                expectedFollowingPoints,
                fallbackOptions,
                followingScreenBox,
            )
        }
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
    }

    @Test
    fun `verify frame - location + route + progress + framing maneuver + no view maximization`() {
        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        every {
            isFramingManeuver(any(), any())
        } returns true

        val location = createLocation()

        // following mocks
        val expectedFollowingPoints = mutableListOf(location.toPoint()).apply {
            addAll(pointsToFrameOnCurrentStep)
            addAll(pointsToFrameAfterCurrentStep)
        }
        val fallbackOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(ZERO_PITCH)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }
        val followingZoom = 16.0
        val followingCameraOptions = fallbackOptions.toBuilder()
            .zoom(followingZoom)
            .build()
        every {
            mapboxMap.cameraForCoordinates(
                expectedFollowingPoints,
                fallbackOptions,
                followingScreenBox,
            )
        } returns followingCameraOptions

        // overview mocks
        val expectedOverviewPoints = mutableListOf(location.toPoint()).apply {
            addAll(remainingPointsOnRoute)
        }
        val overviewCenter = Point.fromLngLat(5.0, 6.0)
        val overviewZoom = 10.0
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedOverviewPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.options.followingFrameOptions
            .maximizeViewableGeometryWhenPitchZero = false
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify frame - location + route + progress + overridden pitch 0`() {
        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        every {
            isFramingManeuver(any(), any())
        } returns false

        val location = createLocation()

        // following mocks
        val expectedFollowingPoints = mutableListOf(location.toPoint()).apply {
            addAll(pointsToFrameOnCurrentStep)
        }
        val fallbackOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(ZERO_PITCH)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }
        val followingZoom = 5.0 // less than min zoom - should use min zoom
        val followingCameraOptions = fallbackOptions.toBuilder()
            .zoom(followingZoom)
            .build()
        every {
            mapboxMap.cameraForCoordinates(
                expectedFollowingPoints,
                fallbackOptions,
                followingScreenBox,
            )
        } returns followingCameraOptions

        // overview mocks
        val expectedOverviewPoints = mutableListOf(location.toPoint()).apply {
            addAll(remainingPointsOnRoute)
        }
        val overviewCenter = Point.fromLngLat(5.0, 6.0)
        val overviewZoom = 10.0
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedOverviewPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.options.followingFrameOptions
            .maximizeViewableGeometryWhenPitchZero = false
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.followingPitchPropertyOverride(0.0)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        verify(exactly = 1) {
            mapboxMap.cameraForCoordinates(
                expectedFollowingPoints,
                fallbackOptions,
                followingScreenBox,
            )
        }
        assertEquals(
            followingCameraOptions.toBuilder()
                .zoom(10.5)
                .build(),
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify frame after route data cleanup`() {
        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        val location = createLocation()

        // following mocks
        val followingCameraOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(viewportDataSource.options.followingFrameOptions.defaultPitch)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }
        val pointsForInitialFollowingFrame = mutableListOf<Point>().apply {
            add(location.toPoint())
            addAll(pointsToFrameOnCurrentStep)
        }
        every {
            mapboxMap.cameraForCoordinates(
                pointsForInitialFollowingFrame,
                any<CameraOptions>(),
                any(),
            )
        } returns mockk(relaxed = true)

        // overview mocks
        val pointsForInitialOverviewFrame = mutableListOf<Point>().apply {
            add(location.toPoint())
            addAll(remainingPointsOnRoute)
        }
        every {
            mapboxMap.cameraForCoordinates(
                pointsForInitialOverviewFrame,
                any(),
                null,
                null,
                null,
            )
        } returns mockk(relaxed = true)
        val expectedPoints = listOf(location.toPoint())
        val overviewCameraOptions = createCameraOptions {
            center(location.toPoint())
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(0.0)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.evaluate()
        viewportDataSource.clearRouteData()
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify frame after route data cleanup when in pitch 0`() {
        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        val location = createLocation()

        // following mocks
        val pointsForInitialFollowingFrame = mutableListOf<Point>().apply {
            add(location.toPoint())
            addAll(pointsToFrameOnCurrentStep)
            addAll(pointsToFrameAfterCurrentStep)
        }
        every {
            mapboxMap.cameraForCoordinates(
                pointsForInitialFollowingFrame,
                any(),
                null,
                null,
                null,
            )
        } returns mockk(relaxed = true)
        val followingCameraOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(ZERO_PITCH)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }

        // overview mocks
        val pointsForInitialOverviewFrame = mutableListOf<Point>().apply {
            add(location.toPoint())
            addAll(remainingPointsOnRoute)
        }
        every {
            mapboxMap.cameraForCoordinates(
                pointsForInitialOverviewFrame,
                any(),
                null,
                null,
                null,
            )
        } returns mockk(relaxed = true)
        val expectedPoints = listOf(location.toPoint())
        val overviewCameraOptions = createCameraOptions {
            center(location.toPoint())
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(0.0)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.followingPitchPropertyOverride(ZERO_PITCH)
        viewportDataSource.evaluate()
        viewportDataSource.clearRouteData()
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify frame - location + route + progress + padding`() {
        val followingPadding = EdgeInsets(11.0, 12.0, 13.0, 14.0)
        val overviewPadding = EdgeInsets(15.0, 16.0, 17.0, 18.0)
        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        val location = createLocation()

        // following mocks
        val expectedFollowingPoints = mutableListOf(location.toPoint()).apply {
            addAll(pointsToFrameOnCurrentStep)
        }
        val fallbackOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(viewportDataSource.options.followingFrameOptions.defaultPitch)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }
        val followingZoom = 16.0
        val followingCameraOptions = fallbackOptions.toBuilder()
            .zoom(followingZoom)
            .build()
        every {
            mapboxMap.cameraForCoordinates(
                expectedFollowingPoints,
                fallbackOptions,
                followingScreenBox,
            )
        } returns followingCameraOptions

        // overview mocks
        val expectedOverviewPoints = mutableListOf(location.toPoint()).apply {
            addAll(remainingPointsOnRoute)
        }
        val overviewCenter = Point.fromLngLat(5.0, 6.0)
        val overviewZoom = 10.0
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
            padding(overviewPadding)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedOverviewPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == overviewPadding
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.followingPadding = followingPadding
        viewportDataSource.overviewPadding = overviewPadding
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
        verify {
            getScreenBoxForFraming(
                mapSize,
                followingPadding,
                allowCameraFramingForHighZoom = false,
                focalPointY = any(),
            )
        }
    }

    @Test
    fun `verify frame - location + route + progress + reset route`() {
        every {
            isFramingManeuver(any(), any())
        } returns true

        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        val location = createLocation()

        // following mocks
        val followingCameraOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(viewportDataSource.options.followingFrameOptions.defaultPitch)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }

        // overview mocks
        val overviewCenter = Point.fromLngLat(5.0, 6.0)
        val overviewZoom = 10.0
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
        }
        val expectedOverviewFramingPoints = mutableListOf(location.toPoint()).apply {
            addAll(completeRoutePointsFlat)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedOverviewFramingPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)
        viewportDataSource.onRouteChanged(otherResponseNavigationRoute)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify frame - location + route + progress + reset route and forget to update`() {
        every {
            isFramingManeuver(any(), any())
        } returns true

        val stepProgress = mockk<RouteStepProgress>(relaxed = true) {
            every { distanceRemaining } returns 123f
        }
        val legProgress = mockk<RouteLegProgress>(relaxed = true) {
            every { currentStepProgress } returns stepProgress
        }
        every { routeProgress.currentLegProgress } returns legProgress

        val location = createLocation()

        // following mocks
        val followingCameraOptions = createCameraOptions {
            center(location.toPoint())
            bearing(smoothedBearing)
            pitch(viewportDataSource.options.followingFrameOptions.defaultPitch)
            zoom(viewportDataSource.options.followingFrameOptions.maxZoom)
            padding(singlePixelEdgeInsets)
        }

        // overview mocks
        val overviewCenter = Point.fromLngLat(5.0, 6.0)
        val overviewZoom = 10.0
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(BEARING_NORTH)
            pitch(ZERO_PITCH)
            zoom(overviewZoom)
        }
        val expectedOverviewFramingPoints = mutableListOf(location.toPoint()).apply {
            addAll(completeRoutePointsFlat)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedOverviewFramingPoints,
                match<CameraOptions> {
                    it.pitch == ZERO_PITCH &&
                        it.bearing == BEARING_NORTH &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)

        every { routeProgress.navigationRoute } returns otherResponseNavigationRoute
        viewportDataSource.onRouteProgressChanged(routeProgress)

        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `verify frame - overrides`() {
        val location = createLocation()
        val expectedPoints = listOf(location.toPoint())
        val followingCenter = Point.fromLngLat(1.0, 2.0)
        val followingZoom = 2.0
        val followingBearing = 3.0
        val followingPitch = 4.0
        val overviewCenter = Point.fromLngLat(3.0, 4.0)
        val overviewZoom = 5.0
        val overviewBearing = 6.0
        val overviewPitch = 7.0

        // following mocks
        val followingCameraOptions = createCameraOptions {
            center(followingCenter)
            bearing(followingBearing)
            pitch(followingPitch)
            zoom(followingZoom)
            padding(singlePixelEdgeInsets)
        }

        // overview mocks
        val overviewCameraOptions = createCameraOptions {
            center(overviewCenter)
            bearing(overviewBearing)
            pitch(overviewPitch)
            zoom(overviewZoom)
        }
        every {
            mapboxMap.cameraForCoordinates(
                expectedPoints,
                match<CameraOptions> {
                    it.pitch == overviewPitch &&
                        it.bearing == overviewBearing &&
                        it.padding == EMPTY_EDGE_INSETS
                },
                null,
                null,
                null,
            )
        } returns overviewCameraOptions

        // run
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.followingCenterPropertyOverride(followingCenter)
        viewportDataSource.followingZoomPropertyOverride(followingZoom)
        viewportDataSource.followingBearingPropertyOverride(followingBearing)
        viewportDataSource.followingPitchPropertyOverride(followingPitch)
        viewportDataSource.overviewCenterPropertyOverride(overviewCenter)
        viewportDataSource.overviewZoomPropertyOverride(overviewZoom)
        viewportDataSource.overviewBearingPropertyOverride(overviewBearing)
        viewportDataSource.overviewPitchPropertyOverride(overviewPitch)
        viewportDataSource.evaluate()
        val data = viewportDataSource.getViewportData()

        // verify
        assertEquals(
            followingCameraOptions,
            data.cameraForFollowing,
        )
        assertEquals(
            overviewCameraOptions,
            data.cameraForOverview,
        )
    }

    @Test
    fun `viewport data changed only when map size is ready`() {
        val actionSlot = slot<() -> Unit>()
        every {
            mapboxMap.whenSizeReady(
                capture(actionSlot),
            )
        } returns mockk<Cancelable>(relaxed = true)

        val initialViewportData = viewportDataSource.getViewportData()

        viewportDataSource.additionalPointsToFrameForOverview(listOf(Point.fromLngLat(10.0, 20.0)))
        viewportDataSource.evaluate()

        assertEquals(initialViewportData, viewportDataSource.getViewportData())

        actionSlot.captured.invoke()

        assertNotEquals(initialViewportData, viewportDataSource.getViewportData())
    }

    @Test
    fun `evaluate registers one callback while map size is not ready`() {
        val actionSlot = slot<() -> Unit>()
        every {
            mapboxMap.whenSizeReady(
                capture(actionSlot),
            )
        } returns mockk<Cancelable>(relaxed = true)

        viewportDataSource.evaluate()
        viewportDataSource.evaluate()

        verify(exactly = 1) {
            mapboxMap.whenSizeReady(actionSlot.captured)
        }
    }

    @Test
    fun `viewport data does not change while map size is not ready`() {
        every {
            mapboxMap.whenSizeReady(any())
        } answers {
            // do nothing, callback is not called
            mockk<Cancelable>(relaxed = true)
        }

        val initialViewportData = viewportDataSource.getViewportData()

        viewportDataSource.additionalPointsToFrameForOverview(listOf(Point.fromLngLat(10.0, 20.0)))
        viewportDataSource.evaluate()

        assertEquals(initialViewportData, viewportDataSource.getViewportData())
    }

    @Test
    fun `viewport data does not change if map size is ready after clearRouteData() called`() {
        val actionSlot = slot<() -> Unit>()
        every {
            mapboxMap.whenSizeReady(
                capture(actionSlot),
            )
        } returns mockk<Cancelable>(relaxed = true)

        val initialViewportData = viewportDataSource.getViewportData()

        viewportDataSource.additionalPointsToFrameForOverview(listOf(Point.fromLngLat(10.0, 20.0)))
        viewportDataSource.evaluate()
        viewportDataSource.clearRouteData()

        actionSlot.captured.invoke()

        assertEquals(initialViewportData, viewportDataSource.getViewportData())
    }

    @Test
    fun `viewport data does not change if map size is ready after onDestroy() called`() {
        // GIVEN
        val actionSlot = slot<() -> Unit>()
        val registration = mockk<Cancelable>(relaxed = true)
        every {
            mapboxMap.whenSizeReady(
                capture(actionSlot),
            )
        } returns registration
        val initialViewportData = viewportDataSource.getViewportData()
        viewportDataSource.additionalPointsToFrameForOverview(listOf(Point.fromLngLat(10.0, 20.0)))
        viewportDataSource.evaluate()

        // WHEN
        viewportDataSource.onDestroy()
        actionSlot.captured.invoke()

        // THEN
        verify(exactly = 1) { registration.cancel() }
        assertEquals(initialViewportData, viewportDataSource.getViewportData())
    }

    @Test
    fun `evaluate after onDestroy does not wait for the map size`() {
        viewportDataSource.onDestroy()

        viewportDataSource.evaluate()

        verify(exactly = 0) { mapboxMap.whenSizeReady(any()) }
    }

    @Test
    fun `evaluate after resume waits for the map size again`() {
        viewportDataSource.onDestroy()
        viewportDataSource.resume()

        viewportDataSource.evaluate()

        verify(exactly = 1) { mapboxMap.whenSizeReady(any()) }
    }

    @Test
    fun `resume after onDestroy subscribes to map style loads again`() {
        val styleLoadedSubscription = mockk<Cancelable>(relaxed = true)
        val map = mockk<MapboxMap>(relaxed = true) {
            every { isValid() } returns true
            every { style } returns null
            every { subscribeStyleLoaded(any()) } returns styleLoadedSubscription
        }
        val dataSource = MapboxNavigationViewportDataSource(map)

        dataSource.onDestroy()
        dataSource.resume()
        dataSource.resume()

        verify(exactly = 1) { styleLoadedSubscription.cancel() }
        verify(exactly = 2) { map.subscribeStyleLoaded(any()) }
    }

    @Test
    fun `reevaluate route - no route`() {
        every { routeProgress.currentLegProgress } returns mockk(relaxed = true) {
            every { currentStepProgress } returns mockk(relaxed = true)
        }
        every {
            isFramingManeuver(
                any(),
                any(),
            )
        } returns true

        val location = createLocation()

        viewportDataSource.onLocationChanged(location)

        viewportDataSource.evaluate()
        val oldData = viewportDataSource.getViewportData()

        val newDistance = 150.0
        val newPostManeuverFramingPoints =
            // legs
            listOf(
                // steps
                listOf(
                    // points
                    listOf(Point.fromLngLat(10.0, 11.0)),
                    listOf(Point.fromLngLat(12.0, 13.0)),
                    listOf(Point.fromLngLat(14.0, 15.0)),
                ),
                listOf(
                    // points
                    listOf(Point.fromLngLat(16.0, 17.0)),
                    listOf(Point.fromLngLat(18.0, 19.0)),
                ),
            )
        val newPointsToFrameAfterCurrentStep: List<Point> = listOf(
            Point.fromLngLat(39.0, 40.0),
            Point.fromLngLat(41.0, 42.0),
        )

        every {
            processRouteForPostManeuverFramingGeometry(any(), any(), newDistance, any(), any())
        } returns newPostManeuverFramingPoints

        every {
            getPointsToFrameAfterCurrentManeuver(
                any(),
                any(),
                newPostManeuverFramingPoints,
            )
        } returns newPointsToFrameAfterCurrentStep

        every {
            mapboxMap.cameraForCoordinates(
                match<List<Point>> { points: List<Point> ->
                    points.containsAll(newPointsToFrameAfterCurrentStep)
                },
                any(),
                any(),
                any(),
                any(),
            )
        } returns CameraOptions.Builder()
            .center(Point.fromLngLat(12.3, 13.4))
            .zoom(14.5)
            .build()

        viewportDataSource.options.followingFrameOptions.frameGeometryAfterManeuver
            .distanceToFrameAfterManeuver = newDistance
        viewportDataSource.reevaluateRoute()

        verify(exactly = 0) {
            processRouteForPostManeuverFramingGeometry(any(), any(), newDistance, any(), any())
        }
        verify(exactly = 0) {
            mapboxMap.cameraForCoordinates(
                match<List<Point>> { points: List<Point> ->
                    points.containsAll(newPointsToFrameAfterCurrentStep)
                },
                any(),
                any(),
                any(),
                any(),
            )
        }

        val newData = viewportDataSource.getViewportData()
        assertEquals(oldData, newData)
    }

    @Test
    fun `reevaluate route - has route, no route progress`() {
        every { routeProgress.currentLegProgress } returns mockk(relaxed = true) {
            every { currentStepProgress } returns mockk(relaxed = true)
        }
        every {
            isFramingManeuver(
                any(),
                any(),
            )
        } returns true

        val location = createLocation()

        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)

        viewportDataSource.evaluate()
        val oldData = viewportDataSource.getViewportData()

        val newDistance = 150.0
        val newPostManeuverFramingPoints =
            // legs
            listOf(
                // steps
                listOf(
                    // points
                    listOf(Point.fromLngLat(10.0, 11.0)),
                    listOf(Point.fromLngLat(12.0, 13.0)),
                    listOf(Point.fromLngLat(14.0, 15.0)),
                ),
                listOf(
                    // points
                    listOf(Point.fromLngLat(16.0, 17.0)),
                    listOf(Point.fromLngLat(18.0, 19.0)),
                ),
            )
        val newPointsToFrameAfterCurrentStep: List<Point> = listOf(
            Point.fromLngLat(39.0, 40.0),
            Point.fromLngLat(41.0, 42.0),
        )

        every {
            processRouteForPostManeuverFramingGeometry(any(), any(), newDistance, any(), any())
        } returns newPostManeuverFramingPoints

        every {
            getPointsToFrameAfterCurrentManeuver(
                any(),
                any(),
                newPostManeuverFramingPoints,
            )
        } returns newPointsToFrameAfterCurrentStep

        every {
            mapboxMap.cameraForCoordinates(
                match<List<Point>> { points: List<Point> ->
                    points.containsAll(newPointsToFrameAfterCurrentStep)
                },
                any(),
                any(),
                any(),
                any(),
            )
        } returns CameraOptions.Builder()
            .center(Point.fromLngLat(12.3, 13.4))
            .zoom(14.5)
            .build()

        viewportDataSource.options.followingFrameOptions.frameGeometryAfterManeuver
            .distanceToFrameAfterManeuver = newDistance
        viewportDataSource.reevaluateRoute()

        verify {
            processRouteForPostManeuverFramingGeometry(any(), any(), newDistance, any(), any())
        }
        verify(exactly = 0) {
            mapboxMap.cameraForCoordinates(
                match<List<Point>> { points: List<Point> ->
                    points.containsAll(newPointsToFrameAfterCurrentStep)
                },
                any(),
                any(),
                any(),
                any(),
            )
        }

        val newData = viewportDataSource.getViewportData()
        assertEquals(oldData, newData)
    }

    @Test
    fun `reevaluate route - has route and route progress`() {
        val expectedOptions = CameraOptions.Builder()
            .center(Point.fromLngLat(12.3, 13.4))
            .zoom(14.5)
            .build()

        every { routeProgress.currentLegProgress } returns mockk(relaxed = true) {
            every { currentStepProgress } returns mockk(relaxed = true)
        }
        every {
            isFramingManeuver(
                any(),
                any(),
            )
        } returns true

        val location = createLocation()

        viewportDataSource.onLocationChanged(location)
        viewportDataSource.onRouteChanged(navigationRoute)
        viewportDataSource.onRouteProgressChanged(routeProgress)

        viewportDataSource.evaluate()

        val newDistance = 150.0
        val newPostManeuverFramingPoints =
            // legs
            listOf(
                // steps
                listOf(
                    // points
                    listOf(Point.fromLngLat(10.0, 11.0)),
                    listOf(Point.fromLngLat(12.0, 13.0)),
                    listOf(Point.fromLngLat(14.0, 15.0)),
                ),
                listOf(
                    // points
                    listOf(Point.fromLngLat(16.0, 17.0)),
                    listOf(Point.fromLngLat(18.0, 19.0)),
                ),
            )
        val newPointsToFrameAfterCurrentStep: List<Point> = listOf(
            Point.fromLngLat(39.0, 40.0),
            Point.fromLngLat(41.0, 42.0),
        )

        every {
            processRouteForPostManeuverFramingGeometry(any(), any(), newDistance, any(), any())
        } returns newPostManeuverFramingPoints

        every {
            getPointsToFrameAfterCurrentManeuver(
                any(),
                any(),
                newPostManeuverFramingPoints,
            )
        } returns newPointsToFrameAfterCurrentStep

        every {
            mapboxMap.cameraForCoordinates(
                match<List<Point>> { points: List<Point> ->
                    points.containsAll(newPointsToFrameAfterCurrentStep)
                },
                any(),
                any(),
                any(),
                any(),
            )
        } returns expectedOptions

        viewportDataSource.options.followingFrameOptions.frameGeometryAfterManeuver
            .distanceToFrameAfterManeuver = newDistance
        viewportDataSource.reevaluateRoute()

        verify {
            processRouteForPostManeuverFramingGeometry(any(), any(), newDistance, any(), any())
        }
        verify {
            mapboxMap.cameraForCoordinates(
                match<List<Point>> { points: List<Point> ->
                    points.containsAll(newPointsToFrameAfterCurrentStep)
                },
                any(),
                any(),
                any(),
                any(),
            )
        }

        val newData = viewportDataSource.getViewportData()
        assertEquals(expectedOptions.center, newData.cameraForFollowing.center)
    }

    @Test
    fun `defaultPitch update is applied in Free Drive`() {
        val location = createLocation()

        val firstPitch = 30.0
        val secondPitch = 60.0
        viewportDataSource.options.followingFrameOptions.defaultPitch = firstPitch

        viewportDataSource.onLocationChanged(location)
        viewportDataSource.evaluate()

        assertEquals(
            firstPitch,
            viewportDataSource.getViewportData().cameraForFollowing.pitch,
        )

        viewportDataSource.options.followingFrameOptions.defaultPitch = secondPitch
        viewportDataSource.onLocationChanged(location)
        viewportDataSource.evaluate()

        assertEquals(
            secondPitch,
            viewportDataSource.getViewportData().cameraForFollowing.pitch,
        )
    }

    @After
    fun tearDown() {
        unmockkObject(ViewportDataSourceProcessor)
    }

    private fun createLocation(
        lat: Double = 10.0,
        lng: Double = 20.0,
        bear: Double = 30.0,
    ) = mockk<Location> {
        every { latitude } returns lat
        every { longitude } returns lng
        every { bearing } returns bear
    }

    private fun createCameraOptions(block: CameraOptions.Builder.() -> Unit): CameraOptions {
        return CameraOptions.Builder()
            .zoom(emptyCameraState.zoom)
            .bearing(emptyCameraState.bearing)
            .padding(emptyCameraState.padding)
            .center(emptyCameraState.center)
            .pitch(emptyCameraState.pitch)
            .apply(block)
            .build()
    }

    // The setup configures the entire route overview, the tests of the other mode set it themselves.
    private fun setOverviewMode(overviewMode: OverviewMode) {
        viewportDataSource.routeOverviewViewportDataSource.let {
            it.internalOptions = it.internalOptions.copy(overviewMode = overviewMode)
        }
    }
}
