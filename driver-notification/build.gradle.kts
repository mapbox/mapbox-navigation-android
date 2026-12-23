import org.jetbrains.dokka.gradle.DokkaTaskPartial

plugins {
    id("com.mapbox.navigation.android-library")
    id("com.jaredsburrows.license")
    id("com.mapbox.android.sdk.versions")
    id("org.jetbrains.dokka")
    id("com.mapbox.navigation.ktlint")
    id("com.mapbox.navigation.publish")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
    id("com.mapbox.navigation.jacoco")
}

val versionName: String by extra
val mapboxArtifactGroupId: String by extra
version = versionName
group = mapboxArtifactGroupId

android {
    namespace = "com.mapbox.navigation.driver.notification"

    buildFeatures {
        // The SDK versions plugin reads the version code from the BuildConfig generation task.
        buildConfig = true
    }
}

dependencies {
    implementation(libs.mapboxSdkTurf)
    implementation(project(":navigation"))
    testImplementation(project(":libtesting-navigation-base"))
}

val kdocPath: File by extra

tasks.named<DokkaTaskPartial>("dokkaHtmlPartial") {
    outputDirectory.set(kdocPath)
    moduleName.set("Driver Notifications")
    dokkaSourceSets {
        configureEach {
            reportUndocumented.set(true)
            perPackageOption {
                matchingRegex.set("com.mapbox.navigation.driver.notification*.internal.*")
                suppress.set(true)
            }
        }
    }
}
