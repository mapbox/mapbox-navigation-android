package com.mapbox.navigation.testing.ui.utils

import com.mapbox.navigation.core.MapboxNavigationProvider
import com.mapbox.navigation.testing.ui.utils.coroutines.runOnSdkTestThread
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Before each test run verifies that [MapboxNavigation] doesn't exist.
 *
 * After each test run ensures that [MapboxNavigation] is destroyed.
 *
 * Both run on the thread the tests call the SDK from, see [runOnSdkTestThread]: the main thread
 * unless the test run asks for the Mapbox thread.
 */
class MapboxNavigationRule : TestWatcher() {
    override fun starting(description: Description) {
        runOnSdkTestThread {
            check(MapboxNavigationProvider.isCreated().not())
        }
    }

    override fun finished(description: Description) {
        runOnSdkTestThread {
            MapboxNavigationProvider.destroy()
        }
    }
}
