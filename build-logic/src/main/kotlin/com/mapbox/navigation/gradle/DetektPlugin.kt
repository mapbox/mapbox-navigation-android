package com.mapbox.navigation.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.JavaExec
import org.gradle.kotlin.dsl.register

/**
 * Adds the `detekt` task, wired into `check`. It runs detekt over the module's `src` with
 * `gradle/detekt-config.yml`, which forbids APIs such as raw `kotlinx.coroutines.Dispatchers`.
 */
class DetektPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
        val detektClasspath = configurations.create("detekt")
        dependencies.addProvider(detektClasspath.name, rootLibrary("detektCli"))

        val inputFiles = fileTree("src") { include("**/*.kt") }

        val detekt = tasks.register<JavaExec>("detekt") {
            group = "verification"
            description = "Check for forbidden API usage " +
                "(e.g. raw kotlinx.coroutines.Dispatchers instead of SdkDispatchers)."
            inputs.files(inputFiles)
            onlyIf { !inputFiles.isEmpty }
            mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
            classpath = detektClasspath
            args("--config", "$rootDir/gradle/detekt-config.yml", "--input", "src")
        }
        tasks.matching { it.name == "check" }.configureEach { dependsOn(detekt) }
    }
}
