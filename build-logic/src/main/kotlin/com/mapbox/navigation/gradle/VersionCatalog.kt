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
    rootCatalog()
        .findLibrary(alias)
        .orElseThrow { IllegalStateException("No library '$alias' in gradle/libs.versions.toml") }

/** A version from `gradle/libs.versions.toml`, read from the root project like [rootLibrary]. */
internal fun Project.rootVersion(alias: String): String =
    rootCatalog()
        .findVersion(alias)
        .orElseThrow { IllegalStateException("No version '$alias' in gradle/libs.versions.toml") }
        .requiredVersion

private fun Project.rootCatalog() =
    rootProject.extensions.getByType<VersionCatalogsExtension>().named("libs")
