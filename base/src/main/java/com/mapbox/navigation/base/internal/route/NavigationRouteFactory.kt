package com.mapbox.navigation.base.internal.route

import androidx.annotation.RestrictTo
import androidx.annotation.WorkerThread
import com.mapbox.navigation.base.internal.route.parsing.ResponseToParse
import com.mapbox.navigation.base.internal.route.parsing.parser.nn.toNavigationRouteFromNativeContext
import com.mapbox.navigation.base.internal.route.parsing.setupParsing
import com.mapbox.navigation.base.internal.route.testing.toDataRefJava
import com.mapbox.navigation.base.route.NavigationRoute
import com.mapbox.navigation.utils.internal.Time
import com.mapbox.navigator.RouteInterface
import kotlinx.coroutines.runBlocking

@WorkerThread
fun createNavigationRoutes(
    directionsResponseJson: String,
    routeRequestUrl: String,
    @com.mapbox.navigation.base.route.RouterOrigin
    routerOrigin: String,
) = runBlocking {
    setupParsing(nativeRoute = false).parseDirectionsResponse(
        ResponseToParse(
            responseBody = directionsResponseJson.toDataRefJava(),
            routeRequest = routeRequestUrl,
            routerOrigin = routerOrigin,
        ),
    ).getOrThrow().routes
}

/**
 * Builds a [NavigationRoute] for a route NN has already parsed. The route model is built from the
 * native route context, the same way as with the native route object option, so nothing is parsed
 * again.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
fun RouteInterface.toNativeRouteObjectNavigationRoute(): NavigationRoute =
    toNavigationRouteFromNativeContext(Time.SystemClockImpl.seconds())
