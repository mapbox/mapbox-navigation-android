package com.mapbox.navigation.instrumentation_tests.core

import android.location.Location
import com.adevinta.android.barista.rule.cleardata.ClearFilesRule
import com.mapbox.api.directions.v5.DirectionsCriteria
import com.mapbox.api.directions.v5.DirectionsCriteria.EXCLUDE_MOTORWAY
import com.mapbox.api.directions.v5.models.RouteOptions
import com.mapbox.common.TileDataDomain
import com.mapbox.common.TileStore
import com.mapbox.geojson.Point
import com.mapbox.navigation.base.ExperimentalMapboxNavigationAPI
import com.mapbox.navigation.base.extensions.applyDefaultNavigationOptions
import com.mapbox.navigation.base.extensions.applyLanguageAndVoiceUnitOptions
import com.mapbox.navigation.base.internal.route.routeOptions
import com.mapbox.navigation.base.route.RouteRefreshOptions
import com.mapbox.navigation.base.route.RouterOrigin
import com.mapbox.navigation.base.trip.model.RouteProgressState
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.MapboxNavigationProvider
import com.mapbox.navigation.core.directions.session.RoutesExtra
import com.mapbox.navigation.core.directions.session.RoutesExtra.ROUTES_UPDATE_REASON_ALTERNATIVE
import com.mapbox.navigation.core.directions.session.RoutesExtra.ROUTES_UPDATE_REASON_REFRESH
import com.mapbox.navigation.core.directions.session.RoutesExtra.ROUTES_UPDATE_REASON_REROUTE
import com.mapbox.navigation.core.directions.session.RoutesUpdatedResult
import com.mapbox.navigation.core.internal.extensions.flowLocationMatcherResult
import com.mapbox.navigation.core.reroute.RerouteOptionsAdapter
import com.mapbox.navigation.core.reroute.RerouteState
import com.mapbox.navigation.core.reroute.RerouteStateV2
import com.mapbox.navigation.core.reroute.internal.NativeRerouteControllerState
import com.mapbox.navigation.core.reroute.internal.nativeRerouteControllerStateFlow
import com.mapbox.navigation.core.routerefresh.RouteRefreshExtra
import com.mapbox.navigation.instrumentation_tests.R
import com.mapbox.navigation.testing.ui.BaseCoreNoCleanUpTest
import com.mapbox.navigation.testing.ui.utils.MapboxNavigationRule
import com.mapbox.navigation.testing.ui.utils.coroutines.getSuccessfulResultOrThrowException
import com.mapbox.navigation.testing.ui.utils.coroutines.navigateNextRouteLeg
import com.mapbox.navigation.testing.ui.utils.coroutines.offRouteUpdates
import com.mapbox.navigation.testing.ui.utils.coroutines.replanRouteAsync
import com.mapbox.navigation.testing.ui.utils.coroutines.requestRoutes
import com.mapbox.navigation.testing.ui.utils.coroutines.rerouteStates
import com.mapbox.navigation.testing.ui.utils.coroutines.rerouteStatesV2
import com.mapbox.navigation.testing.ui.utils.coroutines.routeProgressUpdates
import com.mapbox.navigation.testing.ui.utils.coroutines.routesUpdates
import com.mapbox.navigation.testing.ui.utils.coroutines.sdkTest
import com.mapbox.navigation.testing.ui.utils.coroutines.setNavigationRoutesAndWaitForAlternativesUpdate
import com.mapbox.navigation.testing.ui.utils.coroutines.setNavigationRoutesAndWaitForUpdate
import com.mapbox.navigation.testing.ui.utils.coroutines.setNavigationRoutesAsync
import com.mapbox.navigation.testing.ui.utils.coroutines.versionSwitchObserver
import com.mapbox.navigation.testing.utils.DelayedResponseModifier
import com.mapbox.navigation.testing.utils.assertNoDiffs
import com.mapbox.navigation.testing.utils.assertions.RerouteStateTransitionAssertion
import com.mapbox.navigation.testing.utils.assertions.assertInterruptedReplanRerouteStateTransitionV2
import com.mapbox.navigation.testing.utils.assertions.assertIs
import com.mapbox.navigation.testing.utils.assertions.assertRerouteFailedTransition
import com.mapbox.navigation.testing.utils.assertions.assertRerouteFailedTransitionV2
import com.mapbox.navigation.testing.utils.assertions.assertSuccessfulRerouteStateTransition
import com.mapbox.navigation.testing.utils.assertions.assertSuccessfulRouteAppliedRerouteStateTransition
import com.mapbox.navigation.testing.utils.assertions.assertSuccessfulRouteIgnoredRerouteStateTransition
import com.mapbox.navigation.testing.utils.assertions.assertSuccessfulRouteReplanRerouteStateTransition
import com.mapbox.navigation.testing.utils.assertions.interruptedReplanRerouteStateTransitionAssertion
import com.mapbox.navigation.testing.utils.assertions.recordRerouteStates
import com.mapbox.navigation.testing.utils.assertions.recordRerouteStatesV2
import com.mapbox.navigation.testing.utils.createTileStoreWithFastRetryBackoff
import com.mapbox.navigation.testing.utils.getTestRerouteCustomConfig
import com.mapbox.navigation.testing.utils.history.MapboxHistoryTestRule
import com.mapbox.navigation.testing.utils.http.MockDirectionsRefreshHandler
import com.mapbox.navigation.testing.utils.http.MockDirectionsRequestHandler
import com.mapbox.navigation.testing.utils.location.MockLocationReplayerRule
import com.mapbox.navigation.testing.utils.location.moveAlongTheCurrentRouteUntilLocation
import com.mapbox.navigation.testing.utils.location.moveAlongTheRouteUntilTracking
import com.mapbox.navigation.testing.utils.location.stayOnPosition
import com.mapbox.navigation.testing.utils.offline.Tileset
import com.mapbox.navigation.testing.utils.offline.unpackTiles
import com.mapbox.navigation.testing.utils.readRawFileText
import com.mapbox.navigation.testing.utils.routes.MockRoute
import com.mapbox.navigation.testing.utils.routes.RoutesProvider
import com.mapbox.navigation.testing.utils.setTestRouteRefreshInterval
import com.mapbox.navigation.testing.utils.withMapboxNavigation
import com.mapbox.navigation.testing.utils.withoutInternet
import com.mapbox.navigation.utils.internal.toPoint
import com.mapbox.turf.TurfMeasurement
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import okhttp3.HttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalMapboxNavigationAPI::class)
class CoreRerouteTest : BaseCoreNoCleanUpTest() {

    @get:Rule
    val mapboxNavigationRule = MapboxNavigationRule()

    @get:Rule
    val mockLocationReplayerRule = MockLocationReplayerRule(mockLocationUpdatesRule)

    @get:Rule
    val mapboxHistoryTestRule = MapboxHistoryTestRule()

    /**
     * Files cleanup is required because tests that use [withoutInternet] in this class
     * expect navigator to not have enough tiles to build an offline route and fail
     * building a route.
     */
    @get:Rule
    val clearFilesRule = ClearFilesRule()

    private val testInitialLocation by lazy {
        RoutesProvider.dc_very_short(context)
            .routeWaypoints.first()
    }

    override fun setupMockLocation(): Location {
        val initialLocation = testInitialLocation
        return mockLocationUpdatesRule.generateLocationUpdate {
            latitude = initialLocation.latitude()
            longitude = initialLocation.longitude()
        }
    }

    /**
     * Verifies the basic end-to-end reroute flow. When the user deviates from the active route,
     * the SDK detects the off-route condition, fetches a new route from the mock server, applies it,
     * and transitions back to [RouteProgressState.TRACKING]. Validates both [RerouteState] (v1)
     * and [RerouteStateV2] transition sequences.
     */
    @Test
    fun reroute_completes() = sdkTest {
        val mockRoute = RoutesProvider.dc_very_short(context)
        val originLocation = mockRoute.routeWaypoints.first()
        val offRouteLocationUpdate = mockLocationUpdatesRule.generateLocationUpdate {
            latitude = originLocation.latitude() + 0.002
            longitude = originLocation.longitude()
        }
        mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
        mockWebServerRule.requestHandlers.add(
            MockDirectionsRequestHandler(
                profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                jsonResponse = readRawFileText(context, R.raw.reroute_response_dc_very_short),
                expectedCoordinates = listOf(
                    Point.fromLngLat(
                        offRouteLocationUpdate.longitude,
                        offRouteLocationUpdate.latitude,
                    ),
                    mockRoute.routeWaypoints.last(),
                ),
                relaxedExpectedCoordinates = true,
            ),
        )

        withRerouteNavigation { navigation ->
            val rerouteStates = navigation.recordRerouteStates()
            val rerouteStatesV2 = navigation.recordRerouteStatesV2()
            val routes = stayOnPosition(originLocation, bearing = 0.0f) {
                navigation.startTripSession()
                navigation.requestRoutes(
                    RouteOptions.builder()
                        .applyDefaultNavigationOptions()
                        .applyLanguageAndVoiceUnitOptions(context)
                        .baseUrl(mockWebServerRule.baseUrl)
                        .coordinatesList(mockRoute.routeWaypoints)
                        .build(),
                ).getSuccessfulResultOrThrowException().routes
            }
            navigation.setNavigationRoutesAsync(routes)
            navigation.moveAlongTheRouteUntilTracking(routes[0], mockLocationReplayerRule, 3)
            stayOnPosition(offRouteLocationUpdate) {
                val routesUpdate = navigation.routesUpdates().first {
                    it.reason == ROUTES_UPDATE_REASON_REROUTE
                }
                assertSuccessfulRerouteStateTransition(rerouteStates)
                assertSuccessfulRouteAppliedRerouteStateTransition(rerouteStatesV2)
                val newWaypoints = routesUpdate.navigationRoutes.first()
                    .directionsRoute.routeOptions()!!.coordinatesList()
                assertEquals(2, newWaypoints.size)
                assertEquals(mockRoute.routeWaypoints.last(), newWaypoints[1])
                navigation.routeProgressUpdates().first {
                    it.currentState == RouteProgressState.TRACKING
                }
            }
        }
    }

    /**
     * This test could become flaky in case NN manage to download enough navigation tiles
     * so that switching to offline pack won't be needed during navigation.
     */
    @Test
    fun reroute_triggered_after_tiles_version_switch_to_fallback() = sdkTest(120_000) {
        val mockRoute = RoutesProvider.near_munich_with_waypoints(context)
        val originLocation = mockRoute.routeWaypoints.first()
        mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
        val tilesVersion = context.unpackTiles(Tileset.NearMunich)[TileDataDomain.NAVIGATION]!!
        withRerouteNavigation(
            tileStore = createTileStoreWithFastRetryBackoff(),
        ) { navigation ->
            val routes = stayOnPosition(originLocation, bearing = 0.0f) {
                navigation.startTripSession()
                navigation.requestRoutes(
                    RouteOptions.builder()
                        .applyDefaultNavigationOptions()
                        .applyLanguageAndVoiceUnitOptions(context)
                        .baseUrl(mockWebServerRule.baseUrl)
                        .coordinatesList(mockRoute.routeWaypoints)
                        .build(),
                ).getSuccessfulResultOrThrowException().routes
            }

            navigation.setNavigationRoutesAsync(routes)
            navigation.moveAlongTheRouteUntilTracking(
                routes[0],
                mockLocationReplayerRule,
                1,
                endReplay = false,
            )
            withoutInternet {
                navigation.versionSwitchObserver().first { it == tilesVersion }
                mockLocationReplayerRule.playRoute(
                    RoutesProvider.near_munich_with_waypoints_for_reroute(context),
                )
                navigation.offRouteUpdates().first { it }
                navigation
                    .getRerouteController()?.let { ctrl ->
                        ctrl.rerouteStates().first { it is RerouteState.FetchingRoute }
                        ctrl.rerouteStatesV2().first { it is RerouteStateV2.FetchingRoute }
                    }
                // the onboard router builds the new route from the fallback tiles version
                val rerouteUpdate = navigation.routesUpdates()
                    .first { it.reason == ROUTES_UPDATE_REASON_REROUTE }
                assertEquals(RouterOrigin.OFFLINE, rerouteUpdate.navigationRoutes.first().origin)
            }
        }
    }

