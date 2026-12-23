import org.jetbrains.dokka.gradle.DokkaTaskPartial

plugins {
    id("com.mapbox.navigation.android-library")
    id("org.jetbrains.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.android.sdk.versions")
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
    namespace = "com.mapbox.navigation.tripdata"

    buildFeatures {
        // The SDK versions plugin reads the version code from the BuildConfig generation task.
        buildConfig = true
    }

    defaultConfig {
        // No PNG fallbacks for the vector drawables: AGP can't render their theme attribute colors.
        vectorDrawables.useSupportLibrary = true
    }
}

dependencies {
    api(project(":ui-base"))

    implementation(libs.androidXAppCompat)
    implementation(libs.kotlinStdLib)
    implementation(libs.coroutinesAndroid)
    implementation(project(":utils"))
}

val kdocPath: File by extra

tasks.named<DokkaTaskPartial>("dokkaHtmlPartial") {
    outputDirectory.set(kdocPath)
    moduleName.set("Trip Data")
    dokkaSourceSets {
        configureEach {
            reportUndocumented.set(true)
            perPackageOption {
                matchingRegex.set("com.mapbox.navigation.tripdata.*.internal.*")
                suppress.set(true)
            }
        }
    }
}
