package com.mapbox.navigation.ui.androidauto.navigation

import android.text.SpannableString
import androidx.car.app.model.Distance
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.navigation.model.TravelEstimate
import com.mapbox.navigation.base.options.NavigationOptions
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.lifecycle.MapboxNavigationApp
import com.mapbox.navigation.ui.androidauto.MapboxCarContext
import com.mapbox.navigation.ui.androidauto.MapboxCarOptions

/**
 * Formats the distances shown in Android Auto.
 *
 * [MapboxCarDistanceFormatter] is the default. Replace it with
 * [MapboxCarOptions.Customization.distanceFormatter], and use
 * [MapboxCarContext.distanceFormatter] to format distances the same way in your own screens.
 */
interface CarDistanceFormatter {

    /**
     * The distance formatted to locale and unit type, which can be shown in a human viewable
     * text element.
     *
     * @param distanceMeters distance in meters.
     */
    fun formatDistance(distanceMeters: Double): SpannableString

    /**
     * The [Distance] used in [Template] objects like [RoutingInfo] and [TravelEstimate].
     *
     * @param distanceMeters distance in meters.
     */
    fun carDistance(distanceMeters: Double): Distance

    /**
     * Static access kept so that code written against the former `CarDistanceFormatter` object
     * keeps compiling. It formats with the [NavigationOptions.distanceFormatterOptions] of the
     * [MapboxNavigation] attached to [MapboxNavigationApp], and ignores
     * [MapboxCarOptions.Customization.distanceFormatter].
     */
    companion object {

        @Volatile
        private var legacyFormatter: MapboxCarDistanceFormatter? = null

        /**
         * The distance formatted to locale and unit type, which can be shown in a human viewable
         * text element. Calling this before a [MapboxNavigation] is attached to
         * [MapboxNavigationApp] throws.
         *
         * @param distance in meters.
         */
        @Deprecated(
            message = "Use MapboxCarContext.distanceFormatter, which also applies " +
                "MapboxCarOptions.Customization.distanceFormatter.",
            replaceWith = ReplaceWith("mapboxCarContext.distanceFormatter.formatDistance(distance)"),
        )
        fun formatDistance(distance: Double): SpannableString =
            legacyFormatter().formatDistance(distance)

        /**
         * The [Distance] used in [Template] objects like [RoutingInfo] and [TravelEstimate].
         * Calling this before a [MapboxNavigation] is attached to [MapboxNavigationApp] throws.
         *
         * @param distanceMeters distance in meters.
         */
        @Deprecated(
            message = "Use MapboxCarContext.distanceFormatter, which also applies " +
                "MapboxCarOptions.Customization.distanceFormatter.",
            replaceWith = ReplaceWith(
                "mapboxCarContext.distanceFormatter.carDistance(distanceMeters)",
            ),
        )
        fun carDistance(distanceMeters: Double): Distance =
            legacyFormatter().carDistance(distanceMeters)

        private fun legacyFormatter(): MapboxCarDistanceFormatter {
            val options = checkNotNull(MapboxNavigationApp.current()) {
                "CarDistanceFormatter requires a MapboxNavigation attached to MapboxNavigationApp"
            }.navigationOptions.distanceFormatterOptions
            return legacyFormatter?.takeIf { it.distanceFormatterOptions == options }
                ?: MapboxCarDistanceFormatter(options).also { legacyFormatter = it }
        }
    }
}
