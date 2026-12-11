package com.mapbox.navigation.ui.androidauto.navigation

import android.text.SpannableString
import androidx.car.app.model.Distance
import com.mapbox.navigation.base.formatter.DistanceFormatterOptions
import com.mapbox.navigation.core.formatter.MapboxDistanceFormatter

/**
 * The default [CarDistanceFormatter]. Rounds and formats distances with
 * [com.mapbox.navigation.core.formatter.MapboxDistanceFormatter] rules for the given
 * [distanceFormatterOptions].
 *
 * @param distanceFormatterOptions the locale, unit type and rounding to format with.
 */
class MapboxCarDistanceFormatter(
    val distanceFormatterOptions: DistanceFormatterOptions,
) : CarDistanceFormatter {

    private val textFormatter = MapboxDistanceFormatter(distanceFormatterOptions)
    private val delegate = CarDistanceFormatterDelegate(
        distanceFormatterOptions.unitType,
        distanceFormatterOptions.roundingIncrement,
        distanceFormatterOptions.locale,
    )

    override fun formatDistance(distanceMeters: Double): SpannableString =
        textFormatter.formatDistance(distanceMeters)

    override fun carDistance(distanceMeters: Double): Distance =
        delegate.carDistance(distanceMeters)
}
