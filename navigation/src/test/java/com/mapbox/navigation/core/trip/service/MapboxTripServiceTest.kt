package com.mapbox.navigation.core.trip.service

import android.app.Notification
import com.mapbox.navigation.base.internal.factory.TripNotificationStateFactory.buildTripNotificationState
import com.mapbox.navigation.base.trip.model.RouteProgress
import com.mapbox.navigation.base.trip.model.TripNotificationState
import com.mapbox.navigation.base.trip.notification.TripNotification
import com.mapbox.navigation.testing.LoggingFrontendTestRule
import com.mapbox.navigation.testing.MainCoroutineRule
import com.mapbox.navigation.utils.internal.JobControl
import com.mapbox.navigation.utils.internal.LoggerFrontend
import com.mapbox.navigation.utils.internal.ThreadController
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@ExperimentalCoroutinesApi
class MapboxTripServiceTest {

    private lateinit var service: MapboxTripService
    private val tripNotification: TripNotification = mockk(relaxUnitFun = true)
    private val notification: Notification = mockk()
    private val initializeLambda: () -> Boolean = mockk {
        every { this@mockk.invoke() } returns false
    }
    private val terminateLambda: () -> Unit = mockk(relaxed = true)
    private val logger = mockk<LoggerFrontend>(relaxed = true)

    @get:Rule
    val loggerRule = LoggingFrontendTestRule(logger)

    @get:Rule
    val coroutineRule = MainCoroutineRule()

    @Before
    fun setUp() {
        val testScope = CoroutineScope(SupervisorJob() + coroutineRule.testDispatcher)
        val threadController = mockk<ThreadController>().apply {
            every { createMainScopeAndRootJob() } returns JobControl(SupervisorJob(), testScope)
            every { createIOScopeAndRootJob() } returns JobControl(SupervisorJob(), testScope)
        }
        service = MapboxTripService(
            tripNotification,
            initializeLambda,
            terminateLambda,
            threadController,
        )
        every { tripNotification.getNotificationId() } answers { NOTIFICATION_ID }
        every { tripNotification.getNotification() } answers { notification }
    }

    @After
    fun cleanUp() {
        service.stopService()
        val pendingStartObserver = mockk<NotificationDataObserver>(relaxUnitFun = true)
        MapboxTripService.registerOneTimeNotificationDataObserver(pendingStartObserver)
        MapboxTripService.unregisterOneTimeNotificationDataObserver(pendingStartObserver)
    }

    @Test
    fun serviceStartStopShouldNotCrash() {
        service.startService()
        service.stopService()
        service.startService()
        service.stopService()
    }

    @Test
    fun generationSanityTest() {
        assertNotNull(service)
    }

    @Test
    fun tripNotification_onTripSessionStartedCalledWhenStartServiceWithServiceNotStarted() {
        service.startService()

        verify(exactly = 1) { tripNotification.onTripSessionStarted() }
    }

    @Test
    fun tripNotification_onTripSessionStartedNotCalledWhenStartServiceWithServiceStarted() {
        service.startService()
        service.startService()

        verify(exactly = 1) { tripNotification.onTripSessionStarted() }
        verify(exactly = 1) {
            logger.logI("service already started", "MapboxTripService")
        }
    }

    @Test
    fun initializeLambdaCalledWhenStartServiceWithServiceNotStarted() {
        service.startService()

        verify(exactly = 1) { initializeLambda() }
    }

    @Test
    fun initializeLambdaNotCalledWhenStartServiceWithServiceStarted() {
        service.startService()
        service.startService()

        verify(exactly = 1) { initializeLambda() }
    }

    @Test
    fun tripNotification_onTripSessionStoppedWhenStopServiceWithServiceStarted() {
        service.startService()
        service.stopService()

        verify(exactly = 1) { tripNotification.onTripSessionStopped() }
    }

    @Test
    fun tripNotification_onTripSessionNotStoppedWhenStartServiceWithServiceNotStarted() {
        service.startService()
        service.stopService()
        service.stopService()

        verify(exactly = 1) { tripNotification.onTripSessionStopped() }
        verify(exactly = 1) {
            logger.logI("Service is not started yet", "MapboxTripService")
        }
    }

    @Test
    fun terminateLambdaCalledWhenStopServiceWithServiceStarted() {
        service.startService()
        service.stopService()

        verify(exactly = 1) { terminateLambda() }
    }

    @Test
    fun terminateLambdaNotCalledWhenStopServiceWithServiceNotStarted() {
        service.startService()
        service.stopService()
        service.stopService()

        verify(exactly = 1) { terminateLambda() }
    }

    @Test
    fun tripNotification_updateNotificationWhenUpdateNotificationCalled() =
        coroutineRule.runBlockingTest {
            val routeProgress: RouteProgress = mockk {
                every { bannerInstructions } returns null
                every { currentLegProgress } returns null
            }

            service.startService()
            service.updateNotification(buildTripNotificationState(routeProgress))
            coroutineRule.testDispatcher.advanceTimeBy(500)

            verify(exactly = 1) {
                tripNotification.updateNotification(any<TripNotificationState>())
            }
        }

