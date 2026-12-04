package com.mapbox.navigation.core.ev

import com.mapbox.api.directions.v5.models.RouteOptions
import com.mapbox.navigation.base.internal.route.ROUTE_OPTIONS_KEY_ENGINE
import com.mapbox.navigation.base.internal.route.ROUTE_OPTIONS_VALUE_ELECTRIC
import com.mapbox.navigation.base.internal.route.isEVRoute

internal class EVRefreshDataProvider(
    private val evDynamicDataHolder: EVDynamicDataHolder,
) {

    fun get(initialRouteOptions: RouteOptions): Map<String, String> {
        val result = hashMapOf<String, String>()
        if (initialRouteOptions.isEVRoute()) {
            result[ROUTE_OPTIONS_KEY_ENGINE] = ROUTE_OPTIONS_VALUE_ELECTRIC
            result.putAll(
                evDynamicDataHolder.currentData(initialRouteOptions.unrecognizedJsonProperties!!),
            )
            result.limitInitialChargeToMaxCharge()
        }
        return result
    }

    private fun MutableMap<String, String>.limitInitialChargeToMaxCharge() {
        val maxCharge = this[KEY_MAX_CHARGE]?.toIntOrNull()?.takeIf { it >= 1 } ?: return
        val initialCharge = this[KEY_INITIAL_CHARGE]?.toIntOrNull() ?: return
        if (initialCharge > maxCharge) {
            this[KEY_INITIAL_CHARGE] = maxCharge.toString()
        }
    }

    private companion object {
        const val KEY_MAX_CHARGE = "ev_max_charge"
        const val KEY_INITIAL_CHARGE = "ev_initial_charge"
    }
}
