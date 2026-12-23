package com.mapbox.navigation.gradle

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.withType

/**
 * Sets up the modules' unit tests: Android framework stubs return default values instead of
 * throwing, the tests (Robolectric) get the merged Android resources and manifest, and the
 * libraries and test helper modules the tests share are added to `testImplementation`. When CI
 * provides a Maven mirror for the Android jars Robolectric downloads (`ROBOLECTRIC_MAVEN_REPO_URL`,
 * `ROBOLECTRIC_MAVEN_REPO_USERNAME`, `ROBOLECTRIC_MAVEN_REPO_PASSWORD`), points the tests at it.
 */
class UnitTestingPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
        pluginManager.withPlugin("com.android.base") {
            extensions.configure(CommonExtension::class.java) {
                testOptions.unitTests.isReturnDefaultValues = true
                testOptions.unitTests.isIncludeAndroidResources = true
            }
        }

        // In the SDK build the helpers are projects. A build that includes the SDK build refers to
        // them by coordinates, which Gradle substitutes with those projects.
        listOf("libtesting-utils", "libtesting-navigation-util")
            .filter { it != name }
            .forEach { helper ->
                val dependency = if (rootProject.findProject(":$helper") != null) {
                    dependencies.project(mapOf("path" to ":$helper"))
                } else {
                    dependencies.create("com.mapbox.testing:$helper")
                }
                dependencies.add("testImplementation", dependency)
            }

        listOf(
            "androidxTestJunit",
            "junit",
            "coroutinesTestAndroid",
            "mockk",
            "mockito",
            "robolectric",
            "kotlinReflect",
            "mockwebserver",
        ).forEach { dependencies.addProvider("testImplementation", rootLibrary(it)) }

        val repoUrl = providers.environmentVariable("ROBOLECTRIC_MAVEN_REPO_URL").orNull
        val repoUsername = providers.environmentVariable("ROBOLECTRIC_MAVEN_REPO_USERNAME").orNull
        val repoPassword = providers.environmentVariable("ROBOLECTRIC_MAVEN_REPO_PASSWORD").orNull
        if (!repoUrl.isNullOrEmpty() &&
            !repoUsername.isNullOrEmpty() &&
            !repoPassword.isNullOrEmpty()
        ) {
            tasks.withType<Test>().configureEach {
                systemProperty("robolectric.dependency.repo.url", repoUrl)
                systemProperty("robolectric.dependency.repo.username", repoUsername)
                systemProperty("robolectric.dependency.repo.password", repoPassword)
            }
        }
    }
}
