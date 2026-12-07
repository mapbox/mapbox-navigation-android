package com.mapbox.navigation.core.telemetry

import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.base.internal.performance.PerformanceTracker
import com.mapbox.navigation.core.internal.telemetry.AndroidAutoEvent
import com.mapbox.navigation.core.internal.telemetry.ExtendedUserFeedback
import com.mapbox.navigation.core.internal.telemetry.UserFeedbackObserver
import com.mapbox.navigation.core.telemetry.UserFeedback.Companion.mapToInternal
import com.mapbox.navigation.core.telemetry.UserFeedback.Companion.mapToNative
import com.mapbox.navigation.core.telemetry.events.FeedbackMetadataWrapper
import com.mapbox.navigation.core.trip.session.TripSession
import com.mapbox.navigation.core.trip.session.TripSessionState
import com.mapbox.navigation.navigator.internal.MapboxNativeNavigator
import com.mapbox.navigation.utils.internal.logE
import com.mapbox.navigator.Telemetry
import java.util.concurrent.CopyOnWriteArraySet

@OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
internal class NavigationTelemetry internal constructor(
    private val tripSession: TripSession,
    private val nativeNavigator: MapboxNativeNavigator,
) {

    private val userFeedbackObservers = CopyOnWriteArraySet<UserFeedbackObserver>()

    private val telemetry: Telemetry
        get() = nativeNavigator.telemetry

    fun provideFeedbackMetadataWrapper(): FeedbackMetadataWrapper =
        when (tripSession.getState()) {
            TripSessionState.STARTED ->
                FeedbackMetadataWrapper.create(telemetry.startBuildUserFeedbackMetadata())

            TripSessionState.STOPPED -> throw IllegalStateException(
                "Feedback metadata can only be provided when the trip session is started",
            )
        }

    fun postUserFeedback(
        userFeedback: UserFeedback,
        userFeedbackCallback: ((ExtendedUserFeedback) -> Unit)?,
    ) {
        val metadata = userFeedback.feedbackMetadata?.userFeedbackMetadata
            ?: telemetry.startBuildUserFeedbackMetadata().metadata
        telemetry.postUserFeedback(
            metadata,
            userFeedback.mapToNative(),
        ) { result ->
            result.fold({ error ->
                // TODO should we notify callback in case of error?
                logE {
                    "postUserFeedback failed: $error"
                }
            }, { location ->
                val userFeedbackInternal = userFeedback.mapToInternal(
                    metadata.feedbackId,
                    location,
                )
                userFeedbackCallback?.invoke(userFeedbackInternal)
                userFeedbackObservers.forEach {
                    it.onNewUserFeedback(userFeedbackInternal)
                }
            },)
        }
    }

    fun postCustomEvent(type: String, version: String, payload: String?) {
        telemetry.postTelemetryCustomEvent(type, version, payload)
    }

    /**
     * Reports whether the trip notification is the SDK default or an app-provided replacement
     * of the whole notification module. Native telemetry holds the event until the first
     * navigation status, so it is sent once a trip session starts.
     */
    fun postTripNotificationInitialized(isDefault: Boolean) {
        val module = if (isDefault) TRIP_NOTIFICATION_DEFAULT else TRIP_NOTIFICATION_CUSTOM
        postCustomEvent(
            type = TRIP_NOTIFICATION_INITIALIZED_TYPE,
            version = TRIP_NOTIFICATION_INITIALIZED_VERSION,
            payload = "{\"module\":\"$module\"}",
        )
    }

    fun postAndroidAutoEvent(event: AndroidAutoEvent) {
        telemetry.postOuterDeviceEvent(event.mapToNative())
    }

    fun registerUserFeedbackObserver(observer: UserFeedbackObserver) {
        userFeedbackObservers.add(observer)
    }

    fun unregisterUserFeedbackObserver(observer: UserFeedbackObserver) {
        userFeedbackObservers.remove(observer)
    }

    fun clearObservers() {
        userFeedbackObservers.clear()
    }

    companion object {

        private const val TRIP_NOTIFICATION_INITIALIZED_TYPE = "trip_notification.initialized"
        private const val TRIP_NOTIFICATION_INITIALIZED_VERSION = "1.0"
        private const val TRIP_NOTIFICATION_DEFAULT = "default"
        private const val TRIP_NOTIFICATION_CUSTOM = "custom"

        fun create(
            tripSession: TripSession,
            nativeNavigator: MapboxNativeNavigator,
        ) = PerformanceTracker.trackPerformanceSync("NavigationTelemetry#create") {
            NavigationTelemetry(tripSession, nativeNavigator)
        }
    }
}
