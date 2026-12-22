package com.mapbox.navigation.gradle

import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType

/**
 * A library from `gradle/libs.versions.toml`. Read from the root project: when a plugin is applied
 * from the root build script's `subprojects {}` block, the subproject doesn't have the catalog
 * extension yet.
 */
internal fun Project.rootLibrary(alias: String): Provider<MinimalExternalModuleDependency> =
    rootProject.extensions.getByType<VersionCatalogsExtension>()
        .named("libs")
        .findLibrary(alias)
        .orElseThrow { IllegalStateException("No library '$alias' in gradle/libs.versions.toml") }
