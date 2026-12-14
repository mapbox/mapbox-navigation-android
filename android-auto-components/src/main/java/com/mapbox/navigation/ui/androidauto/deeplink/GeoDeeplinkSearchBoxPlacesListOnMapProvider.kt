package com.mapbox.navigation.ui.androidauto.deeplink

import com.mapbox.bindgen.Expected
import com.mapbox.bindgen.ExpectedFactory
import com.mapbox.navigation.core.geodeeplink.GeoDeeplink
import com.mapbox.navigation.ui.androidauto.internal.logAndroidAutoFailure
import com.mapbox.navigation.ui.androidauto.location.CarLocationProvider
import com.mapbox.navigation.ui.androidauto.placeslistonmap.PlacesListOnMapProvider
import com.mapbox.navigation.ui.androidauto.search.GetPlacesError
import com.mapbox.navigation.ui.androidauto.search.PlaceRecord
import com.mapbox.navigation.ui.androidauto.search.PlaceRecordMapper
import com.mapbox.navigation.utils.internal.toPoint
import com.mapbox.search.ServiceProvider
import com.mapbox.search.common.CompletionCallback
import com.mapbox.search.record.HistoryRecord
import com.mapbox.search.result.SearchResult

internal class GeoDeeplinkSearchBoxPlacesListOnMapProvider(
    private val geoDeeplinkSearchBox: GeoDeeplinkSearchBox,
    private val geoDeeplink: GeoDeeplink,
) : PlacesListOnMapProvider {

    // The results behind the places of the last request, by place id. The places are requested in
    // a coroutine and picked on the main thread.
    @Volatile
    private var searchResults: Map<String, SearchResult> = emptyMap()

    override suspend fun getPlaces(): Expected<GetPlacesError, List<PlaceRecord>> {
        val origin = CarLocationProvider.getRegisteredInstance().waitForLocationOrNull()?.toPoint()

        val results = geoDeeplinkSearchBox.requestPlaces(geoDeeplink, origin)
            ?: return ExpectedFactory.createError(
                GetPlacesError("Error getting geo deeplink places.", null),
            )

        if (results.isEmpty()) {
            return ExpectedFactory.createError(
                GetPlacesError("No places found for geo deeplink.", null),
            )
        }

        searchResults = results.associateBy { it.id }
        return ExpectedFactory.createValue(
            results.map(PlaceRecordMapper::fromSearchResult),
        )
    }

    /**
     * Adds the picked place to the Search SDK history.
     *
     * A place picked on the search screen is resolved with `SearchEngine.select`, which adds it to
     * the history. The geo deeplink places come from a one-step forward or reverse search, which
     * does not, so the picked one is added here.
     */
    internal fun addToHistory(placeRecord: PlaceRecord) {
        val searchResult = searchResults[placeRecord.id]
        if (searchResult == null) {
            logAndroidAutoFailure("Geo deeplink place ${placeRecord.id} has no search result")
            return
        }
        val newType = searchResult.newTypes.firstOrNull()
        if (newType == null) {
            logAndroidAutoFailure("Geo deeplink place ${placeRecord.id} has no type")
            return
        }
        val historyRecord = HistoryRecord(
            id = searchResult.id,
            name = searchResult.name,
            descriptionText = searchResult.descriptionText,
            address = searchResult.address,
            routablePoints = searchResult.routablePoints,
            categories = searchResult.categories,
            makiIcon = searchResult.makiIcon,
            coordinate = searchResult.coordinate,
            metadata = searchResult.metadata,
            newType = newType,
            timestamp = System.currentTimeMillis(),
        )
        ServiceProvider.INSTANCE.historyDataProvider().upsert(
            historyRecord,
            object : CompletionCallback<Unit> {
                override fun onComplete(result: Unit) = Unit

                override fun onError(e: Exception) {
                    logAndroidAutoFailure("Failed to add a geo deeplink place to history", e)
                }
            },
        )
    }

    @Deprecated("Use coroutine scope cancellation instead.")
    override fun cancel() {
        geoDeeplinkSearchBox.cancel()
    }
}
