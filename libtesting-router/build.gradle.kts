import org.jetbrains.dokka.gradle.DokkaTaskPartial

plugins {
    id("com.mapbox.navigation.android-library")
    id("org.jetbrains.dokka")
    id("com.mapbox.navigation.ktlint")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.track-public-apis")
    id("com.mapbox.navigation.publish")
    id("com.mapbox.navigation.jacoco")
}

group = "com.mapbox.testing"

android {
    namespace = "com.mapbox.navigation.testing.router"
}

dependencies {
    api(project(":libnavigation-android"))

    implementation(libs.multidex)
    api(libs.androidxTestJunit)
    api(libs.junit)
    api(libs.androidXConstraintLayout)
    api(libs.mapboxCommonNative)
    api(libs.coroutinesAndroid)
    testImplementation(project(":libtesting-navigation-base"))
    testImplementation(project(":libtesting-utils"))
}

val kdocPath: File by extra

tasks.named<DokkaTaskPartial>("dokkaHtmlPartial") {
    outputDirectory.set(kdocPath)
    moduleName.set("Test Router")
    dokkaSourceSets {
        configureEach {
            reportUndocumented.set(true)
            perPackageOption {
                matchingRegex.set("com.mapbox.navigation.testing.router.internal.*")
                suppress.set(true)
            }
        }
    }
}
