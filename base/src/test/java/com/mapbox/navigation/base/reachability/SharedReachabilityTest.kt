package com.mapbox.navigation.base.reachability

import com.mapbox.common.NetworkStatus
import com.mapbox.common.ReachabilityInterface
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.testing.LoggingFrontendTestRule
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
class SharedReachabilityTest {

    @get:Rule
    val loggerRule = LoggingFrontendTestRule()

    @Test
    fun `destroy removes the platform listener`() {
        val platform = mockk<ReachabilityInterface>(relaxed = true) {
            every { currentNetworkStatus() } returns NetworkStatus.NOT_REACHABLE
            every { addListener(any()) } returns LISTENER_ID
        }
        val shared = SharedReachability(PlatformReachability(platform))

        shared.destroy()

        verify { platform.removeListener(LISTENER_ID) }
    }

    private companion object {
        const val LISTENER_ID = 7L
    }
}
