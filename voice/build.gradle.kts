plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.mapbox.navigation.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.sdk-versions")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.voice"
}

dependencies {
    api(project(":ui-base"))

    api(libs.mapboxSdkServices)

    implementation(libs.coroutinesAndroid)

    // androidX
    implementation(libs.androidXAppCompat)
}

navigationDokka {
    moduleName = "Voice"
    suppressedPackages = "com.mapbox.navigation.voice.internal.*"
}
