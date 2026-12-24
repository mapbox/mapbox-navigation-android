plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.mapbox.navigation.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.metrics"
}

dependencies {
    api(project(":base"))
    implementation(project(":utils"))

    implementation(libs.coroutinesAndroid)
}

navigationDokka {
    moduleName = "Metrics"
    suppressedPackages = "com.mapbox.navigation.metrics.internal.*"
}
