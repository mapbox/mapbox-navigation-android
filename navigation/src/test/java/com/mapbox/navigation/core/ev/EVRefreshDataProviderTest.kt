package com.mapbox.navigation.core.ev

import com.google.gson.JsonPrimitive
import com.mapbox.navigation.testing.factories.createRouteOptions
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class EVRefreshDataProviderTest {

    private val evDynamicDataHolder = mockk<EVDynamicDataHolder>(relaxed = true)

    private val sut = EVRefreshDataProvider(evDynamicDataHolder)

    @Test
    fun `non EV route`() {
        val options = createRouteOptions(unrecognizedProperties = null)

        assertEquals(emptyMap<String, String>(), sut.get(options))
        verify(exactly = 0) { evDynamicDataHolder.currentData(any()) }
    }

    @Test
    fun `EV route empty data`() {
        val unrecognizedProperties = mapOf(
            "engine" to JsonPrimitive("electric"),
            "aaa" to JsonPrimitive(11),
        )
        every {
            evDynamicDataHolder.currentData(unrecognizedProperties)
        } returns emptyMap()
        val options = createRouteOptions(unrecognizedProperties = unrecognizedProperties)

        assertEquals(mapOf("engine" to "electric"), sut.get(options))
    }

    @Test
    fun `EV route non empty data`() {
        val unrecognizedProperties = mapOf(
            "engine" to JsonPrimitive("electric"),
            "aaa" to JsonPrimitive(11),
        )
        every {
            evDynamicDataHolder.currentData(unrecognizedProperties)
        } returns mapOf("aa" to "bb", "ccc" to "ddd")
        val options = createRouteOptions(unrecognizedProperties = unrecognizedProperties)

        assertEquals(
            mapOf(
                "engine" to "electric",
                "aa" to "bb",
                "ccc" to "ddd",
            ),
            sut.get(options),
        )
    }

    @Test
    fun `initial charge above max charge is limited to max charge`() {
        val result = refreshData(mapOf("ev_initial_charge" to "38000", "ev_max_charge" to "35000"))

        assertEquals("35000", result["ev_initial_charge"])
        assertEquals("35000", result["ev_max_charge"])
    }

    @Test
    fun `initial charge below max charge is not changed`() {
        val result = refreshData(mapOf("ev_initial_charge" to "20000", "ev_max_charge" to "35000"))

        assertEquals("20000", result["ev_initial_charge"])
        assertEquals("35000", result["ev_max_charge"])
    }

    @Test
    fun `initial charge from route options is limited to max charge`() {
        val result = refreshData(
            update = mapOf("ev_max_charge" to "35000"),
            routeOptionsData = mapOf("ev_initial_charge" to "40000"),
        )

        assertEquals("35000", result["ev_initial_charge"])
    }

    @Test
    fun `initial charge is not changed without max charge`() {
        val result = refreshData(mapOf("ev_initial_charge" to "38000"))

        assertEquals("38000", result["ev_initial_charge"])
        assertFalse(result.containsKey("ev_max_charge"))
    }

    @Test
    fun `zero max charge is forwarded and does not limit initial charge`() {
        val result = refreshData(mapOf("ev_initial_charge" to "38000", "ev_max_charge" to "0"))

        assertEquals("38000", result["ev_initial_charge"])
        assertEquals("0", result["ev_max_charge"])
    }

    @Test
    fun `non numeric initial charge is forwarded unchanged`() {
        val result = refreshData(mapOf("ev_initial_charge" to "abc", "ev_max_charge" to "35000"))

        assertEquals("abc", result["ev_initial_charge"])
        assertEquals("35000", result["ev_max_charge"])
    }

    @Test
    fun `max charge of route options is not sent without an update`() {
        val result = refreshData(
            update = emptyMap(),
            routeOptionsData = mapOf("ev_max_charge" to "40000"),
        )

        assertFalse(result.containsKey("ev_max_charge"))
    }

    private fun refreshData(
        update: Map<String, String>,
        routeOptionsData: Map<String, String> = emptyMap(),
    ): Map<String, String> {
        val holder = EVDynamicDataHolder().apply { updateData(update) }
        val unrecognizedProperties = mapOf("engine" to JsonPrimitive("electric")) +
            routeOptionsData.mapValues { JsonPrimitive(it.value) }
        val options = createRouteOptions(unrecognizedProperties = unrecognizedProperties)
        return EVRefreshDataProvider(holder).get(options)
    }
}
