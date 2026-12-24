package com.mapbox.navigation.gradle

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/**
 * Applies `com.mapbox.android.sdk.versions`, which writes the module's version to
 * `src/main/assets/sdk_versions`, and turns BuildConfig on: that plugin reads every variant's
 * BuildConfig generation task, and the build fails to configure without one.
 */
class SdkVersionsPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
        pluginManager.withPlugin("com.android.library") {
            extensions.configure<LibraryExtension> {
                buildFeatures.buildConfig = true
            }
        }
        pluginManager.apply("com.mapbox.android.sdk.versions")
    }
}
