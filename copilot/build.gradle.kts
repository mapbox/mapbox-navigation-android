plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.mapbox.navigation.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.copilot"
}

dependencies {
    implementation(project(":navigation"))
    implementation(project(":utils"))

    implementation(libs.coroutinesAndroid)

    implementation(libs.androidXWorkManager)
}

navigationDokka {
    moduleName = "Copilot"
    suppressedPackages = "com.mapbox.navigation.copilot.internal.*"
}
