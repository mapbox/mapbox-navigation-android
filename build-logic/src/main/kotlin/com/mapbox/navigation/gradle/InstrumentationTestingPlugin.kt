package com.mapbox.navigation.gradle

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Sets up the modules' instrumentation tests the same way: the AndroidX test runner, and the
 * AndroidX Test Orchestrator, which runs every test in its own instrumentation process. A module
 * adds its own test libraries and, where tests must not share app data, the `clearPackageData`
 * runner argument.
 */
class InstrumentationTestingPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
        // The plugin ids of the Android app and library plugins, unlike `com.android.base`, are
        // applied once the Android plugin has created its extension and configurations.
        listOf("com.android.application", "com.android.library").forEach { androidPlugin ->
            pluginManager.withPlugin(androidPlugin) {
                extensions.configure(CommonExtension::class.java) {
                    defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                    testOptions.execution = "ANDROIDX_TEST_ORCHESTRATOR"
                }
                dependencies.addProvider("androidTestImplementation", rootLibrary("testRunner"))
                dependencies.addProvider("androidTestUtil", rootLibrary("testOrchestrator"))
            }
        }
    }
}
