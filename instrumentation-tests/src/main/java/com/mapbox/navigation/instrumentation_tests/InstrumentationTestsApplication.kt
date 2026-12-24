package com.mapbox.navigation.instrumentation_tests

import android.app.Application
import android.os.Looper
import com.mapbox.annotation.MapboxExperimental
import com.mapbox.common.LogConfiguration
import com.mapbox.common.LoggingLevel
import com.mapbox.common.mapboxThread

class InstrumentationTestsApplication : Application() {

    @OptIn(MapboxExperimental::class)
    override fun onCreate() {
        super.onCreate()
        // The Mapbox SDKs are initialized on the Mapbox thread. When that is not the main
        // thread, the initialization can still be running at this point, and a Mapbox call
        // made from here finds no native implementation yet. Queued on the Mapbox thread, the
        // call runs after the initialization, which was queued there first.
        val mapboxHandler = mapboxThread.handler
        if (Looper.myLooper() == mapboxHandler.looper) {
            LogConfiguration.setLoggingLevel(LoggingLevel.DEBUG)
        } else {
            mapboxHandler.post { LogConfiguration.setLoggingLevel(LoggingLevel.DEBUG) }
        }
    }
}
