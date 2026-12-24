package com.mapbox.navigation.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * The plugins every published SDK library applies: the shared Android library setup, ktlint, the
 * Jacoco coverage report tasks and publishing. A module applies whatever else it needs (Dokka,
 * detekt, license report, unit tests, API tracking, SDK versions, compose) itself, so the script
 * still shows the plugins that differ between modules.
 */
class SdkLibraryPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project.pluginManager) {
        apply(AndroidLibraryPlugin::class.java)
        apply(KtlintPlugin::class.java)
        apply(JacocoReportsPlugin::class.java)
        apply(PublishPlugin::class.java)
    }
}
