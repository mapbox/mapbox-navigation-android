package com.mapbox.navigation.ui.androidauto.navigation

import android.content.Context
import android.text.SpannableString
import androidx.car.app.model.Distance
import androidx.test.core.app.ApplicationProvider
import com.mapbox.navigation.base.formatter.DistanceFormatterOptions
import com.mapbox.navigation.base.formatter.Rounding
import com.mapbox.navigation.base.formatter.UnitType
import com.mapbox.navigation.ui.androidauto.MapboxCarOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class OptionsCarDistanceFormatterTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val carOptions = MapboxCarOptions()
    private var defaultOptions = distanceFormatterOptions(UnitType.METRIC)
    private val sut = OptionsCarDistanceFormatter(carOptions) { defaultOptions }

    @Test
    fun `formats with the default options when no formatter is customized`() {
        assertEquals(Distance.UNIT_KILOMETERS_P1, sut.carDistance(1234.0).displayUnit)
    }

    @Test
    fun `follows a change of the default options`() {
        sut.carDistance(1234.0)

        defaultOptions = distanceFormatterOptions(UnitType.IMPERIAL)

        assertEquals(Distance.UNIT_MILES_P1, sut.carDistance(1234.0).displayUnit)
    }

    @Test
    fun `formats with the customized formatter`() {
        val customDistance = Distance.create(42.0, Distance.UNIT_YARDS)
        val customText = SpannableString("custom")

        carOptions.applyCustomization(
            MapboxCarOptions.Customization().apply {
                distanceFormatter = object : CarDistanceFormatter {
                    override fun formatDistance(distanceMeters: Double) = customText
                    override fun carDistance(distanceMeters: Double) = customDistance
                }
            },
        )

        assertSame(customDistance, sut.carDistance(1234.0))
        assertSame(customText, sut.formatDistance(1234.0))
    }

    private fun distanceFormatterOptions(unitType: UnitType) =
        DistanceFormatterOptions.Builder(context)
            .unitType(unitType)
            .roundingIncrement(Rounding.INCREMENT_FIFTY)
            .locale(Locale.US)
            .build()
}
