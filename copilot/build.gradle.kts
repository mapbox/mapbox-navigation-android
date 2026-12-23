import org.jetbrains.dokka.gradle.DokkaTaskPartial

plugins {
    id("com.mapbox.navigation.android-library")
    id("org.jetbrains.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.ktlint")
    id("com.mapbox.navigation.publish")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
    id("com.mapbox.navigation.jacoco")
}

// for lint to correctly identify groupId
val mapboxArtifactGroupId: String by extra
group = mapboxArtifactGroupId

android {
    namespace = "com.mapbox.navigation.copilot"
}

dependencies {
    implementation(project(":navigation"))
    implementation(project(":utils"))

    implementation(libs.kotlinStdLib)
    implementation(libs.coroutinesAndroid)

    implementation(libs.androidXWorkManager)
}

val kdocPath: File by extra

tasks.named<DokkaTaskPartial>("dokkaHtmlPartial") {
    outputDirectory.set(kdocPath)
    moduleName.set("Copilot")
    dokkaSourceSets {
        configureEach {
            reportUndocumented.set(true)
            perPackageOption {
                matchingRegex.set("com.mapbox.navigation.copilot.internal.*")
                suppress.set(true)
            }
        }
    }
}
