import org.jetbrains.dokka.gradle.DokkaTaskPartial

plugins {
    id("com.mapbox.navigation.android-library")
    id("org.jetbrains.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.publish")
    id("com.mapbox.navigation.ktlint")
    id("com.mapbox.navigation.track-public-apis")
    id("com.mapbox.navigation.jacoco")
}

// for lint to correctly identify groupId
val mapboxArtifactGroupId: String by extra
group = mapboxArtifactGroupId

android {
    namespace = "com.mapbox.navigation.metrics"
}

dependencies {
    api(project(":base"))
    implementation(project(":utils"))

    implementation(libs.kotlinStdLib)
    implementation(libs.coroutinesAndroid)
}

val kdocPath: File by extra

tasks.named<DokkaTaskPartial>("dokkaHtmlPartial") {
    outputDirectory.set(kdocPath)
    moduleName.set("Metrics")
    dokkaSourceSets {
        configureEach {
            reportUndocumented.set(true)
            perPackageOption {
                matchingRegex.set("com.mapbox.navigation.metrics.internal.*")
                suppress.set(true)
            }
        }
    }
}
