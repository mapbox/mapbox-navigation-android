package com.mapbox.navigation.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.JavaExec
import org.gradle.kotlin.dsl.register

/**
 * Adds the `ktlint` task (wired into `check`) and the `ktlintFormat` task. Both run ktlint over
 * the module's `src` Kotlin files.
 */
class KtlintPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
        val ktlintClasspath = configurations.create("ktlint")
        dependencies.addProvider(ktlintClasspath.name, rootLibrary("ktlint"))

        val inputFiles = fileTree("src") { include("**/*.kt") }

        val ktlint = tasks.register<JavaExec>("ktlint") {
            group = "verification"
            description = "Check Kotlin code style."
            inputs.files(inputFiles)
            mainClass.set("com.pinterest.ktlint.Main")
            classpath = ktlintClasspath
            args("src/**/*.kt")
        }
        tasks.named("check") { dependsOn(ktlint) }

        tasks.register<JavaExec>("ktlintFormat") {
            group = "formatting"
            description = "Fix Kotlin code style deviations."
            mainClass.set("com.pinterest.ktlint.Main")
            classpath = ktlintClasspath
            // ktlint -F reflects into java.lang, which JDK 16 and later block unless the package is opened.
            jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
            args("-F", "src/**/*.kt")
        }
    }
}
