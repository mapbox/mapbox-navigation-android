package com.mapbox.navigation.navigator.internal

import androidx.annotation.RestrictTo
import com.mapbox.annotation.MapboxExperimental
import com.mapbox.bindgen.DataRef
import com.mapbox.bindgen.Expected
import com.mapbox.bindgen.ExpectedFactory
import com.mapbox.common.TileStore
import com.mapbox.common.TilesetDescriptor
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.base.internal.performance.PerformanceTracker
import com.mapbox.navigation.base.internal.route.directionsRouteContext
import com.mapbox.navigation.base.internal.route.nativeRoute
import com.mapbox.navigation.base.internal.route.toDirectionsRefreshResponseInternal
import com.mapbox.navigation.base.options.PredictiveCacheLocationOptions
import com.mapbox.navigation.base.options.PredictiveCacheNavigationOptions
import com.mapbox.navigation.base.options.toPredictiveLocationTrackerOptions
import com.mapbox.navigation.base.route.NavigationRoute
import com.mapbox.navigation.navigator.internal.utils.toEvStateData
import com.mapbox.navigation.utils.internal.InternalJobControlFactory
import com.mapbox.navigation.utils.internal.ThreadController
import com.mapbox.navigation.utils.internal.logD
import com.mapbox.navigation.utils.internal.logE
import com.mapbox.navigation.utils.internal.logW
import com.mapbox.navigation.utils.internal.toDataRef
import com.mapbox.navigator.ADASISv2MessageCallback
import com.mapbox.navigator.AdasisConfig
import com.mapbox.navigator.AdasisFacadeHandleInterface
import com.mapbox.navigator.BillingProductType
import com.mapbox.navigator.CacheDataDomain
import com.mapbox.navigator.ChangeLegCallback
import com.mapbox.navigator.ChargingState
import com.mapbox.navigator.ConfigHandle
import com.mapbox.navigator.ElectronicHorizonObserver
import com.mapbox.navigator.EventsMetadataInterface
import com.mapbox.navigator.Experimental
import com.mapbox.navigator.FixLocation
import com.mapbox.navigator.GraphAccessor
import com.mapbox.navigator.HistoryRecorderHandle
import com.mapbox.navigator.InputsServiceHandle
import com.mapbox.navigator.LaneSensorInfo
import com.mapbox.navigator.NavigatorHandle
import com.mapbox.navigator.NavigatorInterface
import com.mapbox.navigator.NavigatorObserver
import com.mapbox.navigator.NavigatorOperationsDelegate
import com.mapbox.navigator.NavigatorOperationsStartActiveGuidanceCallback
import com.mapbox.navigator.NavigatorOperationsSwitchToAlternativeRouteCallback
import com.mapbox.navigator.PredictiveCacheControllerInterface
import com.mapbox.navigator.PredictiveCacheControllerOptions
import com.mapbox.navigator.RefreshRouteResult
import com.mapbox.navigator.RerouteControllerInterface
import com.mapbox.navigator.RerouteDetectorInterface
import com.mapbox.navigator.RerouteObserver
import com.mapbox.navigator.ResetCallback
import com.mapbox.navigator.RoadObjectMatcherConfig
import com.mapbox.navigator.RoadObjectMatcherInterface
import com.mapbox.navigator.RoadObjectsStoreInterface
import com.mapbox.navigator.RoadObjectsStoreObserver
import com.mapbox.navigator.RouteAlternative
import com.mapbox.navigator.RouteAlternativesControllerInterface
import com.mapbox.navigator.RouteInterface
import com.mapbox.navigator.RouterInterface
import com.mapbox.navigator.SetRoutesParams
import com.mapbox.navigator.SetRoutesReason
import com.mapbox.navigator.SetRoutesResult
import com.mapbox.navigator.Telemetry
import com.mapbox.navigator.TelemetrySettings
import com.mapbox.navigator.TestingContext
import com.mapbox.navigator.TilesConfig
import com.mapbox.navigator.TilesManagerHandle
import com.mapbox.navigator.VehicleType
import com.mapbox.navigator.VoiceInstructionsAvailabilityObserver
import com.mapbox.navigator.VoiceInstructionsCallback
import com.mapbox.navigator.VoiceInstructionsRetriever
import com.mapbox.navigator.WeatherData
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume

/**
 * Default implementation of [MapboxNativeNavigator] interface.
 */
