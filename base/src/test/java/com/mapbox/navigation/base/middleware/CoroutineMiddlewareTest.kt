package com.mapbox.navigation.base.middleware

import com.mapbox.common.dispatchers.SdkDispatchersTestRule
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.testing.LoggingFrontendTestRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalPreviewMapboxNavigationAPI::class, ExperimentalCoroutinesApi::class)
class CoroutineMiddlewareTest {

    @get:Rule
    val dispatchersRule = SdkDispatchersTestRule()

    @get:Rule
    val loggingRule = LoggingFrontendTestRule()

    private val context = object : MiddlewareContext {}
    private val middleware = TestMiddleware()

    @Test
    fun `attaching again cancels coroutines of the previous attach`() {
        middleware.onAttached(context)
        val firstMain = middleware.launchInMain()
        val firstIo = middleware.launchInIo()

        middleware.onAttached(context)

        assertTrue(firstMain.isCancelled)
        assertTrue(firstIo.isCancelled)
        assertTrue(middleware.isAttached)
    }

    @Test
    fun `scopes of the current attach stay active`() {
        middleware.onAttached(context)
        middleware.onAttached(context)

        val main = middleware.launchInMain()
        val io = middleware.launchInIo()

        assertFalse(main.isCancelled)
        assertFalse(io.isCancelled)
    }

    @Test
    fun `detach cancels coroutines`() {
        middleware.onAttached(context)
        val main = middleware.launchInMain()
        val io = middleware.launchInIo()

        middleware.detach()

        assertTrue(main.isCancelled)
        assertTrue(io.isCancelled)
        assertFalse(middleware.isAttached)
    }

    private class TestMiddleware : CoroutineMiddleware<MiddlewareContext>() {
        fun launchInMain(): Job = mainScope.launch { awaitCancellation() }
        fun launchInIo(): Job = ioScope.launch { awaitCancellation() }
    }
}
