package com.mapbox.navigation.gradle

import com.android.build.gradle.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.JavaExec
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register
import java.io.File

/**
 * Tracks a library module's public API in `api/current.txt` with Metalava: `updateApi` regenerates
 * the file and `checkApi` fails on changes that break it. `-PhidePackage=<package>[,...]` and
 * `-PhideAnnotation=<annotation>[,...]` keep internal API out of the file.
 */
class TrackPublicApisPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
        val metalava = configurations.create("metalava")
        // Metalava runs from the checked-in jar, so its dependencies are listed here.
        dependencies.add(metalava.name, files("$rootDir/metalava/metalava.jar"))
        METALAVA_DEPENDENCIES.forEach { dependencies.add(metalava.name, it) }

        val android = extensions.getByType<LibraryExtension>()
        android.libraryVariants.all {
            // One variant is enough: the API doesn't differ between them.
            if (buildType.isDebuggable) return@all
            val javaCompile = javaCompileProvider

            fun JavaExec.runMetalava(nullability: List<String>, command: List<String>) {
                classpath = metalava
                mainClass.set("com.android.tools.metalava.Driver")
                doFirst {
                    val compileClasspath = files(android.bootClasspath, javaCompile.get().classpath)
                    args = listOf("--no-banner", "--source-path", "src/main/java") +
                        nullability +
                        listOf(
                            "--hide", "HiddenSuperclass",
                            "--hide", "DeprecationMismatch",
                            "--classpath", compileClasspath.joinToString(File.pathSeparator),
                        ) +
                        command +
                        hiddenApiArgs()
                }
            }

            tasks.register<JavaExec>("updateApi") {
                inputs.dir("src/main/java")
                outputs.file("api/current.txt")
                runMetalava(
                    nullability = listOf("--output-kotlin-nulls=yes"),
                    command = listOf("--api", "api/current.txt"),
                )
            }
            tasks.register<JavaExec>("checkApi") {
                inputs.file("api/current.txt")
                inputs.dir("src/main/java")
                outputs.file("api/current.txt")
                runMetalava(
                    nullability = listOf("--output-kotlin-nulls=yes", "--input-kotlin-nulls=yes"),
                    command = listOf("--check-compatibility:api:released", "api/current.txt"),
                )
            }
        }
    }

    private fun Project.hiddenApiArgs(): List<String> =
        listProperty("hidePackage").flatMap { listOf("--hide-package", it) } +
            listProperty("hideAnnotation").flatMap { listOf("--hide-annotation", it) }

    private fun Project.listProperty(name: String): List<String> =
        findProperty(name)?.toString()?.split(",").orEmpty()

    private companion object {
        val METALAVA_DEPENDENCIES = listOf(
            "com.android.tools.external.org-jetbrains:uast:30.3.0-alpha08",
            "com.android.tools.external.com-intellij:kotlin-compiler:30.3.0-alpha08",
            "com.android.tools.external.com-intellij:intellij-core:30.3.0-alpha08",
            "com.android.tools.lint:lint-api:30.3.0-alpha08",
            "com.android.tools.lint:lint-checks:30.3.0-alpha08",
            "com.android.tools.lint:lint-gradle:30.3.0-alpha08",
            "com.android.tools.lint:lint:30.3.0-alpha08",
            "com.android.tools:common:30.3.0-alpha08",
            "com.android.tools:sdk-common:30.3.0-alpha08",
            "com.android.tools:sdklib:30.3.0-alpha08",
            "org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.6.20",
            "org.jetbrains.kotlin:kotlin-reflect:1.6.20",
            "org.ow2.asm:asm:8.0",
            "org.ow2.asm:asm-tree:8.0",
            "com.google.guava:guava:30.1.1-jre",
        )
    }
}
