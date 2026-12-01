package com.mapbox.navigation.base.middleware

import com.mapbox.common.dispatchers.SdkDispatchersTestRule
import com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI
import com.mapbox.navigation.testing.LoggingFrontendTestRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalPreviewMapboxNavigationAPI::class, ExperimentalCoroutinesApi::class)
class MiddlewareRegistryTest {

    // coroutines run only on runCurrent, so each step is settled before the assertions
    @get:Rule
    val dispatchersRule = SdkDispatchersTestRule(StandardTestDispatcher())

    @get:Rule
    val loggingRule = LoggingFrontendTestRule()

    private val context = object : MiddlewareContext {}
    private val registry = MiddlewareRegistry<MiddlewareContext>()
    private val blockJobs = mutableListOf<Job>()

    @Test
    fun `block runs while attached and is cancelled on detach`() =
        runTest(dispatchersRule.dispatcher) {
            backgroundScope.launch { registry.repeatOnAttached { recordBlock() } }
            runCurrent()

            registry.onAttached(context)
            runCurrent()

            assertEquals(1, blockJobs.size)
            assertTrue(blockJobs[0].isActive)

            registry.detach()
            runCurrent()

            assertTrue(blockJobs[0].isCancelled)
            assertEquals(1, blockJobs.size)
        }

    @Test
    fun `attaching again with an equal context relaunches the block`() =
        runTest(dispatchersRule.dispatcher) {
            backgroundScope.launch { registry.repeatOnAttached { recordBlock() } }
            runCurrent()
            registry.onAttached(context)
            runCurrent()

            registry.onAttached(context)
            runCurrent()

            assertEquals(2, blockJobs.size)
            assertTrue(blockJobs[0].isCancelled)
            assertTrue(blockJobs[1].isActive)
        }

    @Test
    fun `block runs again after detach and attach`() = runTest(dispatchersRule.dispatcher) {
        backgroundScope.launch { registry.repeatOnAttached { recordBlock() } }
        runCurrent()
        registry.onAttached(context)
        runCurrent()
        registry.detach()
        runCurrent()

        registry.onAttached(context)
        runCurrent()

        assertEquals(2, blockJobs.size)
        assertTrue(blockJobs[1].isActive)
    }

    @Test
    fun `launching before the first attach waits for it`() = runTest(dispatchersRule.dispatcher) {
        val job = registry.launchOnAttached { recordBlock() }
        runCurrent()

        assertTrue(job.isActive)
        assertEquals(0, blockJobs.size)

        registry.onAttached(context)
        runCurrent()

        assertEquals(1, blockJobs.size)
        job.cancel()
        registry.detach()
    }

    private suspend fun recordBlock() {
        currentCoroutineContext()[Job]?.let { blockJobs.add(it) }
        awaitCancellation()
    }
}
