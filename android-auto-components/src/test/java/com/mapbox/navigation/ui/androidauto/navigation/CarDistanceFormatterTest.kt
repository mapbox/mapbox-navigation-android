package com.mapbox.navigation.ui.androidauto.navigation

import android.content.Context
import androidx.car.app.model.Distance
import androidx.test.core.app.ApplicationProvider
import com.mapbox.navigation.base.formatter.DistanceFormatterOptions
import com.mapbox.navigation.base.formatter.Rounding
import com.mapbox.navigation.base.formatter.UnitType
import com.mapbox.navigation.core.MapboxNavigation
import com.mapbox.navigation.core.lifecycle.MapboxNavigationApp
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class CarDistanceFormatterTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        mockkObject(MapboxNavigationApp)
    }

    @After
    fun tearDown() {
        unmockkObject(MapboxNavigationApp)
    }

    @Test(expected = IllegalStateException::class)
    fun `static access throws before a navigation is attached`() {
        every { MapboxNavigationApp.current() } returns null

        CarDistanceFormatter.carDistance(1234.0)
    }

    @Test
    fun `static access formats with the options of the attached navigation`() {
        attachNavigation(UnitType.METRIC)
        assertEquals(
            Distance.UNIT_KILOMETERS_P1,
            CarDistanceFormatter.carDistance(1234.0).displayUnit,
        )
        assertEquals("1.2 km", CarDistanceFormatter.formatDistance(1234.0).toString())

        attachNavigation(UnitType.IMPERIAL)
        assertEquals(Distance.UNIT_MILES_P1, CarDistanceFormatter.carDistance(1234.0).displayUnit)
    }

    private fun attachNavigation(unitType: UnitType) {
        val options = DistanceFormatterOptions.Builder(context)
            .unitType(unitType)
            .roundingIncrement(Rounding.INCREMENT_FIFTY)
            .locale(Locale.US)
            .build()
        val mapboxNavigation = mockk<MapboxNavigation> {
            every { navigationOptions.distanceFormatterOptions } returns options
        }
        every { MapboxNavigationApp.current() } returns mapboxNavigation
    }
}
