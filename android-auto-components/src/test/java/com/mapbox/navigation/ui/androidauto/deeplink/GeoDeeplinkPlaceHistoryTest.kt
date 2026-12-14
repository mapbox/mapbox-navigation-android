package com.mapbox.navigation.ui.androidauto.deeplink

import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import com.mapbox.geojson.Point
import com.mapbox.navigation.core.geodeeplink.GeoDeeplink
import com.mapbox.navigation.testing.MainCoroutineRule
import com.mapbox.navigation.ui.androidauto.location.CarLocationProvider
import com.mapbox.navigation.ui.androidauto.placeslistonmap.PlacesListOnMapManager
import com.mapbox.navigation.ui.androidauto.placeslistonmap.PlacesListOnMapScreen
import com.mapbox.navigation.ui.androidauto.placeslistonmap.PlacesListState
import com.mapbox.navigation.ui.androidauto.preview.CarRoutePreviewRequest
import com.mapbox.navigation.ui.androidauto.screenmanager.MapboxScreen
import com.mapbox.navigation.ui.androidauto.search.PlaceRecord
import com.mapbox.navigation.ui.androidauto.search.SearchCarContext
import com.mapbox.navigation.ui.androidauto.testing.CarAppTestRule
import com.mapbox.navigation.ui.androidauto.testing.MapboxRobolectricTestRunner
import com.mapbox.search.ForwardSearchOptions
import com.mapbox.search.ReverseGeoOptions
import com.mapbox.search.SearchCallback
import com.mapbox.search.SearchEngine
import com.mapbox.search.ServiceProvider
import com.mapbox.search.common.CompletionCallback
import com.mapbox.search.record.HistoryDataProvider
import com.mapbox.search.record.HistoryRecord
import com.mapbox.search.result.NewSearchResultType
import com.mapbox.search.result.SearchResult
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * A place picked from the geo deeplink list, for example after "Navigate to coffee shop" through
 * the voice assistant, is added to the Search SDK history, like a place picked on the search
 * screen. The search screen resolves the picked suggestion with `SearchEngine.select`, which adds
 * it to the history. The geo deeplink places come from a one-step forward or reverse search, which
 * does not.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GeoDeeplinkPlaceHistoryTest : MapboxRobolectricTestRunner() {

    @get:Rule
    val carAppTestRule = CarAppTestRule()

    @get:Rule
    val coroutineRule = MainCoroutineRule()

    private val coordinate = Point.fromLngLat(4.89, 52.37)
    private val searchResult = searchResult(newTypes = listOf(NewSearchResultType.POI))
    private val searchEngine = mockk<SearchEngine>()
    private val historyRecord = slot<HistoryRecord>()
    private var upsertFails = false
    private val historyDataProvider = mockk<HistoryDataProvider> {
        every {
            upsert(capture(historyRecord), any<CompletionCallback<Unit>>())
        } answers {
            val callback = secondArg<CompletionCallback<Unit>>()
            if (upsertFails) callback.onError(Exception("disk full")) else callback.onComplete(Unit)
            mockk(relaxed = true)
        }
    }

    private val routePreviewRequest = mockk<CarRoutePreviewRequest>(relaxed = true)
    private val aCarContext = mockk<CarContext>(relaxed = true) {
        every { getCarService(AppManager::class.java) } returns mockk(relaxed = true)
    }
    private val searchCarContext: SearchCarContext = mockk(relaxed = true) {
        every { carContext } returns aCarContext
        every { routePreviewRequest } returns this@GeoDeeplinkPlaceHistoryTest.routePreviewRequest
    }
    private val placeClicks = MutableSharedFlow<PlaceRecord>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val manager = mockk<PlacesListOnMapManager>(relaxed = true) {
        every { placeRecords } returns MutableStateFlow(emptyList())
        every { placeClicks } returns this@GeoDeeplinkPlaceHistoryTest.placeClicks
        every { state } returns MutableStateFlow<PlacesListState>(PlacesListState.Loading)
    }

    @Before
    fun setUp() {
        mockkObject(CarLocationProvider)
        every { CarLocationProvider.getRegisteredInstance() } returns mockk {
            coEvery { waitForLocationOrNull() } returns null
        }
        mockkObject(ServiceProvider.Companion)
        every { ServiceProvider.INSTANCE } returns mockk {
            every { historyDataProvider() } returns this@GeoDeeplinkPlaceHistoryTest
                .historyDataProvider
        }
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `a place found by name and picked from the list is added to the search history`() =
        runTest {
            givenForwardResults(listOf(searchResult))
            val provider = provider(placeQuery = QUERY)
            val place = provider.getPlaces().value!!.single()

            pick(place, onPlaceSelected = provider::addToHistory)

            verify { routePreviewRequest.request(place, any()) }
            verify(exactly = 1) { historyDataProvider.upsert(any(), any()) }
            with(historyRecord.captured) {
                assertEquals("poi-id", id)
                assertEquals("Coffee shop", name)
                assertEquals("Main street 1", descriptionText)
                assertEquals(coordinate, this.coordinate)
                assertEquals(listOf("cafe"), categories)
                assertEquals(NewSearchResultType.POI, newType)
            }
        }

    @Test
    fun `a place found by coordinates and picked from the list is added to the search history`() =
        runTest {
            every {
                searchEngine.search(any<ReverseGeoOptions>(), any<SearchCallback>())
            } answers {
                secondArg<SearchCallback>().onResults(listOf(searchResult), mockk())
                mockk(relaxed = true)
            }
            val provider = provider(point = coordinate)
            val place = provider.getPlaces().value!!.single()

            pick(place, onPlaceSelected = provider::addToHistory)

            verify { routePreviewRequest.request(place, any()) }
            assertEquals("poi-id", historyRecord.captured.id)
        }

    @Test
    fun `a places list without the history callback does not write the search history`() =
        runTest {
            givenForwardResults(listOf(searchResult))
            val provider = provider(placeQuery = QUERY)
            val place = provider.getPlaces().value!!.single()

            pick(place)

            verify { routePreviewRequest.request(place, any()) }
            verify(exactly = 0) { historyDataProvider.upsert(any(), any()) }
        }

    @Test
    fun `a failure to write the search history does not stop the route request`() = runTest {
        upsertFails = true
        givenForwardResults(listOf(searchResult))
        val provider = provider(placeQuery = QUERY)
        val place = provider.getPlaces().value!!.single()

        pick(place, onPlaceSelected = provider::addToHistory)

        verify { routePreviewRequest.request(place, any()) }
        verify(exactly = 1) { historyDataProvider.upsert(any(), any()) }
    }

    @Test
    fun `a place without a result type is not added to the search history`() = runTest {
        givenForwardResults(listOf(searchResult(newTypes = emptyList())))
        val provider = provider(placeQuery = QUERY)
        val place = provider.getPlaces().value!!.single()

        pick(place, onPlaceSelected = provider::addToHistory)

        verify { routePreviewRequest.request(place, any()) }
        verify(exactly = 0) { historyDataProvider.upsert(any(), any()) }
    }

    @Test
    fun `a place from an earlier list is not added to the search history after a new search`() =
        runTest {
            givenForwardResults(listOf(searchResult(id = "earlier-id")))
            val provider = provider(placeQuery = QUERY)
            val earlierPlace = provider.getPlaces().value!!.single()
            givenForwardResults(listOf(searchResult))
            provider.getPlaces()

            pick(earlierPlace, onPlaceSelected = provider::addToHistory)

            verify { routePreviewRequest.request(earlierPlace, any()) }
            verify(exactly = 0) { historyDataProvider.upsert(any(), any()) }
        }

    private fun searchResult(
        newTypes: List<String> = listOf(NewSearchResultType.POI),
        id: String = "poi-id",
    ) = mockk<SearchResult> {
        every { this@mockk.id } returns id
        every { name } returns "Coffee shop"
        every { coordinate } returns this@GeoDeeplinkPlaceHistoryTest.coordinate
        every { descriptionText } returns "Main street 1"
        every { categories } returns listOf("cafe")
        every { address } returns null
        every { routablePoints } returns null
        every { makiIcon } returns "cafe"
        every { metadata } returns null
        every { this@mockk.newTypes } returns newTypes
    }

    private fun givenForwardResults(results: List<SearchResult>) {
        every {
            searchEngine.forward(QUERY, any<ForwardSearchOptions>(), any<SearchCallback>())
        } answers {
            thirdArg<SearchCallback>().onResults(results, mockk())
            mockk(relaxed = true)
        }
    }

    private fun provider(
        point: Point? = null,
        placeQuery: String? = null,
    ): GeoDeeplinkSearchBoxPlacesListOnMapProvider {
        val geoDeeplink = mockk<GeoDeeplink> {
            every { this@mockk.point } returns point
            every { this@mockk.placeQuery } returns placeQuery
        }
        return GeoDeeplinkSearchBoxPlacesListOnMapProvider(
            GeoDeeplinkSearchBox(searchEngine),
            geoDeeplink,
        )
    }

    private fun pick(place: PlaceRecord, onPlaceSelected: ((PlaceRecord) -> Unit)? = null) {
        val screen = if (onPlaceSelected == null) {
            PlacesListOnMapScreen(searchCarContext, mockk(), MapboxScreen.FAVORITES, manager)
        } else {
            PlacesListOnMapScreen(
                searchCarContext,
                mockk(),
                MapboxScreen.GEO_DEEPLINK,
                manager,
                onPlaceSelected,
            )
        }
        (screen.lifecycle as LifecycleRegistry).currentState = Lifecycle.State.RESUMED
        placeClicks.tryEmit(place)
    }

    private companion object {
        const val QUERY = "coffee shop"
    }
}
