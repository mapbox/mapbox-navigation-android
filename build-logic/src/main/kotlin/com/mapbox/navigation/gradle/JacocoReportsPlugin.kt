package com.mapbox.navigation.gradle

import com.android.build.gradle.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.gradle.testing.jacoco.plugins.JacocoPluginExtension
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import org.gradle.testing.jacoco.tasks.JacocoReport

/**
 * Adds Jacoco coverage to a library module's unit tests: `jacocoTest<Variant>UnitTestReport` for
 * each build variant, with XML and HTML reports in `build/jacoco/`, and `jacocoTestReport` running
 * all of them. The `*-unit-tests-jacoco` make targets run them; CI runs the tests without coverage.
 * Without a report in the build, tests run without the Jacoco agent.
 */
class JacocoReportsPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
        pluginManager.apply("jacoco")
        extensions.configure<JacocoPluginExtension> {
            toolVersion = rootVersion("jacoco")
        }
        tasks.withType<Test>().configureEach {
            extensions.configure<JacocoTaskExtension> {
                // Robolectric loads classes without a code source location.
                isIncludeNoLocationClasses = true
                excludes = listOf("jdk.internal.*")
            }
        }
        // Only the report tasks read the agent's output, so the tests run with the agent only when
        // a report is part of the build (e.g. `make core-unit-tests-release-jacoco`, not CI's
        // `make core-unit-tests-release`).
        gradle.taskGraph.whenReady {
            val coverageRequested = allTasks.any { it is JacocoReport }
            allTasks.filterIsInstance<Test>().filter { it.project == project }.forEach {
                it.extensions.getByType<JacocoTaskExtension>().isEnabled = coverageRequested
            }
        }

        val jacocoTestReport = tasks.register("jacocoTestReport") {
            group = "reporting"
        }
        extensions.getByType<LibraryExtension>().libraryVariants.all {
            val variantName = name.replaceFirstChar { it.uppercase() }
            val testTask = tasks.named<Test>("test${variantName}UnitTest")
            val javaClasses = javaCompileProvider.flatMap { it.destinationDirectory }
            val sourceDirs = sourceSets.flatMap { it.javaDirectories }
            val hasKotlin = plugins.hasPlugin("kotlin-android")
            val kotlinClasses = layout.buildDirectory.dir("tmp/kotlin-classes/$name")
            val description = "Generates Jacoco coverage reports for the $name variant."

            val report = tasks.register<JacocoReport>("jacocoTest${variantName}UnitTestReport") {
                dependsOn(testTask)
                group = "reporting"
                this.description = description
                executionData.setFrom(
                    testTask.map { it.extensions.getByType<JacocoTaskExtension>().destinationFile },
                )
                sourceDirectories.setFrom(sourceDirs)
                val classTrees = listOfNotNull(javaClasses, kotlinClasses.takeIf { hasKotlin })
                    .map { dir -> fileTree(dir) { exclude(EXCLUDED_CLASSES) } }
                classDirectories.setFrom(classTrees)
                reports {
                    xml.required.set(true)
                    csv.required.set(false)
                    html.required.set(true)
                    xml.outputLocation.set(layout.buildDirectory.file("jacoco/jacoco.xml"))
                    html.outputLocation.set(layout.buildDirectory.dir("jacoco/jacocoHtml"))
                }
            }
            jacocoTestReport.configure { dependsOn(report) }
        }
    }

    private companion object {
        val EXCLUDED_CLASSES = listOf(
            // Android
            "**/R.class",
            "**/R$*.class",
            "**/BuildConfig.*",
            "**/Manifest*.*",
            // Android data binding
            "android/databinding/**/*.class",
            "**/android/databinding/*Binding.class",
            "**/BR.*",
        )
    }
}
