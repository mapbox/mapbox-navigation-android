package com.mapbox.navigation.ui.androidauto

import com.mapbox.api.directions.v5.models.RouteOptions
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.ui.androidauto.action.MapboxScreenActionStripProvider
import com.mapbox.navigation.ui.androidauto.feedback.core.CarFeedbackOptions
import com.mapbox.navigation.ui.androidauto.feedback.core.CarFeedbackPollProvider
import com.mapbox.navigation.ui.androidauto.feedback.ui.CarFeedbackOption
import com.mapbox.navigation.ui.androidauto.navigation.CarDistanceFormatter
import com.mapbox.navigation.ui.androidauto.navigation.MapboxCarDistanceFormatter
import com.mapbox.navigation.ui.androidauto.navigation.speedlimit.SpeedLimitOptions
import com.mapbox.navigation.ui.androidauto.notification.MapboxCarNotification
import com.mapbox.navigation.ui.androidauto.notification.MapboxCarNotificationOptions
import com.mapbox.navigation.ui.androidauto.preview.CarRouteLineRendererOptions
import com.mapbox.navigation.ui.androidauto.preview.CarRouteOptionsInterceptor
import com.mapbox.navigation.ui.androidauto.search.CarSearchMode
import com.mapbox.navigation.ui.androidauto.settings.CarSettingsTemplateProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The options available for customizing Mapbox Android Auto Navigation.
 */
@OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
class MapboxCarOptions {
    private val speedLimitOptionsMutable = MutableStateFlow(SpeedLimitOptions.Builder().build())

    /**
     * @see MapboxCarNotificationOptions
     */
    var notificationOptions = MapboxCarNotificationOptions.Builder().build()
        private set

    /**
     * @see CarRouteOptionsInterceptor
     */
    var routeOptionsInterceptor: CarRouteOptionsInterceptor = CarRouteOptionsInterceptor { it }
        private set

    /**
     * @see CarRouteLineRendererOptions
     */
    var routeLineRendererOptions: CarRouteLineRendererOptions =
        CarRouteLineRendererOptions.Builder().build()
        private set

    /**
     * @see SpeedLimitOptions
     */
    val speedLimitOptions: StateFlow<SpeedLimitOptions> = speedLimitOptionsMutable.asStateFlow()

    /**
     * @see com.mapbox.navigation.ui.androidauto.search.CarPlaceSearchOptions
     */
    @Deprecated(
        "CarPlaceSearchOptions has no effect and will be removed in a future major release.",
    )
    @Suppress("DEPRECATION")
    var carPlaceSearchOptions: com.mapbox.navigation.ui.androidauto.search.CarPlaceSearchOptions =
        com.mapbox.navigation.ui.androidauto.search.CarPlaceSearchOptions.Builder().build()
        private set

    /**
     * @see CarSearchMode
     */
    @ExperimentalPreviewMapboxNavigationAPI
    var searchMode: CarSearchMode = CarSearchMode.DEFAULT
        private set

    /**
     * @see CarFeedbackOptions
     */
    var carFeedbackOptions: CarFeedbackOptions = CarFeedbackOptions.Builder().build()
        private set

    /**
     * @see CarFeedbackPollProvider
     */
    var feedbackPollProvider = CarFeedbackPollProvider()
        private set

    /**
     * @see MapboxScreenActionStripProvider
     */
    @ExperimentalPreviewMapboxNavigationAPI
    var actionStripProvider = MapboxScreenActionStripProvider()
        private set

    /**
     * Custom inline settings content for each navigation mode, or null to use built-in settings.
     * Does not replace legacy dedicated settings screens.
     */
    @ExperimentalPreviewMapboxNavigationAPI
    var settingsTemplateProvider: CarSettingsTemplateProvider? = null
        private set

    /**
     * Frames the displayed favorite markers when inline favorites open. Enabled by default.
     * Read when the panel opens; changes apply the next time it opens.
     */
    @ExperimentalPreviewMapboxNavigationAPI
    var frameFavoritesOnMap: Boolean = true
        private set

