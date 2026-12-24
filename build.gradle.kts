import com.vanniktech.dependency.graph.generator.DependencyGraphGeneratorExtension
import com.vanniktech.dependency.graph.generator.DependencyGraphGeneratorExtension.Generator
import com.vanniktech.dependency.graph.generator.DependencyGraphGeneratorPlugin
import org.jetbrains.dokka.gradle.DokkaMultiModuleTask

buildscript {
    repositories {
        google()
        mavenLocal()
        mavenCentral()
        maven {
            url = uri("https://api.mapbox.com/downloads/v2/releases/maven")
            authentication {
                create<BasicAuthentication>("basic")
            }
            credentials {
                username = "mapbox"
                password = project.findProperty("SDK_REGISTRY_TOKEN")?.toString() ?: System.getenv("SDK_REGISTRY_TOKEN")
            }
        }
        gradlePluginPortal()
    }
    dependencies {
        classpath(libs.androidGradlePlugin)
        classpath(libs.kotlinGradlePlugin)
        classpath(libs.dependencyUpdatesPlugin)
        classpath(libs.dependencyGraphPlugin)
        classpath(libs.jacocoCore)
        classpath(libs.googleServicesPlugin)
        classpath(libs.licensePlugin)
        // Used by license. Add this dependency explicitly,
        // because the version used by license has been removed from the repository.
        // This dependency may be removed when we bump license version.
        classpath(libs.kotlinHtmlJvm)
        classpath(libs.mapboxSdkVersionsPlugin)
        classpath(libs.mapboxSdkRegistryPlugin)
        classpath(libs.mapboxAccessTokenPlugin)
        classpath(libs.mapboxNativeDownloadPlugin)
        classpath(libs.dokkaPlugin)
        classpath(libs.firebaseCrashlyticsPlugin)
        // Shared plugins, built from the included build-logic build.
        classpath("com.mapbox.navigation.gradle:build-logic")
    }
}

// From this script's buildscript classpath, so applied here rather than in a plugins {} block.
apply(plugin = "org.jetbrains.dokka")

val sdkRegistryToken: String? = findProperty("SDK_REGISTRY_TOKEN")?.toString() ?: System.getenv("SDK_REGISTRY_TOKEN")

// The Groovy script meant ALLOW_SNAPSHOT_REPOSITORY=false (-P or environment, set by CI for release
// uploads) to leave this repository out, but its checks never did; the repository is always added.
println("Snapshot repository reference added.")

allprojects {
    repositories {
        google()
        mavenLocal()
        mavenCentral()
        maven {
            url = uri("https://api.mapbox.com/downloads/v2/releases/maven")
            authentication {
                create<BasicAuthentication>("basic")
            }
            credentials {
                username = "mapbox"
                password = sdkRegistryToken
            }
        }
        maven {
            url = uri("https://api.mapbox.com/downloads/v2/snapshots/maven")
            authentication {
                create<BasicAuthentication>("basic")
            }
            credentials {
                username = "mapbox"
                password = sdkRegistryToken
            }
        }
        gradlePluginPortal()
    }
}

subprojects {
    apply(plugin = "com.mapbox.navigation.dependency-updates")
    apply(plugin = "com.mapbox.navigation.detekt")
    apply(plugin = "com.mapbox.navigation.ci-abi-filters")
    apply(from = "$rootDir/gradle/mapbox-ndk.gradle.kts")

    // The dependencyGraphGeneratorMapboxLibraries task: a graph of the Mapbox libraries a module uses.
    apply<DependencyGraphGeneratorPlugin>()
    configure<DependencyGraphGeneratorExtension> {
        generators.add(
            Generator(
                "mapboxLibraries", // Suffix for our Gradle task.
                { dependency -> dependency.moduleGroup.startsWith("com.mapbox") }, // Only want Mapbox libs.
                { true }, // Include transitive dependencies.
            ),
        )
    }
}

tasks.named<DokkaMultiModuleTask>("dokkaHtmlMultiModule") {
    outputDirectory.set(layout.buildDirectory.dir("kdoc"))
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}
