package com.mapbox.navigation.base.reachability

import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.utils.internal.logI
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Exposes the platform network status as [networkStatus] and [isReachable].
 * It listens to the platform reachability from creation until [destroy] is called.
 *
 * This class can be used as a singleton or as a property of a class.
 */
@ExperimentalPreviewMapboxNavigationAPI
class SharedReachability internal constructor(
    private val reachability: PlatformReachability,
) {

    constructor() : this(PlatformReachability.create(null))

    private val _networkStatus = MutableStateFlow<NetworkStatus>(NetworkStatus.NotReachable)

    /**
     * Returns state flow with network status.
     */
    val networkStatus = _networkStatus.asStateFlow()

    private val _isReachable = MutableStateFlow(false)

    /**
     * Returns state flow with network reachability state. True if network available.
     */
    val isReachable = _isReachable.asStateFlow()

    private val reachabilityChangedListener = PlatformReachabilityChanged { status ->
        onReachabilityUpdate(status)
    }

    init {
        onReachabilityUpdate(reachability.currentNetworkStatus())
        reachability.addListener(reachabilityChangedListener)
    }

    /**
     * Stops listening to the platform reachability. After this call [networkStatus] and
     * [isReachable] keep their last values and are no longer updated.
     * Call it from the code that created the instance, once no component uses it anymore.
     * Calling it more than once has no effect.
     */
    fun destroy() {
        if (reachability.removeListener(reachabilityChangedListener)) {
            logI(TAG) { "destroy: $this" }
        }
    }

    private fun onReachabilityUpdate(status: NetworkStatus) {
        val isReachable = reachability.isReachable()
        _networkStatus.value = reachability.currentNetworkStatus()
        _isReachable.value = isReachable
        logI(TAG) { "onReachabilityUpdate: ${status::class.simpleName}, $isReachable" }
    }

    companion object {

        private const val TAG = "SharedReachability"
    }
}
