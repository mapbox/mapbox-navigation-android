package com.mapbox.navigation.base.reachability

import com.mapbox.common.NetworkStatus
import com.mapbox.common.ReachabilityChanged
import com.mapbox.common.ReachabilityInterface
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Test

@OptIn(ExperimentalPreviewMapboxNavigationAPI::class)
class PlatformReachabilityTest {

    @Test
    fun `adding the same listener twice registers it on the platform once`() {
        val platform = mockk<ReachabilityInterface>(relaxed = true)
        val reachability = PlatformReachability(platform)
        val listener = PlatformReachabilityChanged { }

        reachability.addListener(listener)
        reachability.addListener(listener)

        verify(exactly = 1) { platform.addListener(any()) }
    }

    @Test
    fun `removing a listener while listeners are notified does not throw`() {
        val platformCallback = slot<ReachabilityChanged>()
        val platform = mockk<ReachabilityInterface>(relaxed = true) {
            every { addListener(capture(platformCallback)) } returns LISTENER_ID
        }
        val reachability = PlatformReachability(platform)
        val second = PlatformReachabilityChanged { }
        val first = PlatformReachabilityChanged { reachability.removeListener(second) }
        reachability.addListener(first)
        reachability.addListener(second)

        platformCallback.captured.run(NetworkStatus.REACHABLE_VIA_WI_FI)
    }

    private companion object {
        const val LISTENER_ID = 7L
    }
}
