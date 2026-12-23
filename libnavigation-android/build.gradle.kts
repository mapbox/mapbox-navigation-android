plugins {
    id("com.mapbox.navigation.android-library")
    id("com.jaredsburrows.license")
    id("com.mapbox.android.sdk.versions")
    id("com.mapbox.navigation.ktlint")
    id("com.mapbox.navigation.publish")
    id("com.mapbox.navigation.track-public-apis")
    id("com.mapbox.navigation.jacoco")
}

val versionName: String by extra
val mapboxArtifactGroupId: String by extra
version = versionName
group = mapboxArtifactGroupId

android {
    namespace = "com.mapbox.navigation"

    buildFeatures {
        // The SDK versions plugin reads the version code from the BuildConfig generation task.
        buildConfig = true
    }
}

dependencies {
    api(project(":navigation"))
    api(project(":copilot"))
    api(project(":tripdata"))
    api(project(":voice"))
    api(project(":ui-maps"))
}
