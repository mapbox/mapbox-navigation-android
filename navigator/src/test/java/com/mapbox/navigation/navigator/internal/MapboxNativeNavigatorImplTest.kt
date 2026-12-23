package com.mapbox.navigation.navigator.internal

import com.mapbox.annotation.MapboxExperimental
import com.mapbox.bindgen.DataRef
import com.mapbox.bindgen.ExpectedFactory
import com.mapbox.directions.route.DirectionsRouteContext
import com.mapbox.navigation.base.internal.route.directionsRouteContext
import com.mapbox.navigation.base.internal.route.toDirectionsRefreshResponseInternal
import com.mapbox.navigation.base.route.NavigationRoute
import com.mapbox.navigation.testing.LoggingFrontendTestRule
import com.mapbox.navigation.testing.MainCoroutineRule
import com.mapbox.navigation.testing.toDataRef
import com.mapbox.navigation.utils.internal.LoggerFrontend
import com.mapbox.navigator.AdasisFacadeHandleInterface
import com.mapbox.navigator.ChangeLegCallback
import com.mapbox.navigator.ChargingState
import com.mapbox.navigator.ConfigHandle
import com.mapbox.navigator.ElectronicHorizonObserver
import com.mapbox.navigator.EventsMetadataInterface
import com.mapbox.navigator.InputsServiceHandle
import com.mapbox.navigator.MutableNavigatorSettings
import com.mapbox.navigator.NavigatorHandle
import com.mapbox.navigator.NavigatorInterface
import com.mapbox.navigator.NavigatorObserver
import com.mapbox.navigator.NavigatorOperationsDelegate
import com.mapbox.navigator.NavigatorOperationsStartActiveGuidanceCallback
import com.mapbox.navigator.NavigatorOperationsSwitchToAlternativeRouteCallback
import com.mapbox.navigator.OnVersionChangedCallback
import com.mapbox.navigator.RefreshRouteCallback
import com.mapbox.navigator.RefreshRouteResult
import com.mapbox.navigator.RoadGraphVersionInfo
import com.mapbox.navigator.RoadObjectMatcher
import com.mapbox.navigator.RoadObjectMatcherConfig
import com.mapbox.navigator.RoadObjectMatcherInterface
import com.mapbox.navigator.RoadObjectsStoreInterface
import com.mapbox.navigator.TelemetrySettings
import com.mapbox.navigator.TilesConfig
import com.mapbox.navigator.TilesManagerHandle
import com.mapbox.navigator.TilesVersionChangeReason
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.Closeable