@OptIn(ExperimentalPreviewMapboxNavigationAPI::class, MapboxExperimental::class)
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
class MapboxNativeNavigatorImpl(
    tilesConfig: TilesConfig,
    private val historyRecorderComposite: HistoryRecorderHandle?,
    private val offlineTilesConfig: TilesConfig?,
    private val roadObjectMatcherConfig: RoadObjectMatcherConfig,
    override val config: ConfigHandle,
    override val eventsMetadataProvider: EventsMetadataInterface,
    private val telemetrySettings: TelemetrySettings,
) : MapboxNativeNavigator {

    override val navigator: NavigatorInterface
    override val graphAccessor: GraphAccessor
    override lateinit var roadObjectMatcher: RoadObjectMatcherInterface
    override val roadObjectsStore: RoadObjectsStoreInterface
    override val experimental: Experimental
    override val tilesManagerHandle: TilesManagerHandle
    override val routeAlternativesController: RouteAlternativesControllerInterface
    override val telemetry: Telemetry

    private val adasisFacade: AdasisFacadeHandleInterface
    private var voiceInstructionsRetriever: VoiceInstructionsRetriever? = null

    private var tilesVersionChangedCallback: Closeable? = null

    private var isShutdown = false

    override val inputsService: InputsServiceHandle =
        NavigatorLoader.createInputService(config, historyRecorderComposite)

    private var _navigatorHandleRef: NavigatorHandle? =
        NavigatorLoader.createNavigatorHandle(historyRecorderComposite)

    // Nulled in shutdown() so the C++ peer can be released before GC sweeps this island.
    override val navigatorHandle: NavigatorHandle
        get() = _navigatorHandleRef ?: error("NavigatorHandle accessed after shutdown")

    private val tilesVersionChangedObservers =
        CopyOnWriteArraySet<TilesVersionChangedObserver>()

    private val mainJobControl = InternalJobControlFactory.createMainScopeJobControl()

    init {
        val sectionPrefix = "$PERF_TRACKER_SECTION_NAME#init-"

        tilesManagerHandle = PerformanceTracker.trackPerformanceSync(
            "${sectionPrefix}tilesManagerHandle",
        ) {
            NavigatorLoader.createTilesManagerHandle(
                config,
                tilesConfig,
                historyRecorderComposite,
            )
        }

        adasisFacade = PerformanceTracker.trackPerformanceSync("${sectionPrefix}adasisFacade") {
            NavigatorLoader.createAdasisFacade(config, tilesManagerHandle, historyRecorderComposite)
        }

        offlineTilesConfig?.let {
            tilesManagerHandle.addOfflineCache(
                /* tilesConfig = */ it,
                /* config = */ config,
                /* historyRecorder = */ historyRecorderComposite,
                /* frameworkTypeForSKU = */ BillingProductType.CF,
            )
        }

        navigator = PerformanceTracker.trackPerformanceSync("${sectionPrefix}navigator") {
            NavigatorLoader.createNavigator(
                config = config,
                tilesManagerHandle = tilesManagerHandle,
                historyRecorder = historyRecorderComposite,
                inputsServiceHandle = inputsService,
                adasisFacade = adasisFacade,
            )
        }

        setOnTilesVersionChangedCallback()

        graphAccessor = PerformanceTracker.trackPerformanceSync("${sectionPrefix}graphAccessor") {
            NavigatorLoader.createGraphAccessor(tilesManagerHandle)
        }
        roadObjectMatcher = PerformanceTracker.trackPerformanceSync(
            "${sectionPrefix}roadObjectMatcher",
        ) {
            NavigatorLoader.createRoadObjectMatcher(tilesManagerHandle, roadObjectMatcherConfig)
        }
        roadObjectsStore = PerformanceTracker.trackPerformanceSync(
            "${sectionPrefix}roadObjectsStore",
        ) {
            navigator.roadObjectsStore()
        }
        experimental = PerformanceTracker.trackPerformanceSync("${sectionPrefix}experimental") {
            navigator.experimental
        }
        routeAlternativesController = PerformanceTracker.trackPerformanceSync(
            "${sectionPrefix}routeAlternativesController",
        ) {
            navigator.routeAlternativesController
        }
        telemetry = PerformanceTracker.trackPerformanceSync("${sectionPrefix}telemetry") {
            navigator.configureTelemetry(eventsMetadataProvider, telemetrySettings)
            navigator.getTelemetry()
        }
        prepareVoiceInstructionsRetriever()

        NavigatorLoader.updateNavigatorHandle(navigatorHandle, tilesManagerHandle, navigator)
    }

    private fun setOnTilesVersionChangedCallback() {
        tilesVersionChangedCallback = NavigatorLoader.setOnVersionChangedCallback(
            tilesManagerHandle,
        ) { versionInfo, reason ->
            // native calls back on a worker thread and may call once more after shutdown
            mainJobControl.scope.launch {
                if (isShutdown) return@launch
                roadObjectMatcher = NavigatorLoader.createRoadObjectMatcher(
                    tilesManagerHandle,
                    roadObjectMatcherConfig,
                )
                tilesVersionChangedObservers.forEach {
                    it.onTilesVersionChanged(versionInfo, reason)
                }
            }
        }
    }

    override fun getRouter(): RouterInterface {
        if (warnIfShutdown("getRouter")) throw IllegalStateException("Navigator is shut down")
        return navigator.router
    }

    override fun getRerouteDetector(): RerouteDetectorInterface? {
        if (warnIfShutdown("getRerouteDetector")) return null
        return navigator.rerouteDetector
    }

    override fun getRerouteController(): RerouteControllerInterface? {
        if (warnIfShutdown("getRerouteController")) return null
        return navigator.rerouteController
    }

    override fun nativeRerouteEnabled(): Boolean {
        if (warnIfShutdown("nativeRerouteEnabled")) return false
        return getRerouteDetector() != null && getRerouteController() != null
    }

    override suspend fun resetRideSession() = suspendCancellableCoroutine<Unit> {
        if (warnIfShutdown("resetRideSession")) {
            it.resume(Unit)
            return@suspendCancellableCoroutine
        }
        navigator.reset {
            it.resume(Unit)
        }
    }

    override fun startNavigationSession() {
        if (warnIfShutdown("startNavigationSession")) return
        navigator.startNavigationSession()
    }

    override fun stopNavigationSession() {
        if (warnIfShutdown("stopNavigationSession")) return
        navigator.stopNavigationSession()
    }

    override suspend fun updateLocation(rawLocation: FixLocation): Boolean =
        suspendCancellableCoroutine { continuation ->
            if (warnIfShutdown("updateLocation")) {
                continuation.resume(false)
                return@suspendCancellableCoroutine
            }
            PerformanceTracker.trackPerformanceSync(
                "MapboxNativeNavigatorImpl#updateLocation",
            ) {
                PerformanceTracker.trackPerformanceSync(
                    "location.monotonicTimestampNanoseconds = " +
                        "${rawLocation.monotonicTimestampNanoseconds}",
                ) {}

                navigator.updateLocation(rawLocation) {
                    continuation.resume(it)
                }
            }
        }

    private val currentNavigatorObservers = mutableListOf<NavigatorObserver>()
    override fun addNavigatorObserver(navigatorObserver: NavigatorObserver) {
        if (warnIfShutdown("addNavigatorObserver")) return
        currentNavigatorObservers.add(navigatorObserver)
        navigator.addObserver(navigatorObserver)
    }

    override fun removeNavigatorObserver(navigatorObserver: NavigatorObserver) {
        if (warnIfShutdown("removeNavigatorObserver")) return
        navigator.removeObserver(navigatorObserver)
        currentNavigatorObservers.remove(navigatorObserver)
    }

    // Routing

    override suspend fun setRoutes(
        primaryRoute: NavigationRoute?,
        startingLeg: Int,
        alternatives: List<NavigationRoute>,
        reason: SetRoutesReason,
    ): Expected<String, SetRoutesResult> = suspendCancellableCoroutine { continuation ->
        if (warnIfShutdown("setRoutes")) {
            continuation.resume(ExpectedFactory.createError("Navigator is shut down"))
            return@suspendCancellableCoroutine
        }
        navigator.setRoutes(
            primaryRoute?.let { route ->
                SetRoutesParams(
                    route.nativeRoute(),
                    startingLeg,
                    alternatives.map { it.nativeRoute() },
                )
            },
            reason,
        ) { result ->
            result.onError {
                logE(
                    "Failed to set the primary route with alternatives, " +
                        "active guidance session will not function correctly. Reason: $it",
                    LOG_CATEGORY,
                )
            }
            continuation.resume(result)
        }
    }

    override suspend fun setAlternativeRoutes(
        routes: List<NavigationRoute>,
    ): List<RouteAlternative> = suspendCancellableCoroutine { continuation ->
        if (warnIfShutdown("setAlternativeRoutes")) {
            continuation.resume(emptyList())
            return@suspendCancellableCoroutine
        }
        navigator.setAlternativeRoutes(
            routes.map { it.nativeRoute() },
        ) { result ->
            result.onError {
                logE(
                    "Failed to set alternative routes, " +
                        "alternatives will be ignored. Reason: $it",
                    LOG_CATEGORY,
                )
            }
            continuation.resume(result.value ?: emptyList())
        }
    }

    override suspend fun refreshRoute(
        route: NavigationRoute,
        refreshResponse: DataRef?,
        geometryIndex: Int?,
    ): Expected<String, RefreshRouteResult> {
        if (warnIfShutdown("refreshRoute")) {
            return ExpectedFactory.createError("Navigator is shut down")
        }
        val callback = {
                continuation: Continuation<Expected<String, RefreshRouteResult>>,
                expected: Expected<String, RefreshRouteResult>,
            ->
            expected.fold(
                { error ->
                    logE(
                        "Annotations update failed for route with ID '${route.id}'. " +
                            "Reason: $error",
                        LOG_CATEGORY,
                    )
                    continuation.resume(ExpectedFactory.createError(error))
                },
                { refreshRouteResult ->
                    logD(
                        "Annotations updated successfully " +
                            "for route with ID: '${refreshRouteResult.route.routeId}'. " +
                            "Alternatives IDs: " +
                            refreshRouteResult.alternatives
                                .joinToString { it.id.toString() }
                                .ifBlank { "[no alternatives]" },
                        LOG_CATEGORY,
                    )
                    continuation.resume(ExpectedFactory.createValue(refreshRouteResult))
                },
            )
        }

        val refreshedDirectionsRouteContext = route.directionsRouteContext()

        return if (refreshResponse != null && geometryIndex != null) {
            logD(
                "Refreshing native route ${route.nativeRoute().routeId} " +
                    "with response from Directions API at geometry index $geometryIndex",
                LOG_CATEGORY,
            )
            suspendCancellableCoroutine { continuation ->
                navigator.refreshRoute(
                    refreshResponse,
                    refreshedDirectionsRouteContext,
                    route.nativeRoute().routeId,
                    geometryIndex,
                ) { callback(continuation, it) }
            }
        } else {
            val generatedRefreshResponse = route.toDirectionsRefreshResponseInternal().getOrElse {
                return ExpectedFactory.createError(
                    it.message ?: "unknown error during refresh response client side generation",
                )
            }
            val refreshResponseJson = withContext(ThreadController.DefaultDispatcher) {
                generatedRefreshResponse.toJson()
            }

            suspendCancellableCoroutine { continuation ->
                logD(
                    "Refreshing native route ${route.nativeRoute().routeId} " +
                        "with generated refresh response: $refreshResponseJson",
                    LOG_CATEGORY,
                )

                navigator.refreshRoute(
                    refreshResponseJson.toDataRef(),
                    refreshedDirectionsRouteContext,
                    route.nativeRoute().routeId,
                    0,
                ) { callback(continuation, it) }
            }
        }
    }

    override suspend fun updateLegIndex(legIndex: Int): Boolean =
        suspendCancellableCoroutine { continuation ->
            if (warnIfShutdown("updateLegIndex")) {
                continuation.resume(false)
                return@suspendCancellableCoroutine
            }
            navigator.changeLeg(legIndex) {
                continuation.resume(it)
            }
        }

    // EV

    override fun onEVDataUpdated(data: Map<String, String>) {
        if (warnIfShutdown("onEVDataUpdated")) return
        navigator.onEvDataUpdated(data.toEvStateData())
    }

    override fun retainUserChargingStation(routeId: String, stationId: String, retained: Boolean) {
        if (warnIfShutdown("retainUserChargingStation")) return
        navigator.retainUserChargingStation(routeId, stationId, retained)
    }

    override fun startCharging() {
        if (warnIfShutdown("startCharging")) return
        navigator.startCharging()
    }

    override fun stopCharging(callback: ChangeLegCallback) {
        if (warnIfShutdown("stopCharging")) return
        navigator.stopCharging(callback)
    }

    override fun getChargingState(): ChargingState {
        if (warnIfShutdown("getChargingState")) return ChargingState.NOT_CHARGING
        return navigator.stateOfCharging()
    }

    // EH

    private val currentElectronicHorizonObservers = mutableListOf<ElectronicHorizonObserver>()
    override fun addElectronicHorizonObserver(eHorizonObserver: ElectronicHorizonObserver) {
        if (warnIfShutdown("addElectronicHorizonObserver")) return
        currentElectronicHorizonObservers.add(eHorizonObserver)
        navigator.addElectronicHorizonObserver(eHorizonObserver)
    }

    override fun removeElectronicHorizonObserver(eHorizonObserver: ElectronicHorizonObserver) {
        if (warnIfShutdown("removeElectronicHorizonObserver")) return
        navigator.removeElectronicHorizonObserver(eHorizonObserver)
        currentElectronicHorizonObservers.remove(eHorizonObserver)
    }

    override fun addRoadObjectsStoreObserver(roadObjectsStoreObserver: RoadObjectsStoreObserver) {
        if (warnIfShutdown("addRoadObjectsStoreObserver")) return
        roadObjectsStore.addObserver(roadObjectsStoreObserver)
    }

    override fun removeRoadObjectsStoreObserver(
        roadObjectsStoreObserver: RoadObjectsStoreObserver,
    ) {
        if (warnIfShutdown("removeRoadObjectsStoreObserver")) return
        roadObjectsStore.removeObserver(roadObjectsStoreObserver)
    }

    override fun setOperationsDelegate(delegate: NavigatorOperationsDelegate) {
        if (warnIfShutdown("setOperationsDelegate")) return
        NavigatorLoader.setOperationsDelegate(navigatorHandle, delegate)
    }

    override fun addTilesVersionChangedObserver(observer: TilesVersionChangedObserver) {
        if (warnIfShutdown("addTilesVersionChangedObserver")) return
        tilesVersionChangedObservers.add(observer)
    }

    override fun removeTilesVersionChangedObserver(observer: TilesVersionChangedObserver) {
        tilesVersionChangedObservers.remove(observer)
    }

    @OptIn(MapboxExperimental::class)
    override fun addVoiceInstructionsAvailabilityObserver(
        observer: VoiceInstructionsAvailabilityObserver,
    ) {
        if (warnIfShutdown("addVoiceInstructionsAvailabilityObserver")) return
        executeActionOnVoiceInstructionsRetriever { retriever -> retriever.subscribe(observer) }
    }

    @OptIn(MapboxExperimental::class)
    override fun removeVoiceInstructionsAvailabilityObserver(
        observer: VoiceInstructionsAvailabilityObserver,
    ) {
        if (warnIfShutdown("removeVoiceInstructionsAvailabilityObserver")) return
        executeActionOnVoiceInstructionsRetriever { retriever -> retriever.unsubscribe(observer) }
    }

    @OptIn(MapboxExperimental::class)
    override fun getRelevantVoiceInstructions(observer: VoiceInstructionsCallback) {
        if (warnIfShutdown("getRelevantVoiceInstructions")) return
        executeActionOnVoiceInstructionsRetriever { retriever ->
            retriever.getRelevantVoiceInstructions(
                observer,
            )
        }
    }

    private fun unregisterAllNativeNavigatorObservers() {
        // Remove only the observers added through this navigator. The native navigator may be
        // shared with native components that keep their own observers.
        currentElectronicHorizonObservers.forEach {
            navigator.removeElectronicHorizonObserver(it)
        }
        currentElectronicHorizonObservers.clear()
        currentNavigatorObservers.forEach {
            navigator.removeObserver(it)
        }
        currentNavigatorObservers.clear()
    }

    override fun pause() {
        if (warnIfShutdown("pause")) return
        navigator.pause()
    }

    override fun resume() {
        if (warnIfShutdown("resume")) return
        navigator.resume()
    }

    override fun shutdown() {
        if (warnIfShutdown("shutdown")) return

        // using reset with callback = NULL to make sure it is run synchronously in NN
        reset(null)
        unregisterAllNativeNavigatorObservers()
        roadObjectsStore.removeAllCustomRoadObjects()
        tilesVersionChangedObservers.clear()
        tilesVersionChangedCallback?.close()
        tilesVersionChangedCallback = null
        mainJobControl.job.cancel()
        resetAdasisMessageCallback()
        voiceInstructionsRetriever = null

        // The native handle may outlive this navigator; don't let it retain the owner's delegate.
        NavigatorLoader.setOperationsDelegate(navigatorHandle, ShutdownOperationsDelegate)

        isShutdown = true
        navigator.shutdown()
        _navigatorHandleRef = null
    }

    override fun createMapsPredictiveCacheController(
        tileStore: TileStore,
        tilesetDescriptor: TilesetDescriptor,
        predictiveCacheLocationOptions: PredictiveCacheLocationOptions,
    ): PredictiveCacheControllerInterface? {
        if (warnIfShutdown("createMapsPredictiveCacheController")) {
            return null
        }

        logD(LOG_CATEGORY) {
            "createMapsPredictiveCacheController($predictiveCacheLocationOptions)"
        }

        return navigator.createPredictiveCacheController(
            tileStore,
            listOf(tilesetDescriptor),
            predictiveCacheLocationOptions.toPredictiveLocationTrackerOptions(),
        )
    }

    override fun createSearchPredictiveCacheController(
        tileStore: TileStore,
        searchTilesetDescriptor: TilesetDescriptor,
        predictiveCacheLocationOptions: PredictiveCacheLocationOptions,
    ): PredictiveCacheControllerInterface? {
        if (warnIfShutdown("createSearchPredictiveCacheController")) {
            return null
        }

        logD(LOG_CATEGORY) {
            "createSearchPredictiveCacheController($predictiveCacheLocationOptions)"
        }

        return navigator.createPredictiveCacheController(
            tileStore,
            listOf(searchTilesetDescriptor),
            predictiveCacheLocationOptions.toPredictiveLocationTrackerOptions(),
        )
    }

    override fun createNavigationPredictiveCacheController(
        navigationOptions: PredictiveCacheNavigationOptions,
    ): List<PredictiveCacheControllerInterface> {
        if (warnIfShutdown("createNavigationPredictiveCacheController")) return emptyList()

        logD(LOG_CATEGORY) {
            "createNavigationPredictiveCacheController($navigationOptions)"
        }

        val coreLocationOptions = navigationOptions.predictiveCacheLocationOptions
            .toPredictiveLocationTrackerOptions()

        val tilesDataset = navigationOptions.tilesDataset
        val tilesVersion = navigationOptions.tilesVersion

        return if (navigationOptions.includeAdas) {
            // Temporary limitation
            // https://mapbox.atlassian.net/browse/NN-3836
            // https://mapbox.atlassian.net/browse/NN-3837
            checkNotNull(tilesDataset)
            checkNotNull(tilesVersion)

            val adasOptions = PredictiveCacheControllerOptions(
                tilesVersion,
                tilesDataset,
                CacheDataDomain.ADAS,
                0,
                0,
            )

            val navOptions = PredictiveCacheControllerOptions(
                tilesVersion,
                tilesDataset,
                CacheDataDomain.NAVIGATION,
                0,
                0,
            )

            listOf(
                navigator.createPredictiveCacheController(adasOptions, coreLocationOptions),
                navigator.createPredictiveCacheController(navOptions, coreLocationOptions),
            )
        } else if (tilesDataset != null && tilesVersion != null) {
            val navOptions = PredictiveCacheControllerOptions(
                tilesVersion,
                tilesDataset,
                CacheDataDomain.NAVIGATION,
                0,
                0,
            )

            listOf(
                navigator.createPredictiveCacheController(navOptions, coreLocationOptions),
            )
        } else {
            listOf(navigator.createPredictiveCacheController(coreLocationOptions))
        }
    }

    override fun updateLaneSensorInfo(data: LaneSensorInfo) {
        if (warnIfShutdown("updateLaneSensorInfo")) return
        inputsService.updateLaneSensorInfo(data)
    }

    override fun updateWeatherData(data: WeatherData) {
        if (warnIfShutdown("updateWeatherData")) return
        inputsService.updateWeatherData(data)
    }

    override fun updateDetectedObjects(data: com.mapbox.navigator.DetectedObjects) {
        if (warnIfShutdown("updateDetectedObjects")) return
        inputsService.updateDetectedObjects(data)
    }

    override fun updateLaneChangeAssistData(data: com.mapbox.navigator.LaneChangeAssistData) {
        if (warnIfShutdown("updateLaneChangeAssistData")) return
        inputsService.updateLaneChangeAssistData(data)
    }

    override fun updateLocalizedLaneData(laneData: com.mapbox.navigator.LocalizedLaneData) {
        if (warnIfShutdown("updateLocalizedLaneData")) return
        inputsService.updateLocalizedLaneData(laneData)
    }

    override fun updatePerceptionData(perceptionData: com.mapbox.navigator.PerceptionData) {
        if (warnIfShutdown("updatePerceptionData")) return
        inputsService.updatePerceptionData(perceptionData)
    }

    override fun setVehicleType(type: VehicleType) {
        if (warnIfShutdown("setVehicleType")) return
        navigator.config().mutableSettings().setVehicleType(type)
    }

    override fun setAvoidManeuverSeconds(seconds: Float) {
        if (warnIfShutdown("setAvoidManeuverSeconds")) return
        navigator.config().mutableSettings().setAvoidManeuverSeconds(seconds)
    }

    override fun setAdasisMessageCallback(
        callback: ADASISv2MessageCallback,
        adasisConfig: AdasisConfig,
    ) {
        if (warnIfShutdown("setAdasisMessageCallback")) return
        adasisFacade.setAdasisMessageCallback(callback, adasisConfig)
    }

    override fun resetAdasisMessageCallback() {
        if (warnIfShutdown("resetAdasisMessageCallback")) return
        adasisFacade.resetAdasisMessageCallback()
    }

    override fun triggerResetOfEhProvider() {
        if (warnIfShutdown("triggerResetOfEhProvider")) return
        adasisFacade.triggerResetOfEhProvider()
    }

    override fun setUserLanguages(languages: List<String>) {
        if (warnIfShutdown("setUserLanguages")) return
        navigator.config().mutableSettings().setUserLanguages(languages)
    }

    override fun setTestingContext(testingContext: TestingContext) {
        if (warnIfShutdown("setTestingContext")) return
        navigator.config().mutableSettings().setTestingContext(testingContext)
    }

    override fun reset(callback: ResetCallback?) {
        if (warnIfShutdown("reset")) return
        navigator.reset(callback)
    }

    override fun addRerouteObserver(nativeRerouteObserver: RerouteObserver) {
        if (warnIfShutdown("addRerouteObserver")) return
        navigator.addRerouteObserver(nativeRerouteObserver)
    }

    override fun removeRerouteObserver(nativeRerouteObserver: RerouteObserver) {
        if (warnIfShutdown("removeRerouteObserver")) return
        navigator.removeRerouteObserver(nativeRerouteObserver)
    }

    private fun warnIfShutdown(method: String): Boolean {
        return if (isShutdown) {
            logW("$method called after the navigator was shut down, ignoring.", LOG_CATEGORY)
            true
        } else {
            false
        }
    }

    private fun executeActionOnVoiceInstructionsRetriever(
        action: (VoiceInstructionsRetriever) -> Unit,
    ) {
        voiceInstructionsRetriever?.let {
            action(it)
        } ?: run {
            navigator.getVoiceInstructionsRetriever { retriever ->
                voiceInstructionsRetriever = retriever
                action(retriever)
            }
        }
    }

    /**
     * We reset the [voiceInstructionsRetriever] instance at the start, then do initialize it for
     * later use. We need to initialize it to prevent empty initial emission by consumers.
     */
    private fun prepareVoiceInstructionsRetriever() {
        voiceInstructionsRetriever = null
        executeActionOnVoiceInstructionsRetriever { }
    }
    private companion object {

        private const val PERF_TRACKER_SECTION_NAME = "MapboxNativeNavigatorImpl"
        const val LOG_CATEGORY = "MapboxNativeNavigatorImpl"
        private const val SHUTDOWN_ERROR = "Navigator is shut down"
    }

    private object ShutdownOperationsDelegate : NavigatorOperationsDelegate {
        override fun startActiveGuidance(
            routes: List<RouteInterface>,
            initialLegIndex: Int,
            callback: NavigatorOperationsStartActiveGuidanceCallback,
        ) {
            callback.run(ExpectedFactory.createError(SHUTDOWN_ERROR))
        }

        override fun switchToAlternativeRoute(
            routeId: String,
            callback: NavigatorOperationsSwitchToAlternativeRouteCallback,
        ) {
            callback.run(ExpectedFactory.createError(SHUTDOWN_ERROR))
        }
    }
}