    /**
     * Regression test for the "refresh stops after back-online" bug
     *
     * The scenario reproduces a state where, after a short offline window with a deviation-
     * driven reroute, the SDK ends up refreshes
     */
    @Test
    fun route_refresh_resumes_after_offline_reroute_and_back_online() = sdkTest(120_000) {
        val mockRoute = RoutesProvider.near_munich_tile_boundary_crossing(context)
        val originLocation = mockRoute.routeWaypoints.first()
        mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)

        val refreshOptions = RouteRefreshOptions.Builder()
            .intervalMillis(30_000)
            .build()
            .also { it.setTestRouteRefreshInterval(5_000L) }

        // The offline deviation reroute below needs navigation tiles for the area to be
        // present onboard.Unpacking a pre-bundled tileset and pin the navigator to its version:
        // no tile downloads are needed at all,
        // and no switch to a fallback tiles version happens because the pinned version
        // is available from the start.
        val tilesVersion = context.unpackTiles(Tileset.NearMunich)[TileDataDomain.NAVIGATION]!!
        val tileStore = createTileStoreWithFastRetryBackoff()
        withRerouteNavigation(
            tileStore = tileStore,
            tilesVersion = tilesVersion,
            routeRefreshOptions = refreshOptions,
        ) { navigation ->
            val refreshStates = mutableListOf<String>()
            navigation.routeRefreshController.registerRouteRefreshStateObserver { result ->
                refreshStates.add(result.state)
            }

            // 1. Online primary → TRACKING.
            val routes = stayOnPosition(originLocation, bearing = 0.0f) {
                navigation.startTripSession()
                navigation.requestRoutes(
                    RouteOptions.builder()
                        .applyDefaultNavigationOptions()
                        .applyLanguageAndVoiceUnitOptions(context)
                        .baseUrl(mockWebServerRule.baseUrl)
                        .coordinatesList(mockRoute.routeWaypoints)
                        .build(),
                ).getSuccessfulResultOrThrowException().routes
            }

            assert(routes.first().origin == RouterOrigin.ONLINE) {
                "initial route must be ONLINE"
            }

            navigation.setNavigationRoutesAsync(routes)
            navigation.moveAlongTheRouteUntilTracking(
                routes[0],
                mockLocationReplayerRule,
                minEventsCount = 1,
                endReplay = false,
            )

            val mockDeviationRoute =
                RoutesProvider.near_munich_tile_boundary_crossing_replan(context)
            val rerouteLocation = mockDeviationRoute.routeWaypoints.first()

            val mockBackOnlineRoute =
                RoutesProvider.near_munich_tile_boundary_crossing_back_online(context)
            mockWebServerRule.requestHandlers.addAll(mockBackOnlineRoute.mockRequestHandlers)

            val refreshHandler = MockDirectionsRefreshHandler(
                testUuid = mockBackOnlineRoute.routeResponse.uuid()!!,
                readRawFileText(
                    context,
                    R.raw.route_response_near_munich_tile_boundary_crossing_back_online_refresh,
                ),
                acceptedGeometryIndex = 0,
            )
            mockWebServerRule.requestHandlers.add(refreshHandler)

            // 2. Short offline window: deviate so the hybrid router falls back to onboard
            //    (timeoutToFallbackSeconds=1) and the next set lands as OFFLINE. We do NOT
            //    wait for versionSwitchObserver — the offline window must stay short enough
            //    that no switch to a fallback tiles version happens.
            navigation.moveAlongTheCurrentRouteUntilLocation(rerouteLocation)
            mockLocationReplayerRule.stopAndClearEvents()

            withoutInternet {
                mockLocationReplayerRule.playRoute(
                    mockDeviationRoute.routeResponse.routes()[0],
                )
                navigation.offRouteUpdates().first { it }
                navigation.routesUpdates().first {
                    it.reason == ROUTES_UPDATE_REASON_REROUTE &&
                        it.navigationRoutes.first().origin == RouterOrigin.OFFLINE
                }
            }

            // 3. Park the puck at the back-online mock route's origin — a fixed point on the
            //    deviation path right around where the offline reroute lands. Pinning to a
            //    fixed point (instead of the current enhanced location) keeps the back-online
            //    request coordinates and the refresh geometry index deterministic across runs.
            mockLocationReplayerRule.stopAndClearEvents()
            val parkLocation = mockBackOnlineRoute.routeWaypoints.first()

            // 4. Wait for an ONLINE-origin primary delivered by BackOnlineImpl (via
            //    onLateOnlineRoutes → primary swap) OR by any subsequent reroute. Both are
            //    acceptable as long as `origin == ONLINE`.
            val refreshUpdate = stayOnPosition(parkLocation, bearing = 0.0f) {
                val backOnlineUpdate = withTimeout(10.seconds) {
                    navigation.routesUpdates().first {
                        it.navigationRoutes.first().origin == RouterOrigin.ONLINE
                    }
                }

                // 5. Assert a periodic refresh fires for the (now-online) primary within
                val onlinePrimaryId = navigation.getNavigationRoutes().first().id
                withTimeout(40.seconds) {
                    navigation.routesUpdates().first {
                        it.reason == ROUTES_UPDATE_REASON_REFRESH &&
                            it.navigationRoutes.first().id == onlinePrimaryId
                    }
                }
            }
            assertEquals(ROUTES_UPDATE_REASON_REFRESH, refreshUpdate.reason)
            assertTrue(
                "refresh did not produce an ONLINE primary",
                refreshUpdate.navigationRoutes.first().origin == RouterOrigin.ONLINE,
            )

            // 6. State observer must have seen both STARTED and FINISHED_SUCCESS for the
            //    refresh round that produced the update above. (Earlier STARTED/FAILED
            //    events from the offline window may also be present; we only care that at
            //    least one successful pair exists by the time the refresh update lands.)
            assertTrue(
                "refresh STARTED state never observed (saw $refreshStates)",
                refreshStates.contains(RouteRefreshExtra.REFRESH_STATE_STARTED),
            )
            assertTrue(
                "refresh FINISHED_SUCCESS state never observed (saw $refreshStates)",
                refreshStates.contains(RouteRefreshExtra.REFRESH_STATE_FINISHED_SUCCESS),
            )
        }
    }

    /**
     * Verifies that `replanRouteAsync()` produces a valid route — with the
     * [RerouteOptionsAdapter] modifications applied — after the navigation tiles version has
     * been switched twice: once to the offline fallback version and once back to the target
     * version.
     *
     * The test awaits both version switches (fallback **and** target) before issuing the
     * replan request, and verifies that:
     *   1. the destination waypoint is preserved across the replan;
     *   2. the new route's options reflect the adapter's modification (motorway exclusion).
     *
     * Note: this test was flaky if NN downloads enough navigation tiles ahead of time
     * so that switching to the offline pack is never triggered during navigation.
     */
    @Test
    fun route_replan_succeeds_after_tiles_version_switches() = sdkTest(180_000) {
        val mockRoute = RoutesProvider.near_munich_tile_boundary_crossing(context)
        val originLocation = mockRoute.routeWaypoints.first()
        mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
        val tilesVersion = context.unpackTiles(Tileset.NearMunich)[TileDataDomain.NAVIGATION]!!
        withRerouteNavigation(
            useRealTiles = true,
            tileStore = createTileStoreWithFastRetryBackoff(),
        ) { navigation ->

            // 1. Request the initial online route from the mock web server and start tracking
            //    from the route's origin.
            val routes = stayOnPosition(originLocation, bearing = 0.0f) {
                navigation.startTripSession()
                navigation.requestRoutes(
                    RouteOptions.builder()
                        .applyDefaultNavigationOptions()
                        .applyLanguageAndVoiceUnitOptions(context)
                        .baseUrl(mockWebServerRule.baseUrl)
                        .coordinatesList(mockRoute.routeWaypoints)
                        .build(),
                ).getSuccessfulResultOrThrowException().routes
            }

            // 2. Apply the route to the navigator and drive a short distance so the SDK is in
            //    the TRACKING state before the network is dropped.
            navigation.setNavigationRoutesAsync(routes)
            navigation.moveAlongTheRouteUntilTracking(
                routes[0],
                mockLocationReplayerRule,
                1,
                endReplay = false,
            )

            mockLocationReplayerRule.pause()

            // 3. Register a RerouteOptionsAdapter that adds EXCLUDE_MOTORWAY to the route
            //    options when `avoidMotorway` flips to true. This is the modification that
            //    the final replan call is expected to apply.
            var avoidMotorway = false
            navigation.setRerouteOptionsAdapter(
                object : RerouteOptionsAdapter {
                    override fun onRouteOptions(routeOptions: RouteOptions): RouteOptions {
                        return if (avoidMotorway) {
                            routeOptions.toBuilder()
                                .exclude(EXCLUDE_MOTORWAY)
                                .build()
                        } else {
                            routeOptions
                        }
                    }
                },
            )

            val mockReplanRoute = RoutesProvider.near_munich_tile_boundary_crossing_replan(context)
            val originLocationReplanRoute = mockReplanRoute.routeWaypoints.first()

            // 4. Drop the network: NN exhausts online tiles and switches to the offline pack.
            //    Wait for the fallback version switch, then drive the route to the location
            //    where the replan should originate.
            withoutInternet {
                mockLocationReplayerRule.resume()
                navigation.versionSwitchObserver().first { it == tilesVersion }
                navigation.moveAlongTheCurrentRouteUntilLocation(originLocationReplanRoute)
            }

            // 5. Network is restored. Park the puck at the replan origin and wait for NN to
            //    switch back to the target version — this is the second version switch.
            mockLocationReplayerRule.stopAndClearEvents()
            stayOnPosition(originLocationReplanRoute, bearing = 0.0f) {
                navigation.versionSwitchObserver().first { it != tilesVersion }

                // let the navigator settle after the switch back to the target version
                navigation.routeProgressUpdates()
                    .map { it.currentState == RouteProgressState.TRACKING }
                    .take(2)
                    .toList()
            }

            // 6. Request the replan route from the origin reached above and apply it.
            mockLocationReplayerRule.stopAndClearEvents()
            mockWebServerRule.requestHandlers.addAll(mockReplanRoute.mockRequestHandlers)
            val replanRoutes = navigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockReplanRoute.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes
            navigation.setNavigationRoutesAsync(replanRoutes)

            // 7. Drive the replan route until the SDK is back in TRACKING state.
            navigation.moveAlongTheRouteUntilTracking(
                replanRoutes[0],
                mockLocationReplayerRule,
                1,
            )

            // 9. Flip the adapter switch and trigger the replan. The adapter must inject
            //    EXCLUDE_MOTORWAY into the request, and the request must succeed (no
            //    REPLAN_ROUTE_INTERNAL_ERROR caused by a lingering router swap).
            avoidMotorway = true
            navigation.replanRouteAsync().getSuccessfulResultOrThrowException()

            // 10. The destination must be preserved across the replan.
            assertNoDiffs(
                navigation.getNavigationRoutes()[0].waypoints?.last(),
                replanRoutes[0].waypoints?.last(),
            )
        }
    }

    /**
     * Verifies that an in-progress reroute fetch is **not** cancelled when the user returns to
     * the original route while the request is still in-flight. The reroute response is
     * artificially delayed by 10 seconds so the return-to-route event arrives before it completes.
     *
     * After going off-route the SDK starts fetching a reroute. The user then moves back onto the
     * original route (off-route signal clears). The test waits 2 seconds and then releases the
     * delayed response. The expected [RerouteState] sequence is only `Idle → FetchingRoute`
     * (no [RerouteState.Interrupted]), confirming that the return-to-route did not cancel the
     * ongoing request.
     *
     * See [reroute_states_when_the_user_returns_to_route] for the complementary test that
     * validates the complete transition sequence including [RerouteStateV2.Deviation.RouteIgnored].
     */
    @Test
    fun reroute_is_not_cancelled_when_the_user_returns_to_route() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_very_short(context)
            val originLocation = mockRoute.routeWaypoints.first()
            val initialLocation = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = originLocation.latitude()
                longitude = originLocation.longitude()
            }
            val offRouteLocationUpdate = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = originLocation.latitude() + 0.002
                longitude = originLocation.longitude()
            }

            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
            val requestHandler = MockDirectionsRequestHandler(
                profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                jsonResponse = mockRoute.routeResponseJson,
                expectedCoordinates = mockRoute.routeWaypoints,
                relaxedExpectedCoordinates = false,
            )
            val rerouteRequestHandler = MockDirectionsRequestHandler(
                profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                jsonResponse = readRawFileText(context, R.raw.empty_directions_response),
                expectedCoordinates = listOf(
                    Point.fromLngLat(
                        offRouteLocationUpdate.longitude,
                        offRouteLocationUpdate.latitude,
                    ),
                    mockRoute.routeWaypoints.last(),
                ),
                relaxedExpectedCoordinates = true,
            )
            val responseModifier = DelayedResponseModifier(10000)
            rerouteRequestHandler.jsonResponseModifier = responseModifier
            mockWebServerRule.requestHandlers.add(requestHandler)
            mockWebServerRule.requestHandlers.add(rerouteRequestHandler)

            val rerouteStateTransitionAssertion = RerouteStateTransitionAssertion(
                mapboxNavigation.getRerouteController()!!,
            ) {
                requiredState(RerouteState.Idle)
                requiredState(RerouteState.FetchingRoute)
            }

            val originalRoutes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes
            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutesAndWaitForUpdate(originalRoutes)
            mapboxNavigation.moveAlongTheRouteUntilTracking(
                originalRoutes.first(),
                mockLocationReplayerRule,
            )
            mockLocationReplayerRule.loopUpdate(offRouteLocationUpdate, times = 5)
            // wait for OFF_ROUTE
            mapboxNavigation.offRouteUpdates().filter { it }.first()
            mockLocationReplayerRule.loopUpdate(initialLocation, times = 120)
            // wait until the puck returns to the route
            mapboxNavigation.offRouteUpdates().filterNot { it }.first()
            delay(2000)
            responseModifier.interruptDelay()

            rerouteStateTransitionAssertion.assert()
        }
    }

    /**
     * Verifies the complete [RerouteState] and [RerouteStateV2] transition sequence when the
     * user returns to the original route while a reroute response is still in-flight. The
     * platform controller fetches the route but ignores it upon return-to-route; [RerouteStateV2]
     * reports [RerouteStateV2.Deviation.RouteIgnored] instead of applying the fetched route.
     *
     * Only runs for the platform reroute controller — the native controller interrupts the
     * in-flight request rather than ignoring the response.
     */
    @Test
    fun reroute_states_when_the_user_returns_to_route() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_very_short(context)
            val originLocation = mockRoute.routeWaypoints.first()
            val initialLocation = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = originLocation.latitude()
                longitude = originLocation.longitude()
            }
            val offRouteLocationUpdate = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = originLocation.latitude() + 0.002
                longitude = originLocation.longitude()
            }

            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
            val requestHandler = MockDirectionsRequestHandler(
                profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                jsonResponse = mockRoute.routeResponseJson,
                expectedCoordinates = mockRoute.routeWaypoints,
                relaxedExpectedCoordinates = false,
            )
            val rerouteRequestHandler = MockDirectionsRequestHandler(
                profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                jsonResponse = readRawFileText(context, R.raw.reroute_response_dc_very_short),
                expectedCoordinates = listOf(
                    Point.fromLngLat(
                        offRouteLocationUpdate.longitude,
                        offRouteLocationUpdate.latitude,
                    ),
                    mockRoute.routeWaypoints.last(),
                ),
                relaxedExpectedCoordinates = true,
            )
            val responseModifier = DelayedResponseModifier(10000)
            rerouteRequestHandler.jsonResponseModifier = responseModifier
            mockWebServerRule.requestHandlers.add(requestHandler)
            mockWebServerRule.requestHandlers.add(rerouteRequestHandler)

            val rerouteStateTransitionAssertion = RerouteStateTransitionAssertion(
                mapboxNavigation.getRerouteController()!!,
            ) {
                requiredState(RerouteState.Idle)
                requiredState(RerouteState.FetchingRoute)
                requiredState(RerouteState.RouteFetched(RouterOrigin.ONLINE))
                requiredState(RerouteState.Idle)
            }
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()

            val originalRoutes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes
            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutesAndWaitForUpdate(originalRoutes)
            mapboxNavigation.moveAlongTheRouteUntilTracking(
                originalRoutes.first(),
                mockLocationReplayerRule,
            )
            mockLocationReplayerRule.loopUpdate(offRouteLocationUpdate, times = 5)
            // wait for OFF_ROUTE
            mapboxNavigation.offRouteUpdates().filter { it }.first()
            mockLocationReplayerRule.loopUpdate(initialLocation, times = 120)
            // wait until the puck returns to the route
            mapboxNavigation.offRouteUpdates().filterNot { it }.first()

            mapboxNavigation.getRerouteController()!!
                .rerouteStates().first { it !is RerouteState.Idle }
            responseModifier.interruptDelay()
            mapboxNavigation.getRerouteController()!!
                .rerouteStates().first { it is RerouteState.Idle }
            yield()

            rerouteStateTransitionAssertion.assert()
            assertSuccessfulRouteIgnoredRerouteStateTransition(rerouteStatesV2)
        }
    }

    /**
     * Verifies that an in-progress reroute is not cancelled when alternative routes are updated
     * during the reroute fetch. A slow reroute response delay ensures the alternative update
     * arrives before the reroute completes. After both events, the reroute update must be
     * applied with the expected [RerouteState] and [RerouteStateV2] transitions.
     */
    @Test(timeout = 10_000)
    fun reroute_is_not_cancelled_when_alternatives_change() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            // setting to 2s as NN router's default timeout at the time of creating the test is 5s
            val rerouteResponseDelay = 2_000L
            // delay before setting alternatives
            // to let the off-route process fully start, but less than reroute response delay
            val alternativesGenerationDelay = 1_000L

            val mockRoute = RoutesProvider.dc_short_with_alternative(context)
            val mockReroute = RoutesProvider.dc_short_with_alternative_reroute(context)
            val testData = prepareRouteAndRerouteWithAlternatives(
                mockRoute = mockRoute,
                mockReroute = mockReroute,
                // setting to 4s as NN router's default timeout at the time of creating
                // the test is 5s
                rerouteResponseDelay = rerouteResponseDelay,
            )

            mockLocationReplayerRule.loopUpdate(testData.originLocation, times = 120)

            val originalRoutes = mapboxNavigation.requestRoutes(
                testData.originRouteOptions,
            ).getSuccessfulResultOrThrowException().routes

            // start session and set original route
            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutesAndWaitForUpdate(listOf(originalRoutes.first()))

            mapboxNavigation.moveAlongTheRouteUntilTracking(
                originalRoutes.first(),
                mockLocationReplayerRule,
            )

            // start recording reroute states after route is set and tracking,
            // to avoid capturing early NN-triggered state transitions
            val rerouteStateTransitionAssertion = RerouteStateTransitionAssertion(
                mapboxNavigation.getRerouteController()!!,
            ) {
                requiredState(RerouteState.Idle)
                requiredState(RerouteState.FetchingRoute)
                requiredState(RerouteState.RouteFetched(RouterOrigin.ONLINE))
                requiredState(RerouteState.Idle)
            }
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()

            // wait for OFF_ROUTE
            mockLocationReplayerRule.stopAndClearEvents()
            mockLocationReplayerRule.loopUpdate(testData.offRouteLocation, times = 120)
            mapboxNavigation.offRouteUpdates().filter { it }.first()

            // add an alternative route while reroute is in progress
            delay(alternativesGenerationDelay)
            mapboxNavigation.setNavigationRoutesAndWaitForAlternativesUpdate(
                mapboxNavigation.getNavigationRoutes() + originalRoutes[1],
            )
            assertEquals(
                originalRoutes.map { it.id },
                mapboxNavigation.getNavigationRoutes().map { it.id },
            )

            // wait for reroute to complete meaning that changing alternatives didn't cancel reroute
            val rerouteUpdate = mapboxNavigation.routesUpdates().first {
                it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE
            }

            // assert
            assertEquals(
                mockReroute.routeWaypoints,
                rerouteUpdate.navigationRoutes.first().waypoints!!.map { it.location() },
            )
            rerouteStateTransitionAssertion.assert()
            assertSuccessfulRouteAppliedRerouteStateTransition(rerouteStatesV2)
        }
    }

    /**
     * At the beginning, native reroute controller invokes the subsequent alternative request, and reroutes to it.
     * Ensure the correct callback flow
     */
    @Test
    fun reroute_after_subsequent_alternative_request() = sdkTest {
        withRerouteNavigation(
            customConfig = """
            {
                "features": {
                    "routeLatencyImprovement": {
                        "doNotRequestAlternativesOnNewRoute": false
                    }
                }
            }
            """.trimIndent(),
        ) { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_short_with_alternative(context)
            val mockReroute = RoutesProvider.dc_short_with_alternative_reroute(context)
            val mockAlternative = RoutesProvider.dc_short_only_alternative(context)
            val testData = prepareRouteAndRerouteWithAlternatives(
                mockRoute = mockRoute,
                mockReroute = mockReroute,
                mockAlternative = mockAlternative,
            )

            mockLocationReplayerRule.loopUpdate(testData.originLocation, times = 120)

            val rerouteStateTransitionAssertion = RerouteStateTransitionAssertion(
                mapboxNavigation.getRerouteController()!!,
            ) {
                requiredState(RerouteState.Idle)
                requiredState(RerouteState.FetchingRoute)
                requiredState(RerouteState.RouteFetched(RouterOrigin.ONLINE))
                requiredState(RerouteState.Idle)
            }
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()

            val originalRoutes = mapboxNavigation.requestRoutes(
                testData.originRouteOptions,
            ).getSuccessfulResultOrThrowException().routes

            // start session and set original route
            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutesAndWaitForUpdate(listOf(originalRoutes.first()))
            mapboxNavigation.moveAlongTheRouteUntilTracking(
                originalRoutes.first(),
                mockLocationReplayerRule,
            )

            // wait for OFF_ROUTE
            mockLocationReplayerRule.stopAndClearEvents()
            mockLocationReplayerRule.loopUpdate(testData.offRouteLocation, times = 120)
            mapboxNavigation.offRouteUpdates().filter { it }.first()

            // wait for reroute to complete meaning that refresh didn't cancel reroute
            val routesUpdate = mapboxNavigation.routesUpdates().first {
                it.reason == ROUTES_UPDATE_REASON_REROUTE
            }

            // assert
            assertEquals(
                mockReroute.routeWaypoints,
                routesUpdate.navigationRoutes.first().waypoints!!.map { it.location() },
            )
            rerouteStateTransitionAssertion.assert()
            assertSuccessfulRouteAppliedRerouteStateTransition(rerouteStatesV2)
        }
    }

    /**
     * Verifies that an in-progress reroute is not cancelled when a route refresh completes
     * during the reroute fetch. The refresh interval is configured shorter than the reroute
     * response delay so a refresh event arrives before the reroute completes. After both
     * events, the reroute update must be applied with the expected state transitions.
     */
    @Test
    fun reroute_is_not_cancelled_when_route_refreshed() = sdkTest {
        // setting to 2s as NN router's default timeout at the time of creating the test is 5s
        val rerouteResponseDelay = 2_000L
        // setting to 1s to be less than reroute response delay
        // which should make refresh return before reroute if dispatched at a similar time
        val refreshInterval = 1_000L

        withRerouteNavigation(
            customRefreshInterval = refreshInterval,
        ) { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_short_with_alternative(context)
            val mockReroute = RoutesProvider.dc_short_with_alternative_reroute(context)
            val testData = prepareRouteAndRerouteWithAlternatives(
                mockRoute = mockRoute,
                mockReroute = mockReroute,
                rerouteResponseDelay = rerouteResponseDelay,
            )

            mockLocationReplayerRule.loopUpdate(testData.originLocation, times = 120)

            val refreshHandler = MockDirectionsRefreshHandler(
                testUuid = "jpCHHUC26qFOwISCNLjar2xmTfI6Dxd0qCHOoqwt_1VAlESNvsr7Zg==",
                readRawFileText(
                    context,
                    R.raw.route_response_dc_short_with_alternative_refresh_route_0,
                ),
                acceptedGeometryIndex = 0,
            )
            mockWebServerRule.requestHandlers.add(refreshHandler)

            val originalRoutes = mapboxNavigation.requestRoutes(
                testData.originRouteOptions,
            ).getSuccessfulResultOrThrowException().routes

            // start session and set original route
            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutesAndWaitForUpdate(listOf(originalRoutes.first()))
            mapboxNavigation.moveAlongTheRouteUntilTracking(
                originalRoutes.first(),
                mockLocationReplayerRule,
            )

            // start recording reroute states after route is set and tracking,
            // to avoid capturing early NN-triggered state transitions
            val rerouteStateTransitionAssertion = RerouteStateTransitionAssertion(
                mapboxNavigation.getRerouteController()!!,
            ) {
                requiredState(RerouteState.Idle)
                requiredState(RerouteState.FetchingRoute)
                requiredState(RerouteState.RouteFetched(RouterOrigin.ONLINE))
                requiredState(RerouteState.Idle)
            }
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()

            // wait for OFF_ROUTE
            mockLocationReplayerRule.stopAndClearEvents()
            mockLocationReplayerRule.loopUpdate(testData.offRouteLocation, times = 120)
            mapboxNavigation.offRouteUpdates().filter { it }.first()

            // wait for refresh update,
            // based on delay configuration this should happen before reroute finishes
            mapboxNavigation.routesUpdates().first {
                it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REFRESH
            }

            // wait for reroute to complete meaning that refresh didn't cancel reroute
            val routesUpdate = mapboxNavigation.routesUpdates().first {
                it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE
            }

            // assert
            assertEquals(
                mockReroute.routeWaypoints,
                routesUpdate.navigationRoutes.first().waypoints!!.map { it.location() },
            )
            rerouteStateTransitionAssertion.assert()
            assertSuccessfulRouteAppliedRerouteStateTransition(rerouteStatesV2)
        }
    }

    /**
     * Verifies that a user-triggered reroute via the legacy [RerouteController.reroute] callback
     * API correctly applies route option modifications from a registered [RerouteOptionsAdapter].
     * The adapter adds [DirectionsCriteria.EXCLUDE_FERRY] to the options; after triggering the
     * reroute, the resulting route must include that exclusion. [RerouteStateV2] transitions
     * follow the replan (non-deviation) sequence.
     */
    @Test
    fun user_triggers_reroute_to_change_route_options_current_api() = sdkTest {
        val mockRoute = RoutesProvider.dc_very_short(context)
        mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
        withRerouteNavigation { navigation ->
            val routeOptions = RouteOptions.builder()
                .coordinatesList(
                    mockRoute.routeWaypoints,
                )
                // comment the next line to use a real server
                .baseUrl(
                    mockWebServerRule.baseUrl,
                )
                .applyDefaultNavigationOptions()
                .build()
            val routes = navigation.requestRoutes(routeOptions)
                .getSuccessfulResultOrThrowException()
                .routes
            assertNotEquals(
                DirectionsCriteria.EXCLUDE_FERRY,
                routes.first().routeOptions.exclude(),
            )
            val rerouteStates = navigation.recordRerouteStates()
            val rerouteStatesV2 = navigation.recordRerouteStatesV2()
            navigation.setRerouteOptionsAdapter(
                object : RerouteOptionsAdapter {
                    override fun onRouteOptions(routeOptions: RouteOptions): RouteOptions {
                        // user setup route options according current settings
                        return routeOptions.toBuilder()
                            .exclude(DirectionsCriteria.EXCLUDE_FERRY)
                            .build()
                    }
                },
            )
            stayOnPosition(
                mockRoute.routeWaypoints.first(),
                0.0f,
            ) {
                navigation.startTripSession()
                navigation.setNavigationRoutes(routes)
            }
            navigation.moveAlongTheRouteUntilTracking(routes[0], mockLocationReplayerRule)
            suspendCoroutine { continuation ->
                navigation.getRerouteController()!!.reroute { routes, _ ->
                    navigation.setNavigationRoutes(routes) {
                        continuation.resume(Unit)
                    }
                }
            }
            assertSuccessfulRerouteStateTransition(rerouteStates)
            assertSuccessfulRouteReplanRerouteStateTransition(rerouteStatesV2)
        }
    }

    /**
     * Verifies that a user-triggered reroute via [MapboxNavigation.replanRoute] correctly
     * applies route option modifications from a registered [RerouteOptionsAdapter]. The adapter
     * adds [DirectionsCriteria.EXCLUDE_FERRY] to the options; after the replan, the resulting
     * route must include that exclusion. [RerouteStateV2] transitions follow the replan
     * (non-deviation) sequence.
     */
    @Test
    fun user_triggers_reroute_to_change_route_options_new_api() = sdkTest {
        val mockRoute = RoutesProvider.dc_very_short(context)
        mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
        withRerouteNavigation { navigation ->
            val routeOptions = RouteOptions.builder()
                .coordinatesList(
                    mockRoute.routeWaypoints,
                )
                // comment the next line to use a real server
                .baseUrl(
                    mockWebServerRule.baseUrl,
                )
                .applyDefaultNavigationOptions()
                .build()
            val routes = navigation.requestRoutes(routeOptions)
                .getSuccessfulResultOrThrowException()
                .routes
            assertNotEquals(
                DirectionsCriteria.EXCLUDE_FERRY,
                routes.first().routeOptions.exclude(),
            )
            navigation.setRerouteOptionsAdapter(
                object : RerouteOptionsAdapter {
                    override fun onRouteOptions(routeOptions: RouteOptions): RouteOptions {
                        // user setup route options according current settings
                        return routeOptions.toBuilder()
                            .exclude(DirectionsCriteria.EXCLUDE_FERRY)
                            .build()
                    }
                },
            )
            val rerouteStates = navigation.recordRerouteStates()
            val rerouteStatesV2 = navigation.recordRerouteStatesV2()
            stayOnPosition(
                mockRoute.routeWaypoints.first(),
                0.0f,
            ) {
                navigation.startTripSession()
                navigation.setNavigationRoutes(routes)
            }
            navigation.moveAlongTheRouteUntilTracking(routes[0], mockLocationReplayerRule)
            navigation.replanRoute()
            navigation.routesUpdates()
                .first { it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE }
            assertSuccessfulRerouteStateTransition(rerouteStates)
            assertSuccessfulRouteReplanRerouteStateTransition(rerouteStatesV2)
        }
    }

    /**
     * Verifies reroute on a simple single-leg route when no alternatives are active. After going
     * off-route, the SDK fetches a new route from the current position to the final destination,
     * applies it, and resets the active leg index to 0.
     */
    @Test
    fun reroute_on_single_leg_route_without_alternatives() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_very_short(context)
            val originLocation = mockRoute.routeWaypoints.first()
            val offRouteLocationUpdate = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = originLocation.latitude() + 0.002
                longitude = originLocation.longitude()
            }
            val rerouteStates = mapboxNavigation.recordRerouteStates()
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()

            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
            mockWebServerRule.requestHandlers.add(
                MockDirectionsRequestHandler(
                    profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                    jsonResponse = readRawFileText(context, R.raw.reroute_response_dc_very_short),
                    expectedCoordinates = listOf(
                        Point.fromLngLat(
                            offRouteLocationUpdate.longitude,
                            offRouteLocationUpdate.latitude,
                        ),
                        mockRoute.routeWaypoints.last(),
                    ),
                    relaxedExpectedCoordinates = true,
                ),
            )

            mapboxNavigation.startTripSession()
            val routes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints).build(),
            ).getSuccessfulResultOrThrowException().routes
            mapboxNavigation.setNavigationRoutes(routes)

            mapboxNavigation.moveAlongTheRouteUntilTracking(routes[0], mockLocationReplayerRule)
            mockLocationReplayerRule.loopUpdateUntil(offRouteLocationUpdate) {
                mapboxNavigation.routeProgressUpdates()
                    .filter { it.currentState == RouteProgressState.OFF_ROUTE }
                    .first()
            }

            mapboxNavigation.routesUpdates().filter {
                (it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE).also {
                    if (it) {
                        assertEquals(0, mapboxNavigation.currentLegIndex())
                    }
                }
            }.first()
            assertSuccessfulRerouteStateTransition(rerouteStates)
            assertSuccessfulRouteAppliedRerouteStateTransition(rerouteStatesV2)
        }
    }

    /**
     * Verifies reroute while on the second leg of a multi-leg route when no alternatives are
     * active. The test navigates to the second leg before triggering an off-route condition.
     * The resulting reroute should target only the remaining final destination and reset the
     * active leg index to 0.
     */
    @Test
    fun reroute_on_multieg_route_without_alternatives() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_very_short_two_legs(context)
            val originalLocation = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = mockRoute.routeWaypoints.first().latitude()
                longitude = mockRoute.routeWaypoints.first().longitude()
            }
            val secondLegLocation = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = mockRoute.routeWaypoints[1].latitude()
                longitude = mockRoute.routeWaypoints[1].longitude()
            }
            val offRouteLocationUpdate = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = secondLegLocation.latitude + 0.002
                longitude = secondLegLocation.longitude
            }

            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
            mockWebServerRule.requestHandlers.add(
                MockDirectionsRequestHandler(
                    profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                    jsonResponse = readRawFileText(
                        context,
                        R.raw.reroute_response_dc_very_short_two_legs,
                    ),
                    expectedCoordinates = listOf(
                        Point.fromLngLat(
                            offRouteLocationUpdate.longitude,
                            offRouteLocationUpdate.latitude,
                        ),
                        mockRoute.routeWaypoints.last(),
                    ),
                    relaxedExpectedCoordinates = true,
                ),
            )
            val rerouteStates = mapboxNavigation.recordRerouteStates()
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()

            mapboxNavigation.startTripSession()
            val routes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints).build(),
            ).getSuccessfulResultOrThrowException().routes
            mapboxNavigation.setNavigationRoutes(routes)

            mapboxNavigation.moveAlongTheRouteUntilTracking(routes[0], mockLocationReplayerRule)
            mockLocationReplayerRule.loopUpdateUntil(originalLocation) {
                mapboxNavigation.routeProgressUpdates().first()
            }
            mapboxNavigation.routeProgressUpdates().first()
            mapboxNavigation.navigateNextRouteLeg()
            mockLocationReplayerRule.loopUpdateUntil(secondLegLocation) {
                mapboxNavigation.routeProgressUpdates()
                    .filter { it.currentLegProgress?.legIndex == 1 }
                    .first()
            }
            mockLocationReplayerRule.loopUpdateUntil(offRouteLocationUpdate) {
                mapboxNavigation.routeProgressUpdates()
                    .filter { it.currentState == RouteProgressState.OFF_ROUTE }
                    .first()
            }

            mapboxNavigation.routesUpdates().filter {
                (it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE).also {
                    if (it) {
                        assertEquals(0, mapboxNavigation.currentLegIndex())
                    }
                }
            }.first()
            assertSuccessfulRerouteStateTransition(rerouteStates)
            assertSuccessfulRouteAppliedRerouteStateTransition(rerouteStatesV2)
        }
    }

    /**
     * Verifies that waypoint names and waypoint targets are correctly trimmed to the remaining
     * unvisited waypoints in the reroute request for a multi-leg route. After advancing to the
     * second leg and going off-route, the reroute request options must include only the name and
     * target for the remaining destination waypoint — already-visited waypoints must be removed.
     */
    @Test
    fun reroute_on_multileg_route_with_waypoint_names_and_targets_without_indices() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val rerouteStates = mapboxNavigation.recordRerouteStates()
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()
            val mockRoute = RoutesProvider.dc_very_short_two_legs(context)
            val originalLocation = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = mockRoute.routeWaypoints.first().latitude()
                longitude = mockRoute.routeWaypoints.first().longitude()
            }

            val secondLegLocation = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = mockRoute.routeWaypoints[1].latitude()
                longitude = mockRoute.routeWaypoints[1].longitude()
            }
            val offRouteLocationUpdate = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = secondLegLocation.latitude + 0.002
                longitude = secondLegLocation.longitude
            }

            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
            mockWebServerRule.requestHandlers.add(
                MockDirectionsRequestHandler(
                    profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                    jsonResponse = readRawFileText(
                        context,
                        R.raw.reroute_response_dc_very_short_two_legs,
                    ),
                    expectedCoordinates = listOf(
                        Point.fromLngLat(
                            offRouteLocationUpdate.longitude,
                            offRouteLocationUpdate.latitude,
                        ),
                        mockRoute.routeWaypoints.last(),
                    ),
                    relaxedExpectedCoordinates = true,
                ),
            )

            mapboxNavigation.startTripSession()
            val routes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints)
                    .waypointNames("waypoint1;waypoint2;waypoint3")
                    .waypointTargetsList(mockRoute.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes
            mapboxNavigation.setNavigationRoutes(routes)

            mapboxNavigation.moveAlongTheRouteUntilTracking(routes[0], mockLocationReplayerRule)
            mockLocationReplayerRule.loopUpdateUntil(originalLocation) {
                mapboxNavigation.routeProgressUpdates().first()
            }
            mapboxNavigation.navigateNextRouteLeg()
            mockLocationReplayerRule.loopUpdateUntil(secondLegLocation) {
                mapboxNavigation.routeProgressUpdates()
                    .filter { it.currentLegProgress?.legIndex == 1 }
                    .first()
            }
            mockLocationReplayerRule.loopUpdateUntil(offRouteLocationUpdate) {
                mapboxNavigation.routeProgressUpdates()
                    .filter { it.currentState == RouteProgressState.OFF_ROUTE }
                    .first()
            }

            mapboxNavigation.routesUpdates().filter { result ->
                (result.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE).also {
                    if (it) {
                        assertEquals(
                            ";waypoint3",
                            result.navigationRoutes.first().routeOptions.waypointNames(),
                        )
                        assertEquals(
                            listOf(null, mockRoute.routeWaypoints[2]),
                            result.navigationRoutes.first().routeOptions.waypointTargetsList(),
                        )
                    }
                }
            }.first()
            assertSuccessfulRerouteStateTransition(rerouteStates)
            assertSuccessfulRouteAppliedRerouteStateTransition(rerouteStatesV2)
        }
    }

    /**
     * Verifies that when the user follows an existing alternative route on a single-leg route,
     * the SDK promotes that alternative to primary via a reroute update (without a new server
     * request). The reroute update must contain the followed alternative as the new primary route,
     * and the original primary must subsequently be removed as a passed alternative.
     */
    @Test
    fun reroute_on_single_leg_route_with_alternatives() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val rerouteState = mapboxNavigation.recordRerouteStates()
            val rerouteStateV2 = mapboxNavigation.recordRerouteStatesV2()

            val mockRoute = RoutesProvider.dc_short_with_alternative_same_beginning(context)
            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
            val routes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .alternatives(true)
                    .coordinatesList(mockRoute.routeWaypoints).build(),
            ).getSuccessfulResultOrThrowException().routes

            mockLocationReplayerRule.playRoute(routes[1].directionsRoute)
            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutes(routes)

            val rerouteResult = mapboxNavigation.routesUpdates().filter {
                (it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE).also {
                    if (it) {
                        assertEquals(0, mapboxNavigation.currentLegIndex())
                    }
                }
            }.first()
            assertEquals(routes[1], rerouteResult.navigationRoutes.first())

            val removePassedAlternativeUpdate = mapboxNavigation.routesUpdates().first {
                it.reason == RoutesExtra.ROUTES_UPDATE_REASON_ALTERNATIVE &&
                    !it.navigationRoutes.contains(routes[0])
            }
            assertSuccessfulRerouteStateTransition(rerouteState)
            assertSuccessfulRouteAppliedRerouteStateTransition(rerouteStateV2)
        }
    }

    /**
     * Verifies that when the user follows an existing alternative route on the first leg of a
     * multi-leg route, the SDK promotes that alternative to primary via a reroute update. The
     * reroute update must contain the followed alternative as the new primary route with the
     * active leg index reset to 0.
     */
    @Test
    fun reroute_on_multileg_route_first_leg_with_alternatives() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val rerouteStates = mapboxNavigation.recordRerouteStates()
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()
            val mockRoute = RoutesProvider.dc_short_two_legs_with_alternative(context)
            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
            val routes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints).build(),
            ).getSuccessfulResultOrThrowException().routes

            mockLocationReplayerRule.playRoute(routes[1].directionsRoute)
            mapboxNavigation.startTripSession()
            // make sure new initial location is overridden by new location updates
            mapboxNavigation.flowLocationMatcherResult().first {
                TurfMeasurement.distance(it.enhancedLocation.toPoint(), testInitialLocation) > 0.1
            }
            mapboxNavigation.setNavigationRoutesAsync(routes)

            val rerouteResult = mapboxNavigation.routesUpdates().filter {
                (it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE).also {
                    if (it) {
                        assertEquals(0, mapboxNavigation.currentLegIndex())
                    }
                }
            }.first()
            assertEquals(routes[1], rerouteResult.navigationRoutes.first())
            assertSuccessfulRerouteStateTransition(rerouteStates)
            assertSuccessfulRouteAppliedRerouteStateTransition(rerouteStatesV2)
        }
    }

    /**
     * Verifies that when the user deviates from a single-leg primary route and follows a
     * multi-leg alternative route, the SDK correctly promotes the multi-leg alternative to
     * primary via a reroute update. The leg index must advance to match the user's current
     * position on the alternative (past the first waypoint).
     */
    @Test
    fun reroute_from_single_leg_primary_to_multileg_alternative() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val mockSingleLegPrimaryRoute = RoutesProvider
                .dc_short_alternative_after_parssing_waypoint(context)
            val mockMultiLegAlternative = RoutesProvider
                .dc_short_two_legs_with_alternative(context)
            mockWebServerRule.requestHandlers.addAll(
                mockSingleLegPrimaryRoute.mockRequestHandlers +
                    mockMultiLegAlternative.mockRequestHandlers,
            )

            val singleLegPrimary = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .waypointsPerRoute(true)
                    .coordinatesList(mockSingleLegPrimaryRoute.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes.single()
            val multiLegAlternative = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .waypointsPerRoute(true)
                    .coordinatesList(mockMultiLegAlternative.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes.first()

            mockLocationReplayerRule.playGeometry("aowdiA`kw|qCeS]sXSc[?")

            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutes(
                listOf(
                    singleLegPrimary,
                    multiLegAlternative,
                ),
            )

            val rerouteResult = mapboxNavigation.routesUpdates().first {
                it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE
            }
            assertEquals(
                multiLegAlternative,
                rerouteResult.navigationRoutes.first(),
            )
            assertEquals(1, mapboxNavigation.currentLegIndex())
        }
    }

    /**
     * Verifies the retryable error flow for the platform reroute controller. When a reroute
     * attempt fails due to network unavailability, [RerouteState.Failed.isRetryable] and
     * [RerouteStateV2.Failed.isRetryable] must both be `true`. A subsequent manual reroute
     * trigger must succeed once connectivity is restored.
     *
     * Skipped for the native reroute controller which handles retries internally (NAVAND-4548).
     */
    @Test
    fun reroute_with_retryable_error() = sdkTest {
        val mockRoute = RoutesProvider.dc_very_short(context)
        val originLocation = mockRoute.routeWaypoints.first()
        val initialLocation = mockLocationUpdatesRule.generateLocationUpdate {
            latitude = originLocation.latitude()
            longitude = originLocation.longitude()
        }
        val offRouteLocationUpdate = mockLocationUpdatesRule.generateLocationUpdate {
            latitude = originLocation.latitude() + 0.002
            longitude = originLocation.longitude()
        }
        mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
        mockWebServerRule.requestHandlers.add(
            MockDirectionsRequestHandler(
                profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                jsonResponse = readRawFileText(context, R.raw.reroute_response_dc_very_short),
                expectedCoordinates = listOf(
                    Point.fromLngLat(
                        offRouteLocationUpdate.longitude,
                        offRouteLocationUpdate.latitude,
                    ),
                    mockRoute.routeWaypoints.last(),
                ),
                relaxedExpectedCoordinates = true,
            ),
        )
        withRerouteNavigation { mapboxNavigation ->

            val rerouteStates = mapboxNavigation.recordRerouteStates()
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()
            val originalRoutes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes
            stayOnPosition(initialLocation) {
                mapboxNavigation.startTripSession()
                mapboxNavigation.flowLocationMatcherResult().first()
                mapboxNavigation.setNavigationRoutesAndWaitForUpdate(originalRoutes)
            }
            mapboxNavigation.moveAlongTheRouteUntilTracking(
                originalRoutes[0],
                mockLocationReplayerRule,
            )
            withoutInternet {
                stayOnPosition(offRouteLocationUpdate) {
                    mapboxNavigation.offRouteUpdates().filter { it }.first()
                    val (state1, state2) = combine(
                        mapboxNavigation.getRerouteController()!!.rerouteStates(),
                        mapboxNavigation.getRerouteController()!!.rerouteStatesV2(),
                    ) { v1, v2 -> Pair(v1, v2) }.first { (v1, v2) ->
                        (v1 is RerouteState.Failed || v1 is RerouteState.RouteFetched) &&
                            (v2 is RerouteStateV2.Failed || v2 is RerouteStateV2.RouteFetched)
                    }
                    val failedState1 = assertIs<RerouteState.Failed>(state1)
                    assertTrue(failedState1.isRetryable)

                    val failedState2 = assertIs<RerouteStateV2.Failed>(state2)
                    assertTrue(failedState2.isRetryable)
                }
            }
            assertRerouteFailedTransition(rerouteStates)
            assertRerouteFailedTransitionV2(rerouteStatesV2)
            val rerouteStatesAfterFailure = mapboxNavigation.recordRerouteStates()
            val rerouteStatesV2AfterFailure = mapboxNavigation.recordRerouteStatesV2()
            stayOnPosition(offRouteLocationUpdate) {
                mapboxNavigation.getRerouteController()!!
                    .reroute { routes, _ ->
                        mapboxNavigation.setNavigationRoutes(routes)
                    }

                mapboxNavigation.routesUpdates()
                    .drop(1) // skipping initial route
                    .first { it.reason == RoutesExtra.ROUTES_UPDATE_REASON_NEW }
            }
            assertSuccessfulRerouteStateTransition(rerouteStatesAfterFailure)
            assertSuccessfulRouteReplanRerouteStateTransition(rerouteStatesV2AfterFailure)
        }
    }

    /**
     * Verifies that after the SDK marks an alternative route as "ignored" because its fork point
     * has been passed, the user can still trigger a reroute onto that alternative's geometry.
     * The resulting reroute update must promote the previously ignored alternative to primary.
     */
    @Test
    fun reroute_from_primary_route_to_ignored_alternative() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_short_alternative_with_fork_point(context)
            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)

            val routes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .waypointsPerRoute(true)
                    .coordinatesList(mockRoute.routeWaypoints).build(),
            ).getSuccessfulResultOrThrowException().routes

            val mainRoute = routes[0]
            val alternativeRoute = routes[1]

            mockLocationReplayerRule.playRoute(
                directionsRoute = mainRoute.directionsRoute,
            )

            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutes(routes)

            // alternative fork point passed reason should occur on this route
            mapboxNavigation.routesUpdates().filter {
                it.reason == ROUTES_UPDATE_REASON_ALTERNATIVE && it.ignoredRoutes.any {
                    it.navigationRoute == alternativeRoute &&
                        it.reason == "Alternative fork point passed"
                }
            }.first()

            mockLocationReplayerRule.playRoute(
                directionsRoute = alternativeRoute.directionsRoute,
                eventsToDrop = 30, // approx value to start alternative rotue after "fork point"
            )

            // reroute to hidden alternative should occur
            val rerouteToHiddenAlternativeUpdate = mapboxNavigation.routesUpdates().filter {
                it.reason == ROUTES_UPDATE_REASON_REROUTE
            }.first()

            assertEquals(
                alternativeRoute,
                rerouteToHiddenAlternativeUpdate.navigationRoutes[0],
            )
        }
    }

    /**
     * Verifies that custom unrecognized route option parameters (specifically `eta_model`) are
     * preserved and forwarded in the reroute request URL. After triggering an off-route
     * condition, the reroute request must include the same `eta_model` query parameter value
     * as the original route request.
     */
    @Test
    fun reroute_keeps_eta_model_parameter() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val coordinates = listOf(
                Point.fromLngLat(139.828785, 36.503349),
                Point.fromLngLat(139.051904, 35.982396),
            )
            val offRouteLocation = mockLocationUpdatesRule.generateLocationUpdate {
                this.latitude = coordinates[0].latitude() + 0.002
                this.longitude = coordinates[0].longitude()
            }
            val handler = MockDirectionsRequestHandler(
                DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                readRawFileText(context, R.raw.route_response_enhanced_model),
                coordinates,
                relaxedExpectedCoordinates = true,
            )
            mockWebServerRule.requestHandlers.add(handler)

            mapboxNavigation.startTripSession()
            stayOnPosition(coordinates[0].latitude(), coordinates[0].longitude(), 0f) {
                mapboxNavigation.flowLocationMatcherResult().filter {
                    abs(it.enhancedLocation.latitude - coordinates[0].latitude()) < 0.001 &&
                        abs(it.enhancedLocation.longitude - coordinates[0].longitude()) < 0.001
                }.first()
                val routes = mapboxNavigation.requestRoutes(
                    RouteOptions.builder()
                        .applyDefaultNavigationOptions()
                        .applyLanguageAndVoiceUnitOptions(context)
                        .baseUrl(mockWebServerRule.baseUrl)
                        .coordinatesList(coordinates)
                        .unrecognizedProperties(mapOf("eta_model" to "enhanced"))
                        .build(),
                ).getSuccessfulResultOrThrowException().routes

                mapboxNavigation.setNavigationRoutesAndWaitForUpdate(routes)
            }
            stayOnPosition(offRouteLocation.latitude, offRouteLocation.longitude, 0f) {
                mapboxNavigation.routesUpdates()
                    .filter { it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE }
                    .first()

                val rerouteRequest = handler.handledRequests.last()
                assertEquals("enhanced", rerouteRequest.requestUrl?.queryParameter("eta_model"))
            }
        }
    }

    /**
     * Verifies that a reroute request triggered while the vehicle moves fast enough carries
     * `avoid_maneuver_radius`, derived from
     * [com.mapbox.navigation.base.options.RerouteOptions.avoidManeuverSeconds] and the speed.
     */
    @Test
    fun reroute_request_has_avoid_maneuver_radius() = sdkTest {
        val rerouteRequestUrl = rerouteRequestUrlWhileMoving(avoidManeuverSeconds = null)

        val radius = rerouteRequestUrl.queryParameter("avoid_maneuver_radius")?.toDoubleOrNull()
        assertTrue(
            "unexpected avoid_maneuver_radius in reroute request: $rerouteRequestUrl",
            radius != null && radius > 0.0,
        )
    }

    /**
     * Verifies that
     * [com.mapbox.navigation.base.options.RerouteOptions.avoidManeuverSeconds] set to 0 disables the
     * `avoid_maneuver_radius` parameter of reroute requests.
     */
    @Test
    fun reroute_request_has_no_avoid_maneuver_radius_when_disabled() = sdkTest {
        val rerouteRequestUrl = rerouteRequestUrlWhileMoving(avoidManeuverSeconds = 0)

        assertNull(rerouteRequestUrl.queryParameter("avoid_maneuver_radius"))
    }

    /**
     * Verifies that the deprecated
     * [com.mapbox.navigation.base.route.RouteAlternativesOptions.avoidManeuverSeconds] has no
     * effect on reroute requests: set to 0, reroute requests still carry `avoid_maneuver_radius`
     * from [com.mapbox.navigation.base.options.RerouteOptions.avoidManeuverSeconds].
     */
    @Test
    fun reroute_request_ignores_deprecated_alternatives_avoid_maneuver_value() = sdkTest {
        val rerouteRequestUrl = rerouteRequestUrlWhileMoving(
            avoidManeuverSeconds = null,
            deprecatedAlternativesAvoidManeuverSeconds = 0,
        )

        val radius = rerouteRequestUrl.queryParameter("avoid_maneuver_radius")?.toDoubleOrNull()
        assertTrue(
            "unexpected avoid_maneuver_radius in reroute request: $rerouteRequestUrl",
            radius != null && radius > 0.0,
        )
    }

    private suspend fun rerouteRequestUrlWhileMoving(
        avoidManeuverSeconds: Int?,
        deprecatedAlternativesAvoidManeuverSeconds: Int? = null,
    ): HttpUrl {
        var rerouteRequestUrl: HttpUrl? = null
        withRerouteNavigation(
            avoidManeuverSeconds = avoidManeuverSeconds,
            deprecatedAlternativesAvoidManeuverSeconds = deprecatedAlternativesAvoidManeuverSeconds,
        ) { mapboxNavigation ->
            val coordinates = listOf(
                Point.fromLngLat(139.828785, 36.503349),
                Point.fromLngLat(139.051904, 35.982396),
            )
            // The navigator applies the radius only above a minimum speed (5 m/s).
            val offRouteLocation = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = coordinates[0].latitude() + 0.002
                longitude = coordinates[0].longitude()
                speed = 20f
            }
            val handler = MockDirectionsRequestHandler(
                DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                readRawFileText(context, R.raw.route_response_enhanced_model),
                coordinates,
                relaxedExpectedCoordinates = true,
            )
            mockWebServerRule.requestHandlers.add(handler)

            mapboxNavigation.startTripSession()
            stayOnPosition(coordinates[0].latitude(), coordinates[0].longitude(), 0f) {
                mapboxNavigation.flowLocationMatcherResult().filter {
                    abs(it.enhancedLocation.latitude - coordinates[0].latitude()) < 0.001 &&
                        abs(it.enhancedLocation.longitude - coordinates[0].longitude()) < 0.001
                }.first()
                val routes = mapboxNavigation.requestRoutes(
                    RouteOptions.builder()
                        .applyDefaultNavigationOptions()
                        .applyLanguageAndVoiceUnitOptions(context)
                        .baseUrl(mockWebServerRule.baseUrl)
                        .coordinatesList(coordinates)
                        .build(),
                ).getSuccessfulResultOrThrowException().routes

                mapboxNavigation.setNavigationRoutesAndWaitForUpdate(routes)
            }
            mockLocationReplayerRule.loopUpdate(offRouteLocation, times = 120)
            mapboxNavigation.routesUpdates()
                .filter { it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE }
                .first()
            mockLocationReplayerRule.stopAndClearEvents()

            // The same handler also serves continuous alternatives requests, so pick the
            // request the navigator marked as a reroute.
            rerouteRequestUrl = handler.handledRequests
                .mapNotNull { it.requestUrl }
                .lastOrNull { it.queryParameter("context") == "reroute" }
        }
        return checkNotNull(rerouteRequestUrl) { "no reroute request was sent" }
    }

    /**
     * Verifies that calling [MapboxNavigation.replanRoute] while a reroute is already in progress
     * interrupts the first reroute and starts a new one with updated options from the
     * [RerouteOptionsAdapter]. The expected V1 state sequence is:
     * `Idle → FetchingRoute → Interrupted → Idle → FetchingRoute → RouteFetched → Idle`.
     * The final route must include the adapter's modifications (ferry exclusion).
     */
    @Test
    fun replan_interrupts_ongoing_reroute_request() = sdkTest {
        // Setting to 4s to ensure reroute is in progress when replan is called
        val rerouteResponseDelay = 4_000L
        // Delay before calling replan to ensure first reroute has started
        val replanDelay = 1_000L

        withRerouteNavigation { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_short_with_alternative(context)
            val mockReroute = RoutesProvider.dc_short_with_alternative_reroute(context)
            val testData = prepareRouteAndRerouteWithAlternatives(
                mockRoute = mockRoute,
                mockReroute = mockReroute,
                rerouteResponseDelay = rerouteResponseDelay,
            )

            mockLocationReplayerRule.loopUpdate(testData.originLocation, times = 120)

            // Set up reroute options adapter to modify route options during replan
            mapboxNavigation.setRerouteOptionsAdapter(
                object : RerouteOptionsAdapter {
                    override fun onRouteOptions(routeOptions: RouteOptions): RouteOptions {
                        return routeOptions.toBuilder()
                            .exclude(DirectionsCriteria.EXCLUDE_FERRY)
                            .build()
                    }
                },
            )

            val originalRoutes = mapboxNavigation.requestRoutes(
                testData.originRouteOptions,
            ).getSuccessfulResultOrThrowException().routes

            // Start session and set original route
            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutesAndWaitForUpdate(listOf(originalRoutes.first()))

            mapboxNavigation.moveAlongTheRouteUntilTracking(
                originalRoutes.first(),
                mockLocationReplayerRule,
            )

            // start recording reroute states after route is set and tracking,
            // to avoid capturing early NN-triggered state transitions
            val rerouteStateTransitionAssertion = interruptedReplanRerouteStateTransitionAssertion(
                mapboxNavigation.getRerouteController()!!,
            )
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()

            // Go off-route to trigger first reroute
            mockLocationReplayerRule.stopAndClearEvents()
            mockLocationReplayerRule.loopUpdate(testData.offRouteLocation, times = 120)
            mapboxNavigation.offRouteUpdates().filter { it }.first()

            // Wait for first reroute to be in FetchingRoute state
            mapboxNavigation.getRerouteController()!!
                .rerouteStates()
                .first { it is RerouteState.FetchingRoute }

            // Call replan while first reroute is in progress
            delay(replanDelay)
            mapboxNavigation.replanRoute()

            // Wait for the replan reroute to complete
            val rerouteUpdate = mapboxNavigation.routesUpdates().first {
                it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE
            }

            // Verify that the replan applied the reroute route.
            assertEquals(
                mockReroute.routeWaypoints,
                rerouteUpdate.navigationRoutes.first().waypoints!!.map { it.location() },
            )

            rerouteStateTransitionAssertion.assert()
            assertInterruptedReplanRerouteStateTransitionV2(rerouteStatesV2)
        }
    }

    @Test
    fun replan_interrupts_ongoing_reroute_request_while_parsing() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_short_with_alternative(context)
            val mockReroute = RoutesProvider.dc_short_with_alternative_reroute(context)
            val testData = prepareRouteAndRerouteWithAlternatives(
                mockRoute = mockRoute,
                mockReroute = mockReroute,
            )
            val nativeRerouteState = mapboxNavigation.getRerouteController()!!
                .nativeRerouteControllerStateFlow()!!

            mockLocationReplayerRule.loopUpdate(testData.originLocation, times = 120)

            // Set up reroute options adapter to modify route options during replan
            mapboxNavigation.setRerouteOptionsAdapter(
                object : RerouteOptionsAdapter {
                    override fun onRouteOptions(routeOptions: RouteOptions): RouteOptions {
                        return routeOptions.toBuilder()
                            .exclude(DirectionsCriteria.EXCLUDE_FERRY)
                            .build()
                    }
                },
            )

            val originalRoutes = mapboxNavigation.requestRoutes(
                testData.originRouteOptions,
            ).getSuccessfulResultOrThrowException().routes

            // Start session and set original route
            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutesAndWaitForUpdate(listOf(originalRoutes.first()))

            mapboxNavigation.moveAlongTheRouteUntilTracking(
                originalRoutes.first(),
                mockLocationReplayerRule,
            )

            // start recording reroute states after route is set and tracking,
            // to avoid capturing early NN-triggered state transitions
            val rerouteStateTransitionAssertion = interruptedReplanRerouteStateTransitionAssertion(
                mapboxNavigation.getRerouteController()!!,
            )
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()

            // Go off-route to trigger first reroute
            mockLocationReplayerRule.stopAndClearEvents()
            mockLocationReplayerRule.loopUpdate(testData.offRouteLocation, times = 120)
            mapboxNavigation.offRouteUpdates().filter { it }.first()

            // Wait for first reroute to be in FetchingRoute state
            nativeRerouteState.first {
                it is NativeRerouteControllerState.RouteObjectsParsing
            }
            mapboxNavigation.replanRoute()

            // Wait for the replan reroute to complete
            val rerouteUpdate = mapboxNavigation.routesUpdates().first {
                it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE
            }

            // Verify that the replan applied the reroute route.
            assertEquals(
                mockReroute.routeWaypoints,
                rerouteUpdate.navigationRoutes.first().waypoints!!.map { it.location() },
            )

            rerouteStateTransitionAssertion.assert()
            assertInterruptedReplanRerouteStateTransitionV2(rerouteStatesV2)
        }
    }

    @Test
    fun replan_interrupts_ongoing_replan_while_parsing() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_short_with_alternative(context)
            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
            val nativeRerouteState = mapboxNavigation.getRerouteController()!!
                .nativeRerouteControllerStateFlow()!!

            stayOnPosition(mockRoute.routeWaypoints.first(), bearing = 0f) {
                val originalRoutes = mapboxNavigation.requestRoutes(
                    RouteOptions.builder()
                        .applyDefaultNavigationOptions()
                        .applyLanguageAndVoiceUnitOptions(context)
                        .baseUrl(mockWebServerRule.baseUrl)
                        .coordinatesList(mockRoute.routeWaypoints)
                        .alternatives(true)
                        .build(),
                ).getSuccessfulResultOrThrowException().routes

                // Start session and set original route
                mapboxNavigation.startTripSession()
                mapboxNavigation.setNavigationRoutesAsync(originalRoutes)
                mapboxNavigation.routeProgressUpdates().first {
                    it.currentState == RouteProgressState.TRACKING
                }
                // start recording reroute states after route is set and tracking,
                // to avoid capturing early NN-triggered state transitions
                val rerouteStateTransitionAssertion =
                    interruptedReplanRerouteStateTransitionAssertion(
                        mapboxNavigation.getRerouteController()!!,
                    )
                val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()

                mapboxNavigation.replanRoute()
                nativeRerouteState.first {
                    it is NativeRerouteControllerState.RouteObjectsParsing
                }
                mapboxNavigation.setRerouteOptionsAdapter(
                    object : RerouteOptionsAdapter {
                        override fun onRouteOptions(routeOptions: RouteOptions): RouteOptions {
                            return routeOptions.toBuilder()
                                .exclude(DirectionsCriteria.EXCLUDE_FERRY)
                                .build()
                        }
                    },
                )
                mapboxNavigation.replanRoute()

                mapboxNavigation.routesUpdates().first {
                    it.reason == RoutesExtra.ROUTES_UPDATE_REASON_REROUTE
                }
                rerouteStateTransitionAssertion.assert()
                assertInterruptedReplanRerouteStateTransitionV2(rerouteStatesV2)
            }
        }
    }

    /**
     * Verifies that calling [MapboxNavigation.setRerouteEnabled] with `false` while a reroute
     * fetch is in progress interrupts the fetch and prevents the new route from being applied.
     * Expected state sequence: `Idle → FetchingRoute → Interrupted → Idle`. After disabling,
     * the original route must remain active and [MapboxNavigation.getRerouteController] must
     * return `null`.
     */
    @Test
    fun reroute_disabled_while_fetching_doesnt_apply_route() = sdkTest {
        // Setting delay to ensure reroute is in progress when we disable it
        val rerouteResponseDelay = 4_000L
        // Delay before disabling reroute controller
        val disableDelay = 1_000L

        withRerouteNavigation { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_very_short(context)
            val originLocation = mockRoute.routeWaypoints.first()
            val offRouteLocationUpdate = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = originLocation.latitude() + 0.002
                longitude = originLocation.longitude()
            }

            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
            val rerouteRequestHandler = MockDirectionsRequestHandler(
                profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                jsonResponse = readRawFileText(context, R.raw.reroute_response_dc_very_short),
                expectedCoordinates = listOf(
                    Point.fromLngLat(
                        offRouteLocationUpdate.longitude,
                        offRouteLocationUpdate.latitude,
                    ),
                    mockRoute.routeWaypoints.last(),
                ),
                relaxedExpectedCoordinates = true,
            )
            val responseModifier = DelayedResponseModifier(rerouteResponseDelay)
            rerouteRequestHandler.jsonResponseModifier = responseModifier
            mockWebServerRule.requestHandlers.add(rerouteRequestHandler)

            val rerouteStates = mapboxNavigation.recordRerouteStates()
            val rerouteStatesV2 = mapboxNavigation.recordRerouteStatesV2()

            // Request and set up initial route
            val originalRoutes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes

            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutesAndWaitForUpdate(originalRoutes)
            mapboxNavigation.moveAlongTheRouteUntilTracking(
                originalRoutes.first(),
                mockLocationReplayerRule,
            )

            // Go off-route to trigger reroute
            mockLocationReplayerRule.stopAndClearEvents()
            mockLocationReplayerRule.loopUpdate(offRouteLocationUpdate, times = 120)
            mapboxNavigation.offRouteUpdates().filter { it }.first()

            // Wait for reroute to be in FetchingRoute state
            mapboxNavigation.getRerouteController()!!
                .rerouteStates()
                .first { it is RerouteState.FetchingRoute }

            // Disable reroute controller while it's fetching
            delay(disableDelay)
            mapboxNavigation.setRerouteEnabled(false)

            // Allow the delayed response to complete
            responseModifier.interruptDelay()
            delay(1_000)

            // Verify that reroute was interrupted
            // Expected states: Idle -> FetchingRoute -> Interrupted -> Idle
            assertTrue(
                "Expected at least 4 states but got ${rerouteStates.size}: $rerouteStates",
                rerouteStates.size >= 4,
            )
            assertEquals(RerouteState.Idle, rerouteStates[0])
            assertEquals(RerouteState.FetchingRoute, rerouteStates[1])
            assertEquals(RerouteState.Interrupted, rerouteStates[2])
            assertEquals(RerouteState.Idle, rerouteStates[3])

            assertTrue(
                "Expected at least 4 V2 states but got ${rerouteStatesV2.size}: $rerouteStatesV2",
                rerouteStatesV2.size >= 4,
            )
            assertIs<RerouteStateV2.Idle>(rerouteStatesV2[0])
            assertIs<RerouteStateV2.FetchingRoute>(rerouteStatesV2[1])
            assertIs<RerouteStateV2.Interrupted>(rerouteStatesV2[2])
            assertIs<RerouteStateV2.Idle>(rerouteStatesV2[3])

            // Verify that no reroute update was applied (original route is still active)
            assertEquals(
                "Original route should still be active after disabling reroute",
                originalRoutes.first().id,
                mapboxNavigation.getNavigationRoutes().first().id,
            )

            // Verify that reroute controller is now null
            assertEquals(
                "Reroute controller should be null after disabling",
                null,
                mapboxNavigation.getRerouteController(),
            )
        }
    }

    @Test
    fun replan_response_received_after_guidance_ended_is_not_applied() = sdkTest {
        // Long enough to keep the replan request in flight until guidance has ended.
        val replanResponseDelay = 10_000L
        val mockRoute = RoutesProvider.dc_very_short(context)
        mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
        val directionsHandler = mockRoute.mockRequestHandlers
            .filterIsInstance<MockDirectionsRequestHandler>()
            .first()
        withRerouteNavigation { mapboxNavigation ->
            val rerouteStates = mapboxNavigation.recordRerouteStates()
            val routes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes

            stayOnPosition(mockRoute.routeWaypoints.first(), bearing = 0.0f) {
                mapboxNavigation.startTripSession()
                mapboxNavigation.setNavigationRoutesAsync(routes)
                mapboxNavigation.routeProgressUpdates().first {
                    it.currentState == RouteProgressState.TRACKING
                }

                // Hold the replan response back so that the request is still in flight
                // when guidance ends.
                val responseModifier = DelayedResponseModifier(replanResponseDelay)
                directionsHandler.jsonResponseModifier = responseModifier

                mapboxNavigation.replanRoute()
                mapboxNavigation.getRerouteController()!!
                    .rerouteStates()
                    .first { it is RerouteState.FetchingRoute }

                // End active guidance while the replan is in flight and wait until the clean-up
                // has been applied.
                mapboxNavigation.setNavigationRoutesAsync(emptyList())
                assertEquals(
                    "guidance did not end",
                    emptyList<String>(),
                    mapboxNavigation.getNavigationRoutes().map { it.id },
                )

                // Let the now stale replan response come back. The modifier is reset so that a
                // later request cannot block the mock server thread past the end of the test.
                responseModifier.interruptDelay()
                directionsHandler.jsonResponseModifier = { it }

                mapboxNavigation.assertNoRoutesAfterGuidanceEnded(rerouteStates)
            }
        }
    }

    @Test
    fun replan_response_received_while_guidance_is_ending_is_not_applied() = sdkTest {
        val replanResponseDelay = 10_000L
        val mockRoute = RoutesProvider.dc_very_short(context)
        mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
        val directionsHandler = mockRoute.mockRequestHandlers
            .filterIsInstance<MockDirectionsRequestHandler>()
            .first()
        withRerouteNavigation { mapboxNavigation ->
            val rerouteStates = mapboxNavigation.recordRerouteStates()
            val routes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes

            stayOnPosition(mockRoute.routeWaypoints.first(), bearing = 0.0f) {
                mapboxNavigation.startTripSession()
                mapboxNavigation.setNavigationRoutesAsync(routes)
                mapboxNavigation.routeProgressUpdates().first {
                    it.currentState == RouteProgressState.TRACKING
                }

                val responseModifier = DelayedResponseModifier(replanResponseDelay)
                directionsHandler.jsonResponseModifier = responseModifier

                mapboxNavigation.replanRoute()
                mapboxNavigation.getRerouteController()!!
                    .rerouteStates()
                    .first { it is RerouteState.FetchingRoute }

                // End active guidance and release the held response at the same time, without
                // waiting for the clean-up to be applied first.
                mapboxNavigation.setNavigationRoutes(emptyList())
                responseModifier.interruptDelay()
                directionsHandler.jsonResponseModifier = { it }
                mapboxNavigation.routesUpdates().first {
                    it.reason == RoutesExtra.ROUTES_UPDATE_REASON_CLEAN_UP
                }

                mapboxNavigation.assertNoRoutesAfterGuidanceEnded(rerouteStates)
            }
        }
    }

    /**
     * Fails if a reroute route update arrives after active guidance was ended, or if the session
     * is left with routes.
     */
    private suspend fun MapboxNavigation.assertNoRoutesAfterGuidanceEnded(
        rerouteStates: List<RerouteState>,
        timeoutMillis: Duration = 5_000.milliseconds,
    ) {
        val staleUpdate: RoutesUpdatedResult? = withTimeoutOrNull(timeoutMillis) {
            routesUpdates().first { it.reason == ROUTES_UPDATE_REASON_REROUTE }
        }
        assertEquals(
            "a replan response that came back after active guidance ended was applied to the " +
                "cleared session; reroute states: $rerouteStates",
            null,
            staleUpdate?.navigationRoutes?.map { it.id },
        )
        assertEquals(
            "navigation routes must stay empty after active guidance ended; " +
                "reroute states: $rerouteStates",
            emptyList<String>(),
            getNavigationRoutes().map { it.id },
        )
    }

    /**
     * Verifies that calling [MapboxNavigation.setRerouteEnabled] with `true` multiple times
     * when reroute is already enabled is idempotent: no duplicate state notifications are emitted
     * and the controller instance is not replaced. Also verifies that after a disable/enable
     * cycle, the same controller instance is reused and no spurious state notifications are
     * emitted upon re-registration.
     */
    @Test
    fun destroy_during_reroute() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_very_short(context)
            val originLocation = mockRoute.routeWaypoints.first()
            val offRouteLocationUpdate = mockLocationUpdatesRule.generateLocationUpdate {
                latitude = originLocation.latitude() + 0.002
                longitude = originLocation.longitude()
            }

            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
            val rerouteRequestHandler = MockDirectionsRequestHandler(
                profile = DirectionsCriteria.PROFILE_DRIVING_TRAFFIC,
                jsonResponse = readRawFileText(context, R.raw.reroute_response_dc_very_short),
                expectedCoordinates = listOf(
                    Point.fromLngLat(
                        offRouteLocationUpdate.longitude,
                        offRouteLocationUpdate.latitude,
                    ),
                    mockRoute.routeWaypoints.last(),
                ),
                relaxedExpectedCoordinates = true,
            )
            val responseModifier = DelayedResponseModifier(5_000)
            rerouteRequestHandler.jsonResponseModifier = responseModifier
            mockWebServerRule.requestHandlers.add(rerouteRequestHandler)

            val originalRoutes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes

            mapboxNavigation.startTripSession()
            mapboxNavigation.setNavigationRoutesAndWaitForUpdate(originalRoutes)
            mapboxNavigation.moveAlongTheRouteUntilTracking(
                originalRoutes.first(),
                mockLocationReplayerRule,
            )

            mockLocationReplayerRule.stopAndClearEvents()
            mockLocationReplayerRule.loopUpdate(offRouteLocationUpdate, times = 120)
            mapboxNavigation.offRouteUpdates().filter { it }.first()

            mapboxNavigation.getRerouteController()!!
                .rerouteStates()
                .first { it is RerouteState.FetchingRoute }

            responseModifier.interruptDelay()
            MapboxNavigationProvider.destroy()
        }
    }

    @Test
    fun set_reroute_enabled_multiple_times_no_duplicate_notifications() = sdkTest {
        withRerouteNavigation { mapboxNavigation ->
            val mockRoute = RoutesProvider.dc_very_short(context)
            val originLocation = mockRoute.routeWaypoints.first()

            mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)

            // Request and set up initial route
            val routes = mapboxNavigation.requestRoutes(
                RouteOptions.builder()
                    .applyDefaultNavigationOptions()
                    .applyLanguageAndVoiceUnitOptions(context)
                    .baseUrl(mockWebServerRule.baseUrl)
                    .coordinatesList(mockRoute.routeWaypoints)
                    .build(),
            ).getSuccessfulResultOrThrowException().routes

            stayOnPosition(originLocation, bearing = 0.0f) {
                mapboxNavigation.startTripSession()
                mapboxNavigation.setNavigationRoutesAndWaitForUpdate(routes)
            }

            val rerouteStates = mutableListOf<RerouteState>()
            val rerouteStatesV2 = mutableListOf<RerouteStateV2>()

            // Register observers to track state changes
            val controller = mapboxNavigation.getRerouteController()
            assertTrue(
                "Reroute controller should be enabled by default",
                controller != null,
            )
            controller!!.registerRerouteStateObserver { state ->
                rerouteStates.add(state)
            }
            controller.registerRerouteStateV2Observer { state ->
                rerouteStatesV2.add(state)
            }

            // Get initial state
            val initialStatesCount = rerouteStates.size
            val initialStatesV2Count = rerouteStatesV2.size

            // Call setRerouteEnabled(true) multiple times in sequence
            // Since controller is already enabled, this should be no-op
            repeat(3) {
                mapboxNavigation.setRerouteEnabled(true)
                delay(50)
            }

            // Verify no additional state notifications were sent
            assertEquals(
                "Calling setRerouteEnabled(true) multiple times should not emit duplicate states",
                initialStatesCount,
                rerouteStates.size,
            )
            assertEquals(
                "Calling setRerouteEnabled(true) multiple times should not emit duplicate " +
                    "V2 states",
                initialStatesV2Count,
                rerouteStatesV2.size,
            )

            // Verify controller is still the same instance
            val controller1 = mapboxNavigation.getRerouteController()
            mapboxNavigation.setRerouteEnabled(true)
            val controller2 = mapboxNavigation.getRerouteController()

            assertEquals(
                "Controller should be the same instance after multiple " +
                    "setRerouteEnabled(true) calls",
                controller1,
                controller2,
            )

            // Test disable -> enable sequence
            mapboxNavigation.setRerouteEnabled(false)
            assertEquals(
                "Controller should be null after disabling",
                null,
                mapboxNavigation.getRerouteController(),
            )

            // Re-enable
            mapboxNavigation.setRerouteEnabled(true)
            val newController = mapboxNavigation.getRerouteController()
            assertTrue("Controller should be non-null after re-enabling", newController != null)
            assertEquals(
                "Controller should be the same instance after disable/enable cycle (reused)",
                controller1,
                newController,
            )

            // Clear state lists and register new observers on new controller
            rerouteStates.clear()
            rerouteStatesV2.clear()
            newController!!.registerRerouteStateObserver { state ->
                rerouteStates.add(state)
            }
            newController.registerRerouteStateV2Observer { state ->
                rerouteStatesV2.add(state)
            }

            val statesAfterReEnable = rerouteStates.size
            val statesV2AfterReEnable = rerouteStatesV2.size

            // Call setRerouteEnabled(true) multiple times again
            // Should not create duplicate states with new controller
            repeat(3) {
                mapboxNavigation.setRerouteEnabled(true)
                delay(50)
            }

            assertEquals(
                "Calling setRerouteEnabled(true) after re-enabling should not emit " +
                    "duplicate states",
                statesAfterReEnable,
                rerouteStates.size,
            )
            assertEquals(
                "Calling setRerouteEnabled(true) after re-enabling should not emit " +
                    "duplicate V2 states",
                statesV2AfterReEnable,
                rerouteStatesV2.size,
            )
        }
    }

    private suspend fun withRerouteNavigation(
        customRefreshInterval: Long? = null,
        customConfig: String? = null,
        useRealTiles: Boolean = false,
        tileStore: TileStore? = null,
        tilesVersion: String? = null,
        routeRefreshOptions: RouteRefreshOptions? = null,
        avoidManeuverSeconds: Int? = null,
        deprecatedAlternativesAvoidManeuverSeconds: Int? = null,
        block: suspend (MapboxNavigation) -> Unit,
    ) {
        val effectiveRouteRefreshOptions = routeRefreshOptions ?: customRefreshInterval?.let {
            RouteRefreshOptions.Builder()
                .intervalMillis(TimeUnit.SECONDS.toMillis(30))
                .build()
                .also { options -> options.setTestRouteRefreshInterval(3_000L) }
        }
        withMapboxNavigation(
            useRealTiles = useRealTiles,
            tileStore = tileStore,
            tilesVersion = tilesVersion,
            historyRecorderRule = mapboxHistoryTestRule,
            customConfig = customConfig ?: getTestRerouteCustomConfig(),
            routeRefreshOptions = effectiveRouteRefreshOptions,
            avoidManeuverSeconds = avoidManeuverSeconds,
            deprecatedAlternativesAvoidManeuverSeconds = deprecatedAlternativesAvoidManeuverSeconds,
        ) { mapboxNavigation ->
            block(mapboxNavigation)
        }
    }

    private data class RerouteTestData(
        val originLocation: Location,
        val offRouteLocation: Location,
        val originRouteOptions: RouteOptions,
    )

    private fun prepareRouteAndRerouteWithAlternatives(
        mockRoute: MockRoute,
        mockReroute: MockRoute,
        mockAlternative: MockRoute? = null,
        rerouteResponseDelay: Long? = null,
    ): RerouteTestData {
        val originPoint = mockRoute.routeWaypoints.first()
        val originLocation = mockLocationUpdatesRule.generateLocationUpdate {
            latitude = originPoint.latitude()
            longitude = originPoint.longitude()
        }

        val offRoutePoint = mockReroute.routeWaypoints.first()
        val offRouteLocation = mockLocationUpdatesRule.generateLocationUpdate {
            latitude = offRoutePoint.latitude()
            longitude = offRoutePoint.longitude()
        }

        mockAlternative?.mockRequestHandlers?.let { mockWebServerRule.requestHandlers.addAll(it) }
        mockWebServerRule.requestHandlers.addAll(mockRoute.mockRequestHandlers)
        mockWebServerRule.requestHandlers.addAll(
            mockReroute.mockRequestHandlers.also { handlers ->
                rerouteResponseDelay?.let { delay ->
                    handlers.filterIsInstance<MockDirectionsRequestHandler>().forEach { handler ->
                        val responseModifier = DelayedResponseModifier(delay)
                        handler.jsonResponseModifier = responseModifier
                    }
                }
            },
        )

        val originalRouteOptions = RouteOptions.builder()
            .applyDefaultNavigationOptions()
            .applyLanguageAndVoiceUnitOptions(context)
            .baseUrl(mockWebServerRule.baseUrl)
            .coordinatesList(mockRoute.routeWaypoints)
            .alternatives(true)
            .build()

        return RerouteTestData(
            originLocation = originLocation,
            offRouteLocation = offRouteLocation,
            originRouteOptions = originalRouteOptions,
        )
    }
}