@OptIn(MapboxExperimental::class, ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MapboxNativeNavigatorImplTest {

    private val mockNavigator = mockk<NavigatorInterface>(relaxed = true)
    private val eventsMetadataProvider = mockk<EventsMetadataInterface>(relaxed = true)
    private val telemetrySettings = TelemetrySettings("sdk-name", "1.2.3")
    private val mockTilesManagerHandle = mockk<TilesManagerHandle>(relaxed = true)
    private val mockInputsService = mockk<InputsServiceHandle>(relaxed = true)
    private val mockAdasisFacade = mockk<AdasisFacadeHandleInterface>(relaxed = true)
    private val mockRoadObjectStore = mockk<RoadObjectsStoreInterface>(relaxed = true)

    private val loggingFrontend = mockk<LoggerFrontend>(relaxed = true)

    @get:Rule
    val loggerFrontendTestRule = LoggingFrontendTestRule(loggingFrontend)

    @get:Rule
    val coroutineRule = MainCoroutineRule()

    private lateinit var navigatorImpl: MapboxNativeNavigatorImpl

    private val versionChangedCallbackSlot = slot<OnVersionChangedCallback>()
    private val mockTilesVersionChangeCallback = mockk<Closeable>(relaxed = true)

    @Before
    fun setup() {
        every { mockNavigator.roadObjectsStore() } returns mockRoadObjectStore

        mockkObject(NavigatorLoader)

        every { NavigatorLoader.createInputService(any(), any()) } returns mockInputsService
        every {
            NavigatorLoader.createTilesManagerHandle(any(), any(), any())
        } returns mockTilesManagerHandle
        every {
            NavigatorLoader.setOnVersionChangedCallback(any(), capture(versionChangedCallbackSlot))
        } returns mockTilesVersionChangeCallback
        every { NavigatorLoader.createAdasisFacade(any(), any(), any()) } returns mockAdasisFacade
        every { NavigatorLoader.createGraphAccessor(any()) } returns mockk(relaxed = true)
        every {
            NavigatorLoader.createRoadObjectMatcher(
                any(),
                any(),
            )
        } returns mockk(relaxed = true)
        every {
            NavigatorLoader.createNavigator(any(), any(), any(), any(), any())
        } returns mockNavigator
        every {
            NavigatorLoader.createNavigatorHandle(any())
        } returns mockk<NavigatorHandle>(relaxed = true)
        every { NavigatorLoader.updateNavigatorHandle(any(), any(), any()) } just Runs
        every { NavigatorLoader.setOperationsDelegate(any(), any()) } just Runs

        navigatorImpl = MapboxNativeNavigatorImpl(
            tilesConfig = mockk<TilesConfig>(relaxed = true),
            historyRecorderComposite = null,
            offlineTilesConfig = null,
            roadObjectMatcherConfig = mockk<RoadObjectMatcherConfig>(relaxed = true),
            config = mockk<ConfigHandle>(relaxed = true),
            eventsMetadataProvider = eventsMetadataProvider,
            telemetrySettings = telemetrySettings,
        )
    }

    @After
    fun tearDown() {
        unmockkObject(NavigatorLoader)
        unmockkStatic("com.mapbox.navigation.base.internal.route.NavigationRouteEx")
    }

    @Test
    fun `telemetry is configured with the sdk settings before it is taken`() {
        verifyOrder {
            mockNavigator.configureTelemetry(eventsMetadataProvider, telemetrySettings)
            mockNavigator.getTelemetry()
        }
    }

    @Test
    fun `shutdown cleans up resources and calls shutdown`() {
        val navigatorObserver = mockk<NavigatorObserver>(relaxed = true)
        val eHorizonObserver = mockk<ElectronicHorizonObserver>(relaxed = true)

        navigatorImpl.addNavigatorObserver(navigatorObserver)
        navigatorImpl.addElectronicHorizonObserver(eHorizonObserver)
        navigatorImpl.shutdown()

        verifyOrder {
            mockNavigator.reset(null)
            mockNavigator.removeElectronicHorizonObserver(eHorizonObserver)
            mockNavigator.removeObserver(navigatorObserver)
            mockRoadObjectStore.removeAllCustomRoadObjects()
            mockAdasisFacade.resetAdasisMessageCallback()
            mockNavigator.shutdown()
        }
    }

    @Test
    fun `shutdown replaces the operations delegate before shutting down the navigator`() {
        val ownerDelegate = mockk<NavigatorOperationsDelegate>(relaxed = true)
        val delegates = mutableListOf<NavigatorOperationsDelegate>()
        every { NavigatorLoader.setOperationsDelegate(any(), capture(delegates)) } just Runs
        navigatorImpl.setOperationsDelegate(ownerDelegate)

        navigatorImpl.shutdown()

        assertEquals(2, delegates.size)
        assertNotSame(ownerDelegate, delegates.last())
        verifyOrder {
            NavigatorLoader.setOperationsDelegate(any(), delegates.last())
            mockNavigator.shutdown()
        }
    }

    @Test
    fun `operations delegate installed on shutdown rejects all operations`() {
        val delegates = mutableListOf<NavigatorOperationsDelegate>()
        every { NavigatorLoader.setOperationsDelegate(any(), capture(delegates)) } just Runs
        navigatorImpl.shutdown()
        val startCallback = mockk<NavigatorOperationsStartActiveGuidanceCallback>(relaxed = true)
        val switchCallback =
            mockk<NavigatorOperationsSwitchToAlternativeRouteCallback>(relaxed = true)

        delegates.single().startActiveGuidance(emptyList(), 0, startCallback)
        delegates.single().switchToAlternativeRoute("route-id", switchCallback)

        verify(exactly = 1) { startCallback.run(match { it.isError }) }
        verify(exactly = 1) { switchCallback.run(match { it.isError }) }
    }

    @Test
    fun `when navigator is shut down, setOperationsDelegate logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(loggingFrontend, answers = false)

        navigatorImpl.setOperationsDelegate(mockk(relaxed = true))

        verify(exactly = 1) { NavigatorLoader.setOperationsDelegate(any(), any()) }
        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
    }

    @Test
    fun `shutdown called twice logs warning and does not call native shutdown again`() {
        navigatorImpl.shutdown()
        navigatorImpl.shutdown()

        verify(exactly = 1) { mockNavigator.shutdown() }
        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
    }

    @Test
    fun `setAvoidManeuverSeconds forwards the value to the navigator mutable settings`() {
        val mutableSettings = mockk<MutableNavigatorSettings>(relaxed = true)
        every { mockNavigator.config().mutableSettings() } returns mutableSettings

        navigatorImpl.setAvoidManeuverSeconds(12f)

        verify(exactly = 1) { mutableSettings.setAvoidManeuverSeconds(12f) }
    }

    @Test
    fun `when navigator is shut down, setAvoidManeuverSeconds logs warning and skips native call`() {
        val mutableSettings = mockk<MutableNavigatorSettings>(relaxed = true)
        every { mockNavigator.config().mutableSettings() } returns mutableSettings
        navigatorImpl.shutdown()

        navigatorImpl.setAvoidManeuverSeconds(12f)

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mutableSettings.setAvoidManeuverSeconds(any()) }
    }

    @Test
    fun `when navigator is not shut down, startNavigationSession does not log warning`() {
        navigatorImpl.startNavigationSession()

        verify(exactly = 0) { loggingFrontend.logW(any(), any()) }
        verify(exactly = 1) { mockNavigator.startNavigationSession() }
    }

    @Test
    fun `when navigator is shut down, startNavigationSession logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.startNavigationSession()

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.startNavigationSession() }
    }

    @Test
    fun `when navigator is shut down, stopNavigationSession logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.stopNavigationSession()

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.stopNavigationSession() }
    }

    @Test
    fun `when navigator is shut down, pause logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.pause()

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.pause() }
    }

    @Test
    fun `when navigator is shut down, resume logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.resume()

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.resume() }
    }

    @Test
    fun `when navigator is shut down, onEVDataUpdated logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.onEVDataUpdated(emptyMap())

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.onEvDataUpdated(any()) }
    }

    @Test
    fun `when navigator is shut down, addElectronicHorizonObserver logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.addElectronicHorizonObserver(mockk(relaxed = true))

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.addElectronicHorizonObserver(any()) }
    }

    @Test
    fun `shutdown removes only electronic horizon observers added through this navigator`() {
        val added = mockk<ElectronicHorizonObserver>(relaxed = true)
        val removed = mockk<ElectronicHorizonObserver>(relaxed = true)
        navigatorImpl.addElectronicHorizonObserver(added)
        navigatorImpl.addElectronicHorizonObserver(removed)
        navigatorImpl.removeElectronicHorizonObserver(removed)
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.shutdown()

        verify(exactly = 1) { mockNavigator.removeElectronicHorizonObserver(added) }
        verify(exactly = 0) { mockNavigator.removeElectronicHorizonObserver(removed) }
    }

    @Test
    fun `when navigator is shut down, addNavigatorObserver logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.addNavigatorObserver(mockk(relaxed = true))

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.addObserver(any()) }
    }

    @Test
    fun `when navigator is shut down, removeNavigatorObserver logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.removeNavigatorObserver(mockk(relaxed = true))

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.removeObserver(any()) }
    }

    @Test
    fun `when navigator is shut down, addRerouteObserver logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.addRerouteObserver(mockk(relaxed = true))

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.addRerouteObserver(any()) }
    }

    @Test
    fun `when navigator is shut down, removeRerouteObserver logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.removeRerouteObserver(mockk(relaxed = true))

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.removeRerouteObserver(any()) }
    }

    @Test
    fun `when navigator is shut down, setAdasisMessageCallback logs warning and skips native call`() {
        navigatorImpl.shutdown()

        navigatorImpl.setAdasisMessageCallback(mockk(relaxed = true), mockk(relaxed = true))

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockAdasisFacade.setAdasisMessageCallback(any(), any()) }
    }

    @Test
    fun `when navigator is shut down, resetAdasisMessageCallback logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockAdasisFacade)

        navigatorImpl.resetAdasisMessageCallback()

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockAdasisFacade.resetAdasisMessageCallback() }
    }

    @Test
    fun `when navigator is shut down, createNavigationPredictiveCacheController logs warning and returns empty list`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        val result = navigatorImpl.createNavigationPredictiveCacheController(mockk(relaxed = true))

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.createPredictiveCacheController(any(), any()) }
        assertTrue(result.isEmpty())
    }

    @Test
    fun `when navigator is shut down, getRerouteDetector returns null`() {
        navigatorImpl.shutdown()

        val result = navigatorImpl.getRerouteDetector()

        assertNull(result)
        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
    }

    @Test
    fun `when navigator is shut down, getRerouteController returns null`() {
        navigatorImpl.shutdown()

        val result = navigatorImpl.getRerouteController()

        assertNull(result)
        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
    }

    @Test
    fun `refreshRoute with a refreshed NRO instance passes it to native along with the response`() =
        runBlocking {
            val refreshRouteResult = mockk<RefreshRouteResult>(relaxed = true)
            val directionsRouteContext = mockk<DirectionsRouteContext>()
            val refreshResponse = """{"code":"Ok"}""".encodeToByteArray().toDataRef()
            every {
                mockNavigator.refreshRoute(
                    any<DataRef>(),
                    any<DirectionsRouteContext>(),
                    any(),
                    any(),
                    any(),
                )
            } answers {
                lastArg<RefreshRouteCallback>().run(
                    ExpectedFactory.createValue(refreshRouteResult),
                )
            }
            val route = mockk<NavigationRoute>(relaxed = true)
            every { route.directionsRouteContext() } returns directionsRouteContext

            val result = navigatorImpl.refreshRoute(
                route = route,
                refreshResponse = refreshResponse,
                geometryIndex = 123,
            )

            assertEquals(refreshRouteResult, result.value)
            verify(exactly = 1) {
                mockNavigator.refreshRoute(
                    refreshResponse,
                    directionsRouteContext,
                    any(),
                    123,
                    any(),
                )
            }
        }

    @Test
    fun `refreshRoute with a refreshed NRO instance and no response fails without native call`() =
        runBlocking {
            // without a response to forward, one is generated from the route itself
            val route = mockk<NavigationRoute>(relaxed = true)
            mockkStatic("com.mapbox.navigation.base.internal.route.NavigationRouteEx")
            every { route.toDirectionsRefreshResponseInternal() } returns
                Result.failure(IllegalStateException("cannot generate a refresh response"))

            val result = navigatorImpl.refreshRoute(
                route = route,
                refreshResponse = null,
                geometryIndex = 123,
            )

            assertTrue(result.isError)
            verify(exactly = 0) {
                mockNavigator.refreshRoute(
                    any<DataRef>(),
                    any<DirectionsRouteContext>(),
                    any(),
                    any(),
                    any(),
                )
            }
        }

    @Test
    fun `when navigator is not shut down, startCharging delegates to native navigator`() {
        navigatorImpl.startCharging()

        verify(exactly = 0) { loggingFrontend.logW(any(), any()) }
        verify(exactly = 1) { mockNavigator.startCharging() }
    }

    @Test
    fun `when navigator is shut down, startCharging logs warning and skips native call`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.startCharging()

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.startCharging() }
    }

    @Test
    fun `when navigator is not shut down, stopCharging delegates to native navigator`() {
        val callback = mockk<ChangeLegCallback>(relaxed = true)

        navigatorImpl.stopCharging(callback)

        verify(exactly = 0) { loggingFrontend.logW(any(), any()) }
        verify(exactly = 1) { mockNavigator.stopCharging(callback) }
    }

    @Test
    fun `when navigator is shut down, stopCharging logs warning and skips native call`() {
        val callback = mockk<ChangeLegCallback>(relaxed = true)
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        navigatorImpl.stopCharging(callback)

        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.stopCharging(any()) }
    }

    @Test
    fun `when navigator is not shut down, getChargingState delegates to native navigator`() {
        every { mockNavigator.stateOfCharging() } returns ChargingState.CHARGING

        val result = navigatorImpl.getChargingState()

        assertTrue(result == ChargingState.CHARGING)
        verify(exactly = 0) { loggingFrontend.logW(any(), any()) }
        verify(exactly = 1) { mockNavigator.stateOfCharging() }
    }

    @Test
    fun `when navigator is shut down, getChargingState logs warning and returns NOT_CHARGING`() {
        navigatorImpl.shutdown()
        clearMocks(mockNavigator, answers = false)

        val result = navigatorImpl.getChargingState()

        assertTrue(result == ChargingState.NOT_CHARGING)
        verify(exactly = 1) { loggingFrontend.logW(any(), LOG_CATEGORY) }
        verify(exactly = 0) { mockNavigator.stateOfCharging() }
    }

    @Test
    fun `sets tiles version callback once on init`() {
        verify(exactly = 1) {
            NavigatorLoader.setOnVersionChangedCallback(mockTilesManagerHandle, any())
        }
    }

    @Test
    fun `shutdown clears tiles version callback`() {
        navigatorImpl.shutdown()

        verify(exactly = 1) { mockTilesVersionChangeCallback.close() }
    }

    @Test
    fun `tiles version change rebuilds road object matcher before notifying observers`() {
        val newMatcher = mockk<RoadObjectMatcher>(relaxed = true)
        every { NavigatorLoader.createRoadObjectMatcher(any(), any()) } returns newMatcher
        var matcherSeenByObserver: RoadObjectMatcherInterface? = null
        navigatorImpl.addTilesVersionChangedObserver { _, _ ->
            matcherSeenByObserver = navigatorImpl.roadObjectMatcher
        }

        versionChangedCallbackSlot.captured.run(
            RoadGraphVersionInfo(DATASET, VERSION),
            TilesVersionChangeReason.FALLBACK,
        )

        assertSame(newMatcher, matcherSeenByObserver)
        assertSame(newMatcher, navigatorImpl.roadObjectMatcher)
    }

    @Test
    fun `tiles version change is forwarded to all observers`() {
        val observer1 = mockk<TilesVersionChangedObserver>(relaxed = true)
        val observer2 = mockk<TilesVersionChangedObserver>(relaxed = true)
        navigatorImpl.addTilesVersionChangedObserver(observer1)
        navigatorImpl.addTilesVersionChangedObserver(observer2)
        val versionInfo = RoadGraphVersionInfo(DATASET, VERSION)

        versionChangedCallbackSlot.captured.run(
            versionInfo,
            TilesVersionChangeReason.RETURN_TO_LATEST,
        )

        verify(exactly = 1) {
            observer1.onTilesVersionChanged(versionInfo, TilesVersionChangeReason.RETURN_TO_LATEST)
            observer2.onTilesVersionChanged(versionInfo, TilesVersionChangeReason.RETURN_TO_LATEST)
        }
    }

    @Test
    fun `removed tiles version observer is not notified`() {
        val observer = mockk<TilesVersionChangedObserver>(relaxed = true)
        navigatorImpl.addTilesVersionChangedObserver(observer)
        navigatorImpl.removeTilesVersionChangedObserver(observer)

        versionChangedCallbackSlot.captured.run(
            RoadGraphVersionInfo(DATASET, VERSION),
            TilesVersionChangeReason.FALLBACK,
        )

        verify(exactly = 0) { observer.onTilesVersionChanged(any(), any()) }
    }

    @Test
    fun `tiles version observers are not notified after shutdown`() {
        val observer = mockk<TilesVersionChangedObserver>(relaxed = true)
        navigatorImpl.addTilesVersionChangedObserver(observer)
        val callback = versionChangedCallbackSlot.captured
        navigatorImpl.shutdown()

        callback.run(
            RoadGraphVersionInfo(DATASET, VERSION),
            TilesVersionChangeReason.FALLBACK,
        )

        verify(exactly = 0) { observer.onTilesVersionChanged(any(), any()) }
    }

    @Test
    fun `tiles version change after shutdown does not rebuild road object matcher`() {
        val callback = versionChangedCallbackSlot.captured
        navigatorImpl.shutdown()
        clearMocks(NavigatorLoader, answers = false)

        callback.run(
            RoadGraphVersionInfo(DATASET, VERSION),
            TilesVersionChangeReason.FALLBACK,
        )

        verify(exactly = 0) { NavigatorLoader.createRoadObjectMatcher(any(), any()) }
    }

    private companion object {
        const val LOG_CATEGORY = "MapboxNativeNavigatorImpl"
        const val DATASET = "mapbox/driving-traffic"
        const val VERSION = "2025_08_31-06_57_13"
    }
}
