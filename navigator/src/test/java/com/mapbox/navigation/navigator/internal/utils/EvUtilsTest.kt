package com.mapbox.navigation.navigator.internal.utils

import com.mapbox.navigation.testing.LoggingFrontendTestRule
import com.mapbox.navigator.CurveElement
import com.mapbox.navigator.EvExtraQueryParameters
import com.mapbox.navigator.EvStateData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class EvUtilsTest {

    @get:Rule
    val noLoggerRule = LoggingFrontendTestRule()

    @Test
    fun toEvStateDataMinimalValid() {
        val input = mapOf(
            "ev_initial_charge" to "10",
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
        )
        val expected = EvStateData(
            10,
            listOf(CurveElement(1.0f, 2.0f), CurveElement(3.0f, 4.0f)),
            null,
            null,
            null,
            null,
            emptyList(),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
        )

        assertEquals(expected, input.toEvStateData())
    }

    @Test
    fun toEvStateDataFilled() {
        val input = mapOf(
            "ev_initial_charge" to "10",
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
            "ev_freeflow_consumption_curve" to "9.0,10.0;11.0,12.0",
            "ev_curve_blending_ratio" to "13.0,14.0;15.0,16.0",
            "auxiliary_consumption" to "5",
            "ev_pre_conditioning_time" to "7",
            "ev_unconditioned_charging_curve" to "5.0,6.0;7.0,8.0",
            "ev_additional_parameters" to "key1:value1,key2:value2",
            "ev_battery_temperature" to "25.0",
            "ev_battery_charging_power_at_temperature" to "-5.0,10.0;0.0,100.0",
            "ev_battery_charging_power_optimal_temperature" to "10.0,-5.0;100.0,0.0",
            "ev_battery_heating_parameters" to "1.0,2.0,3.0",
            "ev_max_charge" to "50000",
        )
        val expected = EvStateData(
            10,
            listOf(CurveElement(1.0f, 2.0f), CurveElement(3.0f, 4.0f)),
            listOf(CurveElement(9.0f, 10.0f), CurveElement(11.0f, 12.0f)),
            listOf(CurveElement(13.0f, 14.0f), CurveElement(15.0f, 16.0f)),
            5,
            7,
            listOf(CurveElement(5.0f, 6.0f), CurveElement(7.0f, 8.0f)),
            hashMapOf("key1" to "value1", "key2" to "value2"),
            25.0f,
            listOf(CurveElement(-5.0f, 10.0f), CurveElement(0.0f, 100.0f)),
            listOf(CurveElement(10.0f, -5.0f), CurveElement(100.0f, 0.0f)),
            listOf(1.0f, 2.0f, 3.0f),
            50000,
            null,
        )

        assertEquals(expected, input.toEvStateData())
    }

    @Test
    fun additionalParametersPreserveInsertionOrder() {
        val input = mapOf(
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
            "ev_additional_parameters" to "key1:value1,key2:value2,key3:value3",
        )

        assertEquals(
            listOf("key1", "key2", "key3"),
            input.toEvStateData().evAdditionalParameters!!.keys.toList(),
        )
    }

    @Test
    fun additionalParametersSkipEntriesWithoutColon() {
        val input = mapOf(
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
            "ev_additional_parameters" to "key1:value1,invalid,key2:value2",
        )

        assertEquals(
            hashMapOf("key1" to "value1", "key2" to "value2"),
            input.toEvStateData().evAdditionalParameters,
        )
    }

    @Test
    fun emptyInitialCharge() {
        val input = mapOf(
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
        )

        assertEquals(0, input.toEvStateData().evInitialCharge)
    }

    @Test
    fun invalidInitialCharge() {
        val input = mapOf(
            "ev_initial_charge" to "string",
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
        )

        assertEquals(0, input.toEvStateData().evInitialCharge)
    }

    @Test
    fun invalidPreConditioningTime() {
        val input = mapOf(
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
            "ev_pre_conditioning_time" to "string",
        )

        assertNull(input.toEvStateData().evPreConditioningTime)
    }

    @Test
    fun invalidAuxConsumption() {
        val input = mapOf(
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
            "auxiliary_consumption" to "string",
        )

        assertNull(input.toEvStateData().auxiliaryConsumption)
    }

    @Test
    fun invalidCurveElements() {
        val input = mapOf(
            "energy_consumption_curve" to "invalid",
        )

        assertEquals(emptyList<CurveElement>(), input.toEvStateData().energyConsumptionCurve)
    }

    @Test
    fun invalidSingleCurveElements() {
        val input = mapOf(
            "energy_consumption_curve" to "1.0,2.0;invalid;3.0,4.0",
        )

        assertEquals(emptyList<CurveElement>(), input.toEvStateData().energyConsumptionCurve)
    }

    @Test
    fun invalidFreeflowCurveElements() {
        val input = mapOf(
            "ev_freeflow_consumption_curve" to "invalid",
        )

        assertEquals(emptyList<CurveElement>(), input.toEvStateData().evFreeflowConsumptionCurve)
    }

    @Test
    fun invalidSingleFreeflowCurveElements() {
        val input = mapOf(
            "ev_freeflow_consumption_curve" to "1.0,2.0;invalid;3.0,4.0",
        )

        assertEquals(emptyList<CurveElement>(), input.toEvStateData().evFreeflowConsumptionCurve)
    }

    @Test
    fun invalidBatteryTemperature() {
        val input = mapOf(
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
            "ev_battery_temperature" to "invalid",
        )

        assertNull(input.toEvStateData().evBatteryTemp)
    }

    @Test
    fun invalidBatteryChargingPowerAtTemperature() {
        val input = mapOf(
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
            "ev_battery_charging_power_at_temperature" to "invalid",
        )

        assertEquals(
            emptyList<CurveElement>(),
            input.toEvStateData().evBatteryChargePowerAtTemp,
        )
    }

    @Test
    fun invalidBatteryChargingPowerOptimalTemperature() {
        val input = mapOf(
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
            "ev_battery_charging_power_optimal_temperature" to "invalid",
        )

        assertEquals(
            emptyList<CurveElement>(),
            input.toEvStateData().evBatteryChargePowerOptimalTemp,
        )
    }

    @Test
    fun invalidBatteryHeatingParameters() {
        val input = mapOf(
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
            "ev_battery_heating_parameters" to "1.0,invalid,3.0",
        )

        assertEquals(
            emptyList<Float>(),
            input.toEvStateData().evBatteryHeating,
        )
    }

    @Test
    fun maxCharge() {
        val input = mapOf("ev_max_charge" to "50000")

        assertEquals(50000, input.toEvStateData().evMaxCharge)
    }

    @Test
    fun emptyMaxCharge() {
        val input = mapOf(
            "energy_consumption_curve" to "1.0,2.0;3.0,4.0",
        )

        assertNull(input.toEvStateData().evMaxCharge)
    }

    @Test
    fun zeroMaxChargeIsForwarded() {
        val input = mapOf("ev_max_charge" to "0")

        assertEquals(0, input.toEvStateData().evMaxCharge)
    }

    @Test
    fun invalidMaxCharge() {
        listOf("abc", "-5", "99999999999", " 50000 ", "50000.0", "5e4").forEach { value ->
            val input = mapOf("ev_max_charge" to value)

            assertNull("value '$value'", input.toEvStateData().evMaxCharge)
        }
    }

    @Test
    fun maxTravelSpeedGoesToExtraQueryParameters() {
        val input = mapOf("max_travel_speed" to "90")

        assertEquals(EvExtraQueryParameters(90f), input.toEvStateData().extraQueryParameters)
    }

    @Test
    fun extraQueryParametersStayUnsetWithoutValidMaxTravelSpeed() {
        assertNull(mapOf("ev_initial_charge" to "10").toEvStateData().extraQueryParameters)
        listOf("", "fast").forEach { value ->
            val input = mapOf("max_travel_speed" to value)

            assertNull("value '$value'", input.toEvStateData().extraQueryParameters)
        }
    }
}