    /**
     * Formats the distances shown in the car, or null to use a [MapboxCarDistanceFormatter] set
     * up with [com.mapbox.navigation.base.options.NavigationOptions.distanceFormatterOptions].
     *
     * @see MapboxCarContext.distanceFormatter
     */
    var distanceFormatter: CarDistanceFormatter? = null
        private set

    /**
     * Apply the desired customization.
     */
    @OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
    @Suppress("DEPRECATION")
    fun applyCustomization(customization: Customization) {
        customization.notificationOptions?.also { this.notificationOptions = it }
        customization.routeOptionsInterceptor?.also { this.routeOptionsInterceptor = it }
        customization.routeLineRendererOptions?.also { this.routeLineRendererOptions = it }
        customization.speedLimitOptions?.also { this.speedLimitOptionsMutable.tryEmit(it) }
        customization.placeSearchOptions?.also { this.carPlaceSearchOptions = it }
        customization.carFeedbackOptions?.also { this.carFeedbackOptions = it }
        customization.feedbackPollProvider?.also { this.feedbackPollProvider = it }
        customization.actionsStripProvider?.also { this.actionStripProvider = it }
        customization.settingsTemplateProvider?.also { this.settingsTemplateProvider = it }
        customization.searchMode?.also { this.searchMode = it }
        customization.frameFavoritesOnMap?.also { this.frameFavoritesOnMap = it }
        customization.distanceFormatter?.also { this.distanceFormatter = it }
    }

    /**
     * Allows you to define values used by the Mapbox Android Auto Navigation SDK.
     */
    class Customization {

        /**
         * Modify behavior of the [MapboxCarNotification].
         */
        var notificationOptions: MapboxCarNotificationOptions? = null

        /**
         * Modify [RouteOptions] used for requesting a route.
         */
        var routeOptionsInterceptor: CarRouteOptionsInterceptor? = null

        /**
         * Modify the route line and upcoming-maneuver arrow rendering, for example their
         * colors or the arrow icon pack.
         */
        var routeLineRendererOptions: CarRouteLineRendererOptions? = null

        /**
         * Modify car place search.
         */
        @Deprecated(
            "CarPlaceSearchOptions has no effect and will be removed in a future major release.",
        )
        @Suppress("DEPRECATION")
        var placeSearchOptions: com.mapbox.navigation.ui.androidauto.search.CarPlaceSearchOptions? =
            null

        /**
         * Modify behavior of the speed limit widget.
         */
        var speedLimitOptions: SpeedLimitOptions? = null

        /**
         * Modify how the car feedback is sent.
         */
        var carFeedbackOptions: CarFeedbackOptions? = null

        /**
         * Modify the selectable [CarFeedbackOption].
         */
        var feedbackPollProvider: CarFeedbackPollProvider? = null

        /**
         * Modify the action buttons for any screen.
         */
        @ExperimentalPreviewMapboxNavigationAPI
        var actionsStripProvider: MapboxScreenActionStripProvider? = null

        /**
         * Modify inline settings content for free drive, route preview, and active guidance.
         */
        @ExperimentalPreviewMapboxNavigationAPI
        var settingsTemplateProvider: CarSettingsTemplateProvider? = null

        /**
         * Enable or disable automatic framing of inline favorite markers. Defaults to enabled.
         * Changes apply the next time favorites open.
         */
        @ExperimentalPreviewMapboxNavigationAPI
        var frameFavoritesOnMap: Boolean? = null

        /**
         * Modify the search engine mode used for place search and geo deeplinks.
         */
        @ExperimentalPreviewMapboxNavigationAPI
        var searchMode: CarSearchMode? = null

        /**
         * Modify how distances are formatted, for example in maneuvers, travel estimates,
         * route previews and search results.
         */
        var distanceFormatter: CarDistanceFormatter? = null
    }
}
