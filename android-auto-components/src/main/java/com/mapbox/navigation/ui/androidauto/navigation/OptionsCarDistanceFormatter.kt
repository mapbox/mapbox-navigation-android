package com.mapbox.navigation.ui.androidauto.navigation

import android.text.SpannableString
import androidx.car.app.model.Distance
import com.mapbox.navigation.base.formatter.DistanceFormatterOptions
import com.mapbox.navigation.ui.androidauto.MapboxCarOptions

/**
 * Formats with [MapboxCarOptions.distanceFormatter] when one is set. Otherwise formats with a
 * [MapboxCarDistanceFormatter] for the current [defaultOptions], rebuilt only when they change.
 *
 * Both are read on every call, so a customization or a newly attached navigation applies to
 * the formatter already handed to screens and mappers.
 */
internal class OptionsCarDistanceFormatter(
    private val carOptions: MapboxCarOptions,
    private val defaultOptions: () -> DistanceFormatterOptions,
) : CarDistanceFormatter {

    @Volatile
    private var defaultFormatter: MapboxCarDistanceFormatter? = null

    override fun formatDistance(distanceMeters: Double): SpannableString =
        current().formatDistance(distanceMeters)

    override fun carDistance(distanceMeters: Double): Distance =
        current().carDistance(distanceMeters)

    private fun current(): CarDistanceFormatter =
        carOptions.distanceFormatter ?: defaultFormatter()

    private fun defaultFormatter(): MapboxCarDistanceFormatter {
        val options = defaultOptions()
        return defaultFormatter?.takeIf { it.distanceFormatterOptions == options }
            ?: MapboxCarDistanceFormatter(options).also { defaultFormatter = it }
    }
}
