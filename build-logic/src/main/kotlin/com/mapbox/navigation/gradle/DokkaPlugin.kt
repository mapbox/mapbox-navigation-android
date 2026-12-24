package com.mapbox.navigation.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.provider.Property
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.named
import org.jetbrains.dokka.gradle.DokkaTaskPartial

/** A module's part of the SDK's API reference, set in the module's `navigationDokka { }` block. */
abstract class NavigationDokkaExtension {

    /** The module's name in the API reference, for example "Core". */
    abstract val moduleName: Property<String>

    /** A regex of the packages to leave out, usually the module's `internal` ones. Optional. */
    abstract val suppressedPackages: Property<String>

    /** Whether Dokka warns about undocumented public declarations. On unless set. */
    abstract val reportUndocumented: Property<Boolean>
}

/**
 * Applies Dokka and configures the module's part of the multi-module API reference
 * (`dokkaHtmlPartial`, written to `build/kdoc`) from [NavigationDokkaExtension].
 */
class DokkaPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
        pluginManager.apply("org.jetbrains.dokka")
        val dokka = extensions.create<NavigationDokkaExtension>("navigationDokka")
        dokka.reportUndocumented.convention(true)

        tasks.named<DokkaTaskPartial>("dokkaHtmlPartial") {
            outputDirectory.set(layout.buildDirectory.dir("kdoc"))
            moduleName.set(dokka.moduleName)
            dokkaSourceSets.configureEach {
                reportUndocumented.set(dokka.reportUndocumented)
            }
        }
        // A module without suppressed packages gets no package option, so this waits until the
        // module script has set them.
        afterEvaluate {
            if (dokka.suppressedPackages.isPresent) {
                tasks.named<DokkaTaskPartial>("dokkaHtmlPartial") {
                    dokkaSourceSets.configureEach {
                        perPackageOption {
                            matchingRegex.set(dokka.suppressedPackages)
                            suppress.set(true)
                        }
                    }
                }
            }
        }
    }
}
