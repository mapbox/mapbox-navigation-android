package com.mapbox.navigation.gradle

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Packages only the ABIs passed as `-PciAbiFilters=<abi>[,<abi>...]`, e.g. `arm64-v8a` for Firebase
 * Test Lab ARM devices. Without the property nothing changes.
 */
class CiAbiFiltersPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        val abis = project.findProperty("ciAbiFilters")?.toString().orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (abis.isEmpty()) return

        listOf("com.android.application", "com.android.library").forEach { pluginId ->
            project.plugins.withId(pluginId) {
                project.extensions.getByType(CommonExtension::class.java)
                    .defaultConfig.ndk.abiFilters.addAll(abis)
            }
        }
    }
}
