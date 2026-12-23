package com.mapbox.navigation.gradle

import com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.named

/**
 * Applies the versions plugin, whose `dependencyUpdates` task (`make dependency-updates`) reports
 * newer versions of the dependencies, and makes it skip alpha, beta, RC and milestone versions.
 */
class DependencyUpdatesPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        project.pluginManager.apply("com.github.ben-manes.versions")
        project.tasks.named<DependencyUpdatesTask>("dependencyUpdates") {
            resolutionStrategy {
                componentSelection {
                    all {
                        if (UNSTABLE_VERSIONS.any { candidate.version.matches(it) }) {
                            reject("Release candidate")
                        }
                    }
                }
            }
        }
    }

    private companion object {
        val UNSTABLE_VERSIONS = listOf("alpha", "beta", "rc", "cr", "m")
            .map { Regex("(?i).*[.-]$it[.\\d-]*") }
    }
}
