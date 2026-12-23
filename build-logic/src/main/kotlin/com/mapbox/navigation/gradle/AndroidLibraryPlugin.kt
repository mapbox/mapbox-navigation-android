package com.mapbox.navigation.gradle

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/**
 * Applies the Android library and Kotlin plugins with the settings the SDK's library modules share:
 * compile and min SDK from the version catalog, Java 8, the AndroidX test runner, the consumer
 * ProGuard rules, and the target SDK of tests and lint (a library's `defaultConfig.targetSdk` is
 * deprecated). A module sets its `namespace` and whatever it needs differently.
 */
class AndroidLibraryPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
        pluginManager.apply("com.android.library")
        pluginManager.apply("kotlin-android")

        val targetSdk = rootVersion("targetSdkVersion").toInt()
        extensions.configure<LibraryExtension> {
            compileSdk = rootVersion("compileSdkVersion").toInt()
            defaultConfig {
                minSdk = rootVersion("minSdkVersion").toInt()
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                consumerProguardFiles("proguard-rules.pro", "../proguard/proguard-project.pro")
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_1_8
                targetCompatibility = JavaVersion.VERSION_1_8
            }
            testOptions.targetSdk = targetSdk
            lint.targetSdk = targetSdk
        }
    }
}
