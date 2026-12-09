package com.mapbox.navigation.ui.maps.camera

import android.os.SystemClock
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.MapboxExperimental
import com.mapbox.maps.MapboxMap
import com.mapbox.maps.plugin.animation.CameraAnimationsPlugin
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.testing.LoggingFrontendTestRule
import com.mapbox.navigation.ui.maps.camera.NavigationCamera.Companion.DEFAULT_FRAME_TRANSITION_OPT
import com.mapbox.navigation.ui.maps.camera.NavigationCamera.Companion.DEFAULT_STATE_TRANSITION_OPT
import com.mapbox.navigation.ui.maps.camera.NavigationCamera.Companion.INSTANT_FRAME_TRANSITION_OPT
import com.mapbox.navigation.ui.maps.camera.data.ViewportData
import com.mapbox.navigation.ui.maps.camera.data.ViewportDataSource
import com.mapbox.navigation.ui.maps.camera.data.ViewportDataSourceUpdateObserver
import com.mapbox.navigation.ui.maps.camera.state.NavigationCameraState
import com.mapbox.navigation.ui.maps.camera.state.NavigationCameraStateChangedObserver
import com.mapbox.navigation.ui.maps.camera.transition.AnimatorsCreator
import com.mapbox.navigation.ui.maps.camera.transition.FullAnimatorSet
import com.mapbox.navigation.ui.maps.camera.transition.FullFrameAnimatorsCreator
import com.mapbox.navigation.ui.maps.camera.transition.MapboxAnimatorSet
import com.mapbox.navigation.ui.maps.camera.transition.MapboxAnimatorSetEndListener
import com.mapbox.navigation.ui.maps.camera.transition.MapboxAnimatorSetListener
import com.mapbox.navigation.ui.maps.camera.transition.NavigationCameraStateTransition
import com.mapbox.navigation.ui.maps.camera.transition.NavigationCameraTransitionOptions
import com.mapbox.navigation.ui.maps.camera.transition.SimplifiedFrameAnimatorsCreator
import com.mapbox.navigation.ui.maps.camera.transition.TransitionEndListener
import com.mapbox.navigation.ui.maps.camera.transition.UpdateFrameAnimatorsOptions
import com.mapbox.navigation.ui.maps.internal.camera.NavigationCameraStateInternal
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import io.mockk.verifySequence
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class NavigationCameraTest {

    @get:Rule
    val loggerRule = LoggingFrontendTestRule()

    private val mapboxMap: MapboxMap = mockk(relaxUnitFun = true) {
        every { cameraState } returns mockk(relaxed = true)
    }
    private val cameraPlugin: CameraAnimationsPlugin = mockk(relaxUnitFun = true)

    private val internalTransitionListenerSlot = slot<MapboxAnimatorSetListener>()
    private val internalFrameListenerSlot = slot<MapboxAnimatorSetEndListener>()
    private val transitionBlock: FullAnimatorSet.() -> Unit = {
        every { addListener(capture(internalTransitionListenerSlot)) } just Runs
        every { makeInstant() } answers {}
    }
    private val frameBlock: MapboxAnimatorSet.() -> Unit = {
        every { addAnimationEndListener(capture(internalFrameListenerSlot)) } just Runs
        every { makeInstant() } answers {}
    }
    private val followingAnimatorSet: FullAnimatorSet = mockk(
        relaxUnitFun = true,
        block = transitionBlock,
    )
    private val overviewAnimatorSet: FullAnimatorSet = mockk(
        relaxUnitFun = true,
        block = transitionBlock,
    )
    private val pointsOverviewAnimatorSet: FullAnimatorSet = mockk(
        relaxUnitFun = true,
        block = transitionBlock,
    )
    private val followingFrameAnimatorSet: MapboxAnimatorSet = mockk(
        relaxUnitFun = true,
        block = frameBlock,
    )
    private val overviewFrameAnimatorSet: MapboxAnimatorSet = mockk(
        relaxUnitFun = true,
        block = frameBlock,
    )
    private val animatorsCreator: AnimatorsCreator = mockk(relaxUnitFun = true) {
        every { transitionToFollowing(any(), any()) } returns followingAnimatorSet
        every { transitionToRouteOverview(any(), any()) } returns overviewAnimatorSet
        every { transitionToPointsOverview(any(), any()) } returns pointsOverviewAnimatorSet
        every { updateFrameForFollowing(any(), any()) } returns followingFrameAnimatorSet
        every { updateFrameForOverview(any(), any()) } returns overviewFrameAnimatorSet
    }

    private val internalDataSourceObserverSlot = slot<ViewportDataSourceUpdateObserver>()
    private val followingCameraOptions: CameraOptions = CameraOptions.Builder().zoom(1.0).build()
    private val overviewCameraOptions: CameraOptions = CameraOptions.Builder().zoom(2.0).build()
    private val pointsOverviewCameraOptions: CameraOptions =
        CameraOptions.Builder().zoom(3.0).build()
    private val viewportData: ViewportData = mockk {
        every { cameraForFollowing } returns followingCameraOptions
        every { cameraForOverview } returns overviewCameraOptions
        every { cameraForPointsOverview } returns pointsOverviewCameraOptions
    }
    private val viewportDataSource: ViewportDataSource = mockk(relaxUnitFun = true) {
        every { getViewportData() } returns viewportData
        every { registerUpdateObserver(capture(internalDataSourceObserverSlot)) } just Runs
    }

    private val transitionEndListener = mockk<TransitionEndListener>(relaxUnitFun = true)

    private lateinit var navigationCamera: NavigationCamera

    private var elapsedRealtime = 10_000L

    @Before
    fun setup() {
        mockkStatic(SystemClock::elapsedRealtime)
        every { SystemClock.elapsedRealtime() } answers { elapsedRealtime }
        every { mapboxMap.isValid() } returns true
        navigationCamera = NavigationCamera(
            mapboxMap,
            cameraPlugin,
            viewportDataSource,
            animatorsCreator,
        )
    }

    @After
    fun tearDown() {
        unmockkStatic(SystemClock::elapsedRealtime)
    }

    @OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
    @Test
    fun getAnimatorsCreatorSimple() {
        val stateTransition = mockk<NavigationCameraStateTransition>()
        val actual = NavigationCamera.getAnimatorsCreator(
            mapboxMap,
            cameraPlugin,
            stateTransition,
            UpdateFrameAnimatorsOptions.Builder()
                .useSimplifiedAnimatorsDependency(true)
                .build(),
        )

        assertTrue(actual is SimplifiedFrameAnimatorsCreator)
    }

    @OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
    @Test
    fun getAnimatorsCreatorFull() {
        val stateTransition = mockk<NavigationCameraStateTransition>()
        val actual = NavigationCamera.getAnimatorsCreator(
            mapboxMap,
            cameraPlugin,
            stateTransition,
            UpdateFrameAnimatorsOptions.Builder()
                .useSimplifiedAnimatorsDependency(false)
                .build(),
        )

        assertTrue(actual is FullFrameAnimatorsCreator)
    }

    @Test
    fun `defaults to IDLE state`() {
        assertEquals(NavigationCameraState.IDLE, navigationCamera.state)
    }

    @Test
    fun `init registers data source listener`() {
        verify(exactly = 1) { viewportDataSource.registerUpdateObserver(any()) }
    }

    @Test
    fun `onDestroy unregisters the data source listener once`() {
        navigationCamera.onDestroy()
        navigationCamera.onDestroy()

        verify(exactly = 1) {
            viewportDataSource.unregisterUpdateObserver(internalDataSourceObserverSlot.captured)
        }
    }

    @Test
    fun `onDestroy cancels a running transition without moving the map afterwards`() {
        navigationCamera.requestNavigationCameraToFollowing(
            transitionEndListener = transitionEndListener,
        )
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)

        navigationCamera.onDestroy()
        // what the animator reports for a cancelled animation
        internalTransitionListenerSlot.captured.onAnimationCancel(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        verify(exactly = 1) { followingAnimatorSet.cancel() }
        verify(exactly = 1) { transitionEndListener.onTransitionEnd(true) }
        verify(exactly = 0) { animatorsCreator.updateFrameForFollowing(any(), any()) }
    }

    @Test
    fun `onDestroy stops frame updates in FOLLOWING`() {
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)
        verify(exactly = 1) { animatorsCreator.updateFrameForFollowing(any(), any()) }

        navigationCamera.onDestroy()
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verify(exactly = 1) { followingFrameAnimatorSet.cancel() }
        verify(exactly = 1) { animatorsCreator.updateFrameForFollowing(any(), any()) }
    }

    @Test
    fun `onDestroy during a transition leaves the camera idle`() {
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)

        navigationCamera.onDestroy()

        assertEquals(NavigationCameraState.IDLE, navigationCamera.state)
    }

    @Test
    fun `a listener requesting a transition when onDestroy cancels it does not move the map`() {
        val requestedAgain = mockk<TransitionEndListener>(relaxed = true)
        val reRequesting = TransitionEndListener { isCanceled ->
            if (isCanceled) {
                navigationCamera.requestNavigationCameraToFollowing(
                    transitionEndListener = requestedAgain,
                )
            }
        }
        navigationCamera.requestNavigationCameraToFollowing(transitionEndListener = reRequesting)
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)

        navigationCamera.onDestroy()
        internalTransitionListenerSlot.captured.onAnimationCancel(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        verify(exactly = 1) { followingAnimatorSet.start() }
        verify(exactly = 1) { requestedAgain.onTransitionEnd(true) }
    }

    @Test
    fun `transitions requested after onDestroy are reported as cancelled`() {
        navigationCamera.onDestroy()

        navigationCamera.requestNavigationCameraToFollowing(
            transitionEndListener = transitionEndListener,
        )
        navigationCamera.requestNavigationCameraToOverview(
            transitionEndListener = transitionEndListener,
        )

        verify(exactly = 0) { followingAnimatorSet.start() }
        verify(exactly = 0) { overviewAnimatorSet.start() }
        verify(exactly = 2) { transitionEndListener.onTransitionEnd(true) }
        assertEquals(NavigationCameraState.IDLE, navigationCamera.state)
    }

    @Test
    fun `attaching after onDestroy does not register the camera on the data source again`() {
        navigationCamera.onDestroy()

        navigationCamera.attachToViewportDataSource()

        verify(exactly = 1) { viewportDataSource.registerUpdateObserver(any()) }
    }

    @Test
    fun `attaching while already listening does not register the listener twice`() {
        navigationCamera.attachToViewportDataSource()

        verify(exactly = 1) { viewportDataSource.registerUpdateObserver(any()) }
    }

    @Test
    fun `camera listens to the data source again after detach and attach`() {
        navigationCamera.detachFromViewportDataSource()
        navigationCamera.attachToViewportDataSource()

        verify(exactly = 1) { viewportDataSource.unregisterUpdateObserver(any()) }
        verify(exactly = 2) { viewportDataSource.registerUpdateObserver(any()) }
    }

    @Test
    fun `when following requested, transition executed`() {
        navigationCamera.requestNavigationCameraToFollowing()

        verifyTransitionExecuted(
            AnimatorsCreator::transitionToFollowing,
            followingCameraOptions,
            DEFAULT_STATE_TRANSITION_OPT,
            followingAnimatorSet,
        )
    }

    @Test
    fun `when overview requested, transition executed`() {
        navigationCamera.requestNavigationCameraToOverview()

        verifyTransitionExecuted(
            AnimatorsCreator::transitionToRouteOverview,
            overviewCameraOptions,
            DEFAULT_STATE_TRANSITION_OPT,
            overviewAnimatorSet,
        )
    }

    @Test
    fun `when points overview requested, transition executed`() {
        navigationCamera.requestNavigationCameraToPointsOverview()

        verifyTransitionExecuted(
            AnimatorsCreator::transitionToPointsOverview,
            pointsOverviewCameraOptions,
            DEFAULT_STATE_TRANSITION_OPT,
            pointsOverviewAnimatorSet,
        )
    }

    @Test
    fun `when points overview requested, state changes`() {
        navigationCamera.requestNavigationCameraToPointsOverview()

        internalTransitionListenerSlot.captured.onAnimationStart(pointsOverviewAnimatorSet)
        assertEquals(
            NavigationCameraStateInternal.TRANSITION_TO_POINTS_OVERVIEW,
            navigationCamera.stateInternal,
        )
        assertEquals(NavigationCameraState.TRANSITION_TO_OVERVIEW, navigationCamera.state)

        internalTransitionListenerSlot.captured.onAnimationEnd(pointsOverviewAnimatorSet)
        assertEquals(NavigationCameraStateInternal.POINTS_OVERVIEW, navigationCamera.stateInternal)
        assertEquals(NavigationCameraState.OVERVIEW, navigationCamera.state)
    }

    @Test
    fun `when points overview transition ends, no frame animation is started`() {
        navigationCamera.requestNavigationCameraToPointsOverview()

        internalTransitionListenerSlot.captured.onAnimationStart(pointsOverviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(pointsOverviewAnimatorSet)

        verifyNoFrameAnimationStarted()
    }

    @Test
    fun `when points overview and viewport data is updated, no frame animation is started`() {
        navigationCamera.requestNavigationCameraToPointsOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(pointsOverviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(pointsOverviewAnimatorSet)

        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyNoFrameAnimationStarted()
    }

    @Test
    fun `when transitioning to points overview and viewport data is updated, no frame animation`() {
        navigationCamera.requestNavigationCameraToPointsOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(pointsOverviewAnimatorSet)

        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyNoFrameAnimationStarted()
    }

    @OptIn(MapboxExperimental::class)
    @Test
    fun `when points overview is active and viewport data is updated, camera animation hint is set`() {
        // GIVEN
        enterPointsOverview()

        // WHEN
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        // THEN hint was called
        verify(exactly = 1) { mapboxMap.setCameraAnimationHint(any()) }
        // no frame animation started
        verifyNoFrameAnimationStarted()
    }

    @Test
    fun `when points overview is active and another request is done, transition end listener is called when animation complete`() {
        // GIVEN
        enterPointsOverview()

        // WHEN another request is done with a listener
        navigationCamera.requestNavigationCameraToPointsOverview(
            transitionEndListener = transitionEndListener,
        )

        // THEN the listener is not called before the animation completes
        verify(exactly = 0) { transitionEndListener.onTransitionEnd(any()) }

        // WHEN the animation completes
        internalTransitionListenerSlot.captured.onAnimationStart(pointsOverviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(pointsOverviewAnimatorSet)

        // THEN the listener is called once, not canceled
        verify(exactly = 1) { transitionEndListener.onTransitionEnd(isCanceled = false) }
    }

    @Test
    fun `when transitioning to points overview and requested again, transition restarts`() {
        // GIVEN a transition to points overview is in progress
        navigationCamera.requestNavigationCameraToPointsOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(pointsOverviewAnimatorSet)
        assertEquals(
            NavigationCameraStateInternal.TRANSITION_TO_POINTS_OVERVIEW,
            navigationCamera.stateInternal,
        )
        // AND the points overview framing changed meanwhile
        val updatedCameraOptions = CameraOptions.Builder().zoom(5.0).build()
        every { viewportData.cameraForPointsOverview } returns updatedCameraOptions

        // WHEN points overview is requested again
        navigationCamera.requestNavigationCameraToPointsOverview()

        // THEN the running transition is cancelled and a new one targets the updated framing
        verify(exactly = 1) { pointsOverviewAnimatorSet.cancel() }
        verify(exactly = 1) {
            animatorsCreator.transitionToPointsOverview(
                updatedCameraOptions,
                DEFAULT_STATE_TRANSITION_OPT,
            )
        }
        verify(exactly = 2) { pointsOverviewAnimatorSet.start() }
    }

    @Test
    fun `when points overview is active and its frame changes, camera transitions to the new frame`() {
        // GIVEN
        enterPointsOverview()
        // AND the points overview padding grew, so its frame changed
        val updatedCameraOptions = CameraOptions.Builder().zoom(5.0).build()
        every { viewportData.cameraForPointsOverview } returns updatedCameraOptions

        // WHEN
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        // THEN a state transition, not a frame animation, moves the camera to the new frame
        verify(exactly = 1) {
            animatorsCreator.transitionToPointsOverview(
                updatedCameraOptions,
                DEFAULT_STATE_TRANSITION_OPT,
            )
        }
        verify(exactly = 2) { pointsOverviewAnimatorSet.start() }
        verifyNoFrameAnimationStarted()
    }

    @Test
    fun `when points overview frame changes, transition uses the options of the latest request`() {
        // GIVEN points overview requested with custom options
        val stateTransitionOptions = NavigationCameraTransitionOptions.Builder()
            .maxDuration(500L)
            .build()
        navigationCamera.requestNavigationCameraToPointsOverview(stateTransitionOptions)
        internalTransitionListenerSlot.captured.onAnimationStart(pointsOverviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(pointsOverviewAnimatorSet)
        // AND its frame changed
        val updatedCameraOptions = CameraOptions.Builder().zoom(5.0).build()
        every { viewportData.cameraForPointsOverview } returns updatedCameraOptions

        // WHEN
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        // THEN
        verify(exactly = 1) {
            animatorsCreator.transitionToPointsOverview(
                updatedCameraOptions,
                stateTransitionOptions,
            )
        }
    }

    @Test
    fun `when points overview moved to its changed frame, later updates with that frame start nothing`() {
        // GIVEN the camera moved to a changed points overview frame
        enterPointsOverview()
        val updatedCameraOptions = CameraOptions.Builder().zoom(5.0).build()
        every { viewportData.cameraForPointsOverview } returns updatedCameraOptions
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)
        internalTransitionListenerSlot.captured.onAnimationStart(pointsOverviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(pointsOverviewAnimatorSet)

        // WHEN location updates arrive with the same frame
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        // THEN no further transition starts
        verify(exactly = 1) { animatorsCreator.transitionToPointsOverview(updatedCameraOptions, any()) }
        verify(exactly = 2) { pointsOverviewAnimatorSet.start() }
        verifyNoFrameAnimationStarted()
    }

    @Test
    fun `when points overview frame changes during the transition, camera moves to it when the transition ends`() {
        // GIVEN a transition to points overview is in progress
        navigationCamera.requestNavigationCameraToPointsOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(pointsOverviewAnimatorSet)
        // AND its frame changed meanwhile
        val updatedCameraOptions = CameraOptions.Builder().zoom(5.0).build()
        every { viewportData.cameraForPointsOverview } returns updatedCameraOptions
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)
        verify(exactly = 0) { animatorsCreator.transitionToPointsOverview(updatedCameraOptions, any()) }

        // WHEN the transition ends
        internalTransitionListenerSlot.captured.onAnimationEnd(pointsOverviewAnimatorSet)

        // THEN the camera transitions to the changed frame
        verify(exactly = 1) {
            animatorsCreator.transitionToPointsOverview(
                updatedCameraOptions,
                DEFAULT_STATE_TRANSITION_OPT,
            )
        }
        verify(exactly = 2) { pointsOverviewAnimatorSet.start() }
    }

    @Test
    fun `when points overview frame becomes empty, camera stays where it is`() {
        // GIVEN
        enterPointsOverview()
        every { viewportData.cameraForPointsOverview } returns CameraOptions.Builder().build()

        // WHEN
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        // THEN
        verify(exactly = 1) { animatorsCreator.transitionToPointsOverview(any(), any()) }
        verify(exactly = 1) { pointsOverviewAnimatorSet.start() }
    }

    @Test
    fun `when route overview and points overview frame changes, no points overview transition`() {
        // GIVEN
        navigationCamera.requestNavigationCameraToOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)
        every { viewportData.cameraForPointsOverview } returns CameraOptions.Builder().zoom(5.0).build()

        // WHEN
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        // THEN
        verify(exactly = 0) { animatorsCreator.transitionToPointsOverview(any(), any()) }
    }

    @Test
    fun `when points overview frame changed and frame reset, instant transition`() {
        // GIVEN
        enterPointsOverview()
        every { viewportData.cameraForPointsOverview } returns CameraOptions.Builder().zoom(5.0).build()

        // WHEN
        navigationCamera.resetFrame()

        // THEN
        verify(exactly = 1) { pointsOverviewAnimatorSet.makeInstant() }
        verify(exactly = 2) { pointsOverviewAnimatorSet.start() }
    }

    private fun enterPointsOverview() {
        navigationCamera.requestNavigationCameraToPointsOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(pointsOverviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(pointsOverviewAnimatorSet)
    }

    /**
     * workaround for https://github.com/mapbox/mapbox-maps-android/issues/277
     */
    @Test
    fun `when following requested, anchor nullified`() {
        navigationCamera.requestNavigationCameraToFollowing()

        verify { cameraPlugin.anchor = null }
    }

    /**
     * workaround for https://github.com/mapbox/mapbox-maps-android/issues/277
     */
    @Test
    fun `when overview requested, anchor nullified`() {
        navigationCamera.requestNavigationCameraToOverview()

        verify { cameraPlugin.anchor = null }
    }

    @Test
    fun `when following requested second time after first completed, transition executed once`() {
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)
        navigationCamera.requestNavigationCameraToFollowing()

        verifyTransitionExecuted(
            AnimatorsCreator::transitionToFollowing,
            followingCameraOptions,
            DEFAULT_STATE_TRANSITION_OPT,
            followingAnimatorSet,
            times = 1,
        )
    }

    @Test
    fun `when following requested second time before first completed, transition restarts`() {
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        navigationCamera.requestNavigationCameraToFollowing()

        verifyTransitionExecuted(
            AnimatorsCreator::transitionToFollowing,
            followingCameraOptions,
            DEFAULT_STATE_TRANSITION_OPT,
            followingAnimatorSet,
            times = 2,
        )
    }

    @Test
    fun `when overview requested second time after first completed, transition executed twice`() {
        navigationCamera.requestNavigationCameraToOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)
        navigationCamera.requestNavigationCameraToOverview()

        verifyTransitionExecuted(
            AnimatorsCreator::transitionToRouteOverview,
            overviewCameraOptions,
            DEFAULT_STATE_TRANSITION_OPT,
            overviewAnimatorSet,
            times = 2,
        )
    }

    @Test
    fun `when overview requested second time after first completed, transition restarts`() {
        navigationCamera.requestNavigationCameraToOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        navigationCamera.requestNavigationCameraToOverview()

        verifyTransitionExecuted(
            AnimatorsCreator::transitionToRouteOverview,
            overviewCameraOptions,
            DEFAULT_STATE_TRANSITION_OPT,
            overviewAnimatorSet,
            times = 2,
        )
    }

    @Test
    fun `when following requested, state changes`() {
        navigationCamera.requestNavigationCameraToFollowing()

        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        assertEquals(NavigationCameraState.TRANSITION_TO_FOLLOWING, navigationCamera.state)

        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)
        assertEquals(NavigationCameraState.FOLLOWING, navigationCamera.state)
    }

    @Test
    fun `when overview requested, state changes`() {
        navigationCamera.requestNavigationCameraToOverview()

        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        assertEquals(NavigationCameraState.TRANSITION_TO_OVERVIEW, navigationCamera.state)

        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)
        assertEquals(NavigationCameraState.OVERVIEW, navigationCamera.state)
    }

    @Test
    fun `when following request canceled, state does not changes to IDLE`() {
        navigationCamera.requestNavigationCameraToFollowing()

        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationCancel(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)
        assertEquals(NavigationCameraState.TRANSITION_TO_FOLLOWING, navigationCamera.state)
    }

    @Test
    fun `when overview request canceled, state does not changes to IDLE`() {
        navigationCamera.requestNavigationCameraToOverview()

        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationCancel(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)
        assertEquals(NavigationCameraState.TRANSITION_TO_OVERVIEW, navigationCamera.state)
    }

    @Test
    fun `when following requested, listener notified`() {
        navigationCamera.requestNavigationCameraToFollowing(
            transitionEndListener = transitionEndListener,
        )

        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        verify(exactly = 1) { transitionEndListener.onTransitionEnd(isCanceled = false) }
    }

    @Test
    fun `when following requested and canceled, listener notified`() {
        navigationCamera.requestNavigationCameraToFollowing(
            transitionEndListener = transitionEndListener,
        )

        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationCancel(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        verify(exactly = 1) { transitionEndListener.onTransitionEnd(isCanceled = true) }
    }

    @Test
    fun `when following requested during animation, listener notified`() {
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)

        navigationCamera.requestNavigationCameraToFollowing(
            transitionEndListener = transitionEndListener,
        )

        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        verify(exactly = 1) { transitionEndListener.onTransitionEnd(isCanceled = false) }
    }

    @Test
    fun `when following requested after animation, listener notified`() {
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        navigationCamera.requestNavigationCameraToFollowing(
            transitionEndListener = transitionEndListener,
        )

        verify(exactly = 1) { transitionEndListener.onTransitionEnd(isCanceled = false) }
    }

    @Test
    fun `when overview requested, listener notified`() {
        navigationCamera.requestNavigationCameraToOverview(
            transitionEndListener = transitionEndListener,
        )

        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        verify(exactly = 1) { transitionEndListener.onTransitionEnd(isCanceled = false) }
    }

    @Test
    fun `when overview requested and canceled, listener notified`() {
        navigationCamera.requestNavigationCameraToOverview(
            transitionEndListener = transitionEndListener,
        )

        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationCancel(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        verify(exactly = 1) { transitionEndListener.onTransitionEnd(isCanceled = true) }
    }

    @Test
    fun `when overview requested during animation, listener notified`() {
        navigationCamera.requestNavigationCameraToOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)

        navigationCamera.requestNavigationCameraToOverview(
            transitionEndListener = transitionEndListener,
        )

        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        verify(exactly = 1) { transitionEndListener.onTransitionEnd(isCanceled = false) }
    }

    @Test
    fun `listener is registered for when following transition end`() {
        navigationCamera.requestNavigationCameraToFollowing()

        assertTrue(internalTransitionListenerSlot.isCaptured)
    }

    @Test
    fun `when following transition ends, do a frame animation`() {
        navigationCamera.requestNavigationCameraToFollowing()

        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForFollowing,
            followingCameraOptions,
            DEFAULT_FRAME_TRANSITION_OPT,
            followingFrameAnimatorSet,
        )
    }

    @Test
    fun `listener is registered for overview transition end`() {
        navigationCamera.requestNavigationCameraToOverview()

        assertTrue(internalTransitionListenerSlot.isCaptured)
    }

    @Test
    fun `when overview transition ends, do a frame animation`() {
        navigationCamera.requestNavigationCameraToOverview()

        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForOverview,
            overviewCameraOptions,
            DEFAULT_FRAME_TRANSITION_OPT,
            overviewFrameAnimatorSet,
        )
    }

    @Test
    fun `when IDLE and viewport data is updated, do nothing`() {
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::transitionToFollowing,
            followingCameraOptions,
            DEFAULT_STATE_TRANSITION_OPT,
            followingAnimatorSet,
            times = 0,
        )
        verifyTransitionExecuted(
            AnimatorsCreator::transitionToRouteOverview,
            overviewCameraOptions,
            DEFAULT_STATE_TRANSITION_OPT,
            overviewAnimatorSet,
            times = 0,
        )
        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForFollowing,
            followingCameraOptions,
            DEFAULT_FRAME_TRANSITION_OPT,
            followingFrameAnimatorSet,
            times = 0,
        )
        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForOverview,
            overviewCameraOptions,
            DEFAULT_FRAME_TRANSITION_OPT,
            overviewFrameAnimatorSet,
            times = 0,
        )
    }

    @Test
    fun `when following and viewport data is update, frame changes`() {
        navigationCamera.requestNavigationCameraToFollowing()

        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        val frameTransition = mockFrameTransitionForFollowing(
            DEFAULT_FRAME_TRANSITION_OPT,
        )
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForFollowing,
            frameTransition.frameCamera,
            DEFAULT_FRAME_TRANSITION_OPT,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `when map is invalid, viewport update does not apply a frame`() {
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        every { mapboxMap.isValid() } returns false
        clearMocks(animatorsCreator, answers = false, recordedCalls = true)
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verify(exactly = 0) { animatorsCreator.updateFrameForFollowing(any(), any()) }
    }

    @Test
    fun `when map is invalid, cameraState is not read on viewport update`() {
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        every { mapboxMap.isValid() } returns false
        clearMocks(mapboxMap, answers = false, recordedCalls = true)
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verify(exactly = 0) { mapboxMap.cameraState }
    }

    @Test
    fun `when map becomes valid again, viewport update applies a frame`() {
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        every { mapboxMap.isValid() } returns false
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        every { mapboxMap.isValid() } returns true
        val frameTransition = mockFrameTransitionForFollowing(
            DEFAULT_FRAME_TRANSITION_OPT,
        )
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForFollowing,
            frameTransition.frameCamera,
            DEFAULT_FRAME_TRANSITION_OPT,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `when overview and viewport data is update, frame changes`() {
        navigationCamera.requestNavigationCameraToOverview()

        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        val frameTransition = mockFrameTransitionForOverview(
            DEFAULT_FRAME_TRANSITION_OPT,
        )
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForOverview,
            frameTransition.frameCamera,
            DEFAULT_FRAME_TRANSITION_OPT,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `when custom transition opt, following and viewport data is update, frame changes`() {
        val stateOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(500L)
            .build()
        val frameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(250L)
            .build()

        navigationCamera.requestNavigationCameraToFollowing(
            stateOpt,
            frameOpt,
        )

        verifyTransitionExecuted(
            AnimatorsCreator::transitionToFollowing,
            followingCameraOptions,
            stateOpt,
            followingAnimatorSet,
        )

        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        val frameTransition = mockFrameTransitionForFollowing(
            frameOpt,
        )
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForFollowing,
            frameTransition.frameCamera,
            frameOpt,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `when custom transition opt, when overview and viewport data is update, frame changes`() {
        val stateOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(500L)
            .build()
        val frameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(250L)
            .build()

        navigationCamera.requestNavigationCameraToOverview(
            stateOpt,
            frameOpt,
        )

        verifyTransitionExecuted(
            AnimatorsCreator::transitionToRouteOverview,
            overviewCameraOptions,
            stateOpt,
            overviewAnimatorSet,
        )

        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        val frameTransition = mockFrameTransitionForOverview(
            frameOpt,
        )
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForOverview,
            frameTransition.frameCamera,
            frameOpt,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `when custom transition opt, reset, following updates use default transition`() {
        val stateOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(500L)
            .build()
        val frameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(250L)
            .build()

        navigationCamera.requestNavigationCameraToFollowing(
            stateOpt,
            frameOpt,
        )
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)
        navigationCamera.requestNavigationCameraToIdle()
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        val frameTransition = mockFrameTransitionForFollowing(
            DEFAULT_FRAME_TRANSITION_OPT,
        )
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForFollowing,
            frameTransition.frameCamera,
            DEFAULT_FRAME_TRANSITION_OPT,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `when custom transition opt, reset, overview updates use default transition`() {
        val stateOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(500L)
            .build()
        val frameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(250L)
            .build()

        navigationCamera.requestNavigationCameraToOverview(
            stateOpt,
            frameOpt,
        )
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)
        navigationCamera.requestNavigationCameraToIdle()
        navigationCamera.requestNavigationCameraToOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        val frameTransition = mockFrameTransitionForOverview(
            DEFAULT_FRAME_TRANSITION_OPT,
        )
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForOverview,
            frameTransition.frameCamera,
            DEFAULT_FRAME_TRANSITION_OPT,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `listener is registered for following frame end`() {
        navigationCamera.requestNavigationCameraToFollowing()

        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)
        assertTrue(internalFrameListenerSlot.isCaptured)
    }

    @Test
    fun `listener is registered for overview frame end`() {
        navigationCamera.requestNavigationCameraToOverview()

        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)
        assertTrue(internalFrameListenerSlot.isCaptured)
    }

    @Test
    fun `when overview and frame reset, instant update`() {
        navigationCamera.requestNavigationCameraToOverview()

        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        val frameTransition = mockFrameTransitionForOverview(
            INSTANT_FRAME_TRANSITION_OPT,
        )
        navigationCamera.resetFrame()

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForOverview,
            frameTransition.frameCamera,
            INSTANT_FRAME_TRANSITION_OPT,
            frameTransition.frameAnimatorSet,
            instant = true,
        )
    }

    @Test
    fun `when following and frame reset, instant update`() {
        navigationCamera.requestNavigationCameraToFollowing()

        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        val frameTransition = mockFrameTransitionForFollowing(
            INSTANT_FRAME_TRANSITION_OPT,
        )
        navigationCamera.resetFrame()

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForFollowing,
            frameTransition.frameCamera,
            INSTANT_FRAME_TRANSITION_OPT,
            frameTransition.frameAnimatorSet,
            instant = true,
        )
    }

    @Test
    fun `state following requested, changed listener gets notified`() {
        val listener = mockk<NavigationCameraStateChangedObserver>(relaxUnitFun = true)
        navigationCamera.registerNavigationCameraStateChangeObserver(listener)

        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        verifySequence {
            listener.onNavigationCameraStateChanged(NavigationCameraState.IDLE)
            listener.onNavigationCameraStateChanged(NavigationCameraState.TRANSITION_TO_FOLLOWING)
            listener.onNavigationCameraStateChanged(NavigationCameraState.FOLLOWING)
        }
    }

    @Test
    fun `state following requested and canceled, changed listener gets notified`() {
        val listener = mockk<NavigationCameraStateChangedObserver>(relaxUnitFun = true)
        navigationCamera.registerNavigationCameraStateChangeObserver(listener)

        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationCancel(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        verifySequence {
            listener.onNavigationCameraStateChanged(NavigationCameraState.IDLE)
            listener.onNavigationCameraStateChanged(NavigationCameraState.TRANSITION_TO_FOLLOWING)
        }
    }

    @Test
    fun `state overview requested, changed listener gets notified`() {
        val listener = mockk<NavigationCameraStateChangedObserver>(relaxUnitFun = true)
        navigationCamera.registerNavigationCameraStateChangeObserver(listener)

        navigationCamera.requestNavigationCameraToOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        verifySequence {
            listener.onNavigationCameraStateChanged(NavigationCameraState.IDLE)
            listener.onNavigationCameraStateChanged(NavigationCameraState.TRANSITION_TO_OVERVIEW)
            listener.onNavigationCameraStateChanged(NavigationCameraState.OVERVIEW)
        }
    }

    @Test
    fun `state overview requested and canceled, changed listener gets notified`() {
        val listener = mockk<NavigationCameraStateChangedObserver>(relaxUnitFun = true)
        navigationCamera.registerNavigationCameraStateChangeObserver(listener)

        navigationCamera.requestNavigationCameraToOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationCancel(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        verifySequence {
            listener.onNavigationCameraStateChanged(NavigationCameraState.IDLE)
            listener.onNavigationCameraStateChanged(NavigationCameraState.TRANSITION_TO_OVERVIEW)
        }
    }

    @Test
    fun `unregistering state change observer stops notifications`() {
        val listener = mockk<NavigationCameraStateChangedObserver>(relaxUnitFun = true)
        navigationCamera.registerNavigationCameraStateChangeObserver(listener)
        navigationCamera.unregisterNavigationCameraStateChangeObserver(listener)

        navigationCamera.requestNavigationCameraToOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationCancel(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        verify(exactly = 1) { listener.onNavigationCameraStateChanged(NavigationCameraState.IDLE) }
    }

    @Test
    fun `when following transition and idle requested, cancel animations and change state`() {
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)

        navigationCamera.requestNavigationCameraToIdle()
        internalTransitionListenerSlot.captured.onAnimationCancel(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        verify(exactly = 1) { followingAnimatorSet.cancel() }
        assertEquals(NavigationCameraState.IDLE, navigationCamera.state)
    }

    @Test
    fun `when overview transition and idle requested, cancel animations and change state`() {
        navigationCamera.requestNavigationCameraToOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)

        navigationCamera.requestNavigationCameraToIdle()
        internalTransitionListenerSlot.captured.onAnimationCancel(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        verify(exactly = 1) { overviewAnimatorSet.cancel() }
        assertEquals(NavigationCameraState.IDLE, navigationCamera.state)
    }

    @Test
    fun `when following and idle requested, cancel animations and change state`() {
        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        val frameTransition = mockFrameTransitionForFollowing(
            DEFAULT_FRAME_TRANSITION_OPT,
        )
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        navigationCamera.requestNavigationCameraToIdle()
        internalFrameListenerSlot.captured.onAnimationEnd(frameTransition.frameAnimatorSet)

        verify(exactly = 1) { frameTransition.frameAnimatorSet.cancel() }
        assertEquals(NavigationCameraState.IDLE, navigationCamera.state)
    }

    @Test
    fun `when overview and idle requested, cancel animations and change state`() {
        navigationCamera.requestNavigationCameraToOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        val frameTransition = mockFrameTransitionForOverview(
            DEFAULT_FRAME_TRANSITION_OPT,
        )
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        navigationCamera.requestNavigationCameraToIdle()
        internalFrameListenerSlot.captured.onAnimationEnd(frameTransition.frameAnimatorSet)

        verify(exactly = 1) { frameTransition.frameAnimatorSet.cancel() }
        assertEquals(NavigationCameraState.IDLE, navigationCamera.state)
    }

    private fun verifyTransitionExecuted(
        animatorsCreatorFun: AnimatorsCreator.(
            CameraOptions,
            NavigationCameraTransitionOptions,
        ) -> MapboxAnimatorSet,
        transitionCameraOptions: CameraOptions,
        transitionOptions: NavigationCameraTransitionOptions,
        returnTransitionSet: MapboxAnimatorSet,
        instant: Boolean = false,
        times: Int = 1,
    ) {
        verify(exactly = times) {
            animatorsCreator.animatorsCreatorFun(transitionCameraOptions, transitionOptions)
        }
        verify(exactly = times) { returnTransitionSet.start() }
        verify(exactly = if (instant) 1 else 0) { returnTransitionSet.makeInstant() }
    }

    private fun verifyNoFrameAnimationStarted() {
        verify(exactly = 0) { animatorsCreator.updateFrameForFollowing(any(), any()) }
        verify(exactly = 0) { animatorsCreator.updateFrameForOverview(any(), any()) }
        verify(exactly = 0) { followingFrameAnimatorSet.start() }
        verify(exactly = 0) { overviewFrameAnimatorSet.start() }
    }

    private fun mockFrameTransitionForFollowing(
        transitionOptions: NavigationCameraTransitionOptions,
    ): MockFrameTransition {
        val frameCamera = CameraOptions.Builder().zoom(4.0).build()
        val frameAnimatorSet = mockk(
            relaxUnitFun = true,
            block = frameBlock,
        )
        every { viewportData.cameraForFollowing } returns frameCamera
        every {
            animatorsCreator.updateFrameForFollowing(frameCamera, transitionOptions)
        } returns frameAnimatorSet

        return MockFrameTransition(frameCamera, frameAnimatorSet)
    }

    private fun mockFrameTransitionForOverview(
        transitionOptions: NavigationCameraTransitionOptions,
    ): MockFrameTransition {
        val frameCamera = CameraOptions.Builder().zoom(5.0).build()
        val frameAnimatorSet = mockk(
            relaxUnitFun = true,
            block = frameBlock,
        )
        every { viewportData.cameraForOverview } returns frameCamera
        every {
            animatorsCreator.updateFrameForOverview(frameCamera, transitionOptions)
        } returns frameAnimatorSet

        return MockFrameTransition(frameCamera, frameAnimatorSet)
    }

    private data class MockFrameTransition(
        val frameCamera: CameraOptions,
        val frameAnimatorSet: MapboxAnimatorSet,
    )

    @Test
    fun `updateFollowingFrameTransitionOptions when FOLLOWING updates frame options`() {
        val initialFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(250L)
            .build()
        val updatedFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(100L)
            .build()

        navigationCamera.requestNavigationCameraToFollowing(
            frameTransitionOptions = initialFrameOpt,
        )
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        navigationCamera.updateFollowingFrameTransitionOptions(updatedFrameOpt)

        val frameTransition = mockFrameTransitionForFollowing(updatedFrameOpt)
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForFollowing,
            frameTransition.frameCamera,
            updatedFrameOpt,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `updateFollowingFrameTransitionOptions when TRANSITION_TO_FOLLOWING updates transition listener options`() {
        val initialFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(250L)
            .build()
        val updatedFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(100L)
            .build()

        navigationCamera.requestNavigationCameraToFollowing(
            frameTransitionOptions = initialFrameOpt,
        )
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)

        navigationCamera.updateFollowingFrameTransitionOptions(updatedFrameOpt)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        val frameTransition = mockFrameTransitionForFollowing(updatedFrameOpt)
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForFollowing,
            frameTransition.frameCamera,
            updatedFrameOpt,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `updateFollowingFrameTransitionOptions when IDLE does nothing`() {
        val updatedFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(100L)
            .build()

        navigationCamera.updateFollowingFrameTransitionOptions(updatedFrameOpt)

        // Verify no side effects - state remains IDLE
        assertEquals(NavigationCameraState.IDLE, navigationCamera.state)
    }

    @Test
    fun `updateFollowingFrameTransitionOptions when OVERVIEW does nothing`() {
        val updatedFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(100L)
            .build()

        navigationCamera.requestNavigationCameraToOverview()
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        navigationCamera.updateFollowingFrameTransitionOptions(updatedFrameOpt)

        val frameTransition = mockFrameTransitionForOverview(DEFAULT_FRAME_TRANSITION_OPT)
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        // Verify it still uses default options, not the updated ones
        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForOverview,
            frameTransition.frameCamera,
            DEFAULT_FRAME_TRANSITION_OPT,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `updateOverviewFrameTransitionOptions when OVERVIEW updates frame options`() {
        val initialFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(250L)
            .build()
        val updatedFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(100L)
            .build()

        navigationCamera.requestNavigationCameraToOverview(
            frameTransitionOptions = initialFrameOpt,
        )
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        navigationCamera.updateOverviewFrameTransitionOptions(updatedFrameOpt)

        val frameTransition = mockFrameTransitionForOverview(updatedFrameOpt)
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForOverview,
            frameTransition.frameCamera,
            updatedFrameOpt,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `updateOverviewFrameTransitionOptions when TRANSITION_TO_OVERVIEW updates transition listener options`() {
        val initialFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(250L)
            .build()
        val updatedFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(100L)
            .build()

        navigationCamera.requestNavigationCameraToOverview(
            frameTransitionOptions = initialFrameOpt,
        )
        internalTransitionListenerSlot.captured.onAnimationStart(overviewAnimatorSet)

        navigationCamera.updateOverviewFrameTransitionOptions(updatedFrameOpt)
        internalTransitionListenerSlot.captured.onAnimationEnd(overviewAnimatorSet)

        val frameTransition = mockFrameTransitionForOverview(updatedFrameOpt)
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForOverview,
            frameTransition.frameCamera,
            updatedFrameOpt,
            frameTransition.frameAnimatorSet,
        )
    }

    @Test
    fun `updateOverviewFrameTransitionOptions when IDLE does nothing`() {
        val updatedFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(100L)
            .build()

        navigationCamera.updateOverviewFrameTransitionOptions(updatedFrameOpt)

        // Verify no side effects - state remains IDLE
        assertEquals(NavigationCameraState.IDLE, navigationCamera.state)
    }

    @Test
    fun `updateOverviewFrameTransitionOptions when FOLLOWING does nothing`() {
        val updatedFrameOpt = NavigationCameraTransitionOptions.Builder()
            .maxDuration(100L)
            .build()

        navigationCamera.requestNavigationCameraToFollowing()
        internalTransitionListenerSlot.captured.onAnimationStart(followingAnimatorSet)
        internalTransitionListenerSlot.captured.onAnimationEnd(followingAnimatorSet)

        navigationCamera.updateOverviewFrameTransitionOptions(updatedFrameOpt)

        val frameTransition = mockFrameTransitionForFollowing(DEFAULT_FRAME_TRANSITION_OPT)
        internalDataSourceObserverSlot.captured.viewportDataSourceUpdated(viewportData)

        // Verify it still uses default options, not the updated ones
        verifyTransitionExecuted(
            AnimatorsCreator::updateFrameForFollowing,
            frameTransition.frameCamera,
            DEFAULT_FRAME_TRANSITION_OPT,
            frameTransition.frameAnimatorSet,
        )
    }
}
