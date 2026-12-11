package com.mapbox.navigation.ui.androidauto.navigation

import androidx.car.app.model.CarColor
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.navigation.model.TravelEstimate
import com.mapbox.navigation.base.trip.model.RouteProgress
import com.mapbox.navigation.tripdata.progress.api.MapboxTripProgressApi
import com.mapbox.navigation.tripdata.progress.model.TripProgressUpdateValue
import java.util.TimeZone

/**
 * Maps route progress to the destination [TravelEstimate].
 *
 * @param tripProgressApi computes the remaining distance, time and arrival time.
 * @param distanceFormatter formats the remaining distance. Pass
 * [com.mapbox.navigation.ui.androidauto.MapboxCarContext.distanceFormatter] to format the same
 * way the SDK screens do, including a formatter set with
 * [com.mapbox.navigation.ui.androidauto.MapboxCarOptions.Customization.distanceFormatter].
 */
class CarNavigationEtaMapper(
    private val tripProgressApi: MapboxTripProgressApi,
    private val distanceFormatter: CarDistanceFormatter,
) {

    fun getDestinationTravelEstimate(routeProgress: RouteProgress): TravelEstimate {
        val result = tripProgressApi.getTripProgress(routeProgress)
        val distance = distanceFormatter.carDistance(result.distanceRemaining)
        val zonedDateTime =
            DateTimeWithZone.create(result.estimatedTimeToArrival, TimeZone.getDefault())
        return TravelEstimate.Builder(distance, zonedDateTime)
            .setRemainingTimeSeconds(remainingTimeSeconds(result))
            .setRemainingTimeColor(CarColor.GREEN)
            .build()
    }

    // The destination estimate covers the whole route, like its distance and arrival time.
    private fun remainingTimeSeconds(tripProgressUpdateValue: TripProgressUpdateValue): Long {
        val secondsRemaining = tripProgressUpdateValue.totalTimeRemaining
        return if (secondsRemaining.isFinite() && secondsRemaining >= 0.0) {
            secondsRemaining.toLong()
        } else {
            TravelEstimate.REMAINING_TIME_UNKNOWN
        }
    }
}
