package com.mapbox.navigation.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.withType

/**
 * Adds the libraries the modules' unit tests share to `testImplementation`. When CI provides a
 * Maven mirror for the Android jars Robolectric downloads (`ROBOLECTRIC_MAVEN_REPO_URL`,
 * `ROBOLECTRIC_MAVEN_REPO_USERNAME`, `ROBOLECTRIC_MAVEN_REPO_PASSWORD`), points the tests at it.
 */
class UnitTestingPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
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
