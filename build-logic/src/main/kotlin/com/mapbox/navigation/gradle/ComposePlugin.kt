package com.mapbox.navigation.gradle

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Turns Jetpack Compose on for an Android library or app, with the Compose compiler version from
 * the version catalog. The module still declares its Compose dependencies (the BOM is
 * `libs.composeBom`).
 */
class ComposePlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
        pluginManager.withPlugin("com.android.base") {
            extensions.configure(CommonExtension::class.java) {
                buildFeatures.compose = true
                composeOptions.kotlinCompilerExtensionVersion = rootVersion("composeCompiler")
            }
        }
    }
}