    @Test
    fun tripNotification_updateNotificationWhenUpdateNotificationCalledWhenRouteProgressNull() =
        coroutineRule.runBlockingTest {
            service.startService()
            service.updateNotification(buildTripNotificationState(null))
            coroutineRule.testDispatcher.advanceTimeBy(500)

            verify(exactly = 1) {
                tripNotification.updateNotification(
                    any<TripNotificationState.TripNotificationFreeState>(),
                )
            }
        }

    @Test
    fun notificationDataObserverInvokedIfRegisteredBeforeServiceStart() {
        val notificationDataObserver = mockk<NotificationDataObserver>(relaxUnitFun = true)
        MapboxTripService.registerOneTimeNotificationDataObserver(notificationDataObserver)
        service.startService()

        verify(exactly = 1) {
            notificationDataObserver.onNotificationUpdated(
                MapboxNotificationData(NOTIFICATION_ID, notification),
            )
        }
    }

    @Test
    fun notificationDataObserverInvokedWithTheLatestDataIfRegisteredAfterServiceStart() {
        service.startService()

        val newNotification = mockk<Notification>()
        every { tripNotification.getNotification() } answers { newNotification }

        val notificationDataObserver = mockk<NotificationDataObserver>(relaxUnitFun = true)
        MapboxTripService.registerOneTimeNotificationDataObserver(notificationDataObserver)

        verify(exactly = 1) {
            notificationDataObserver.onNotificationUpdated(
                MapboxNotificationData(NOTIFICATION_ID, newNotification),
            )
        }
    }

    @Test
    fun notificationDataObserverNotInvokedIfRegisteredAfterServiceStop() {
        service.startService()
        service.stopService()

        val notificationDataObserver = mockk<NotificationDataObserver>(relaxUnitFun = true)
        MapboxTripService.registerOneTimeNotificationDataObserver(notificationDataObserver)

        verify(exactly = 0) { notificationDataObserver.onNotificationUpdated(any()) }
    }

    @Test
    fun notificationDataObserverNotInvokedIfUnregisteredBeforeServiceStart() {
        val notificationDataObserver = mockk<NotificationDataObserver>(relaxUnitFun = true)
        MapboxTripService.registerOneTimeNotificationDataObserver(notificationDataObserver)
        MapboxTripService.unregisterOneTimeNotificationDataObserver(notificationDataObserver)
        service.startService()

        verify(exactly = 0) { notificationDataObserver.onNotificationUpdated(any()) }
    }

    @Test
    fun terminateLambdaNotCalledWhenStopServiceBeforeForegroundStartIsConsumed() {
        every { initializeLambda() } returns true

        service.startService()
        service.stopService()

        verify(exactly = 0) { terminateLambda() }
    }

    @Test
    fun terminateLambdaCalledWhenStopServiceAfterForegroundStartIsConsumed() {
        every { initializeLambda() } returns true
        service.startService()
        MapboxTripService.registerOneTimeNotificationDataObserver(
            mockk(relaxUnitFun = true),
        )

        service.stopService()

        verify(exactly = 1) { terminateLambda() }
    }

    @Test
    fun notificationDataObserverInvokedIfRegisteredAfterStopWithPendingForegroundStart() {
        every { initializeLambda() } returns true
        service.startService()
        service.stopService()

        val notificationDataObserver = mockk<NotificationDataObserver>(relaxUnitFun = true)
        MapboxTripService.registerOneTimeNotificationDataObserver(notificationDataObserver)

        verify(exactly = 1) {
            notificationDataObserver.onNotificationUpdated(
                MapboxNotificationData(NOTIFICATION_ID, notification),
            )
        }
    }

    @Test
    fun notificationDataObserverInvokedOnlyOnceForPendingForegroundStart() {
        every { initializeLambda() } returns true
        service.startService()
        service.stopService()
        MapboxTripService.registerOneTimeNotificationDataObserver(
            mockk(relaxUnitFun = true),
        )

        val notificationDataObserver = mockk<NotificationDataObserver>(relaxUnitFun = true)
        MapboxTripService.registerOneTimeNotificationDataObserver(notificationDataObserver)
        MapboxTripService.unregisterOneTimeNotificationDataObserver(notificationDataObserver)

        verify(exactly = 0) { notificationDataObserver.onNotificationUpdated(any()) }
    }

    @Test
    fun hasActiveTripSessionTrueWhenServiceStarted() {
        service.startService()

        assertTrue(MapboxTripService.hasActiveTripSession())
    }

    @Test
    fun hasActiveTripSessionFalseWhenServiceStopped() {
        service.startService()
        service.stopService()

        assertFalse(MapboxTripService.hasActiveTripSession())
    }

    @Test
    fun notificationUpdateAfterServiceStartIsDelayed() = coroutineRule.runBlockingTest {
        val notificationState = buildTripNotificationState(null)
        service.startService()
        service.updateNotification(notificationState)
        coroutineRule.testDispatcher.advanceTimeBy(250)
        verify(exactly = 0) { tripNotification.updateNotification(any()) }
        coroutineRule.testDispatcher.advanceTimeBy(500)
        verify(exactly = 1) { tripNotification.updateNotification(notificationState) }
    }

    companion object {
        private const val NOTIFICATION_ID = 1234
    }
}
