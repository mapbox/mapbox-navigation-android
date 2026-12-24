plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.sdk-versions")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.search"
}

dependencies {
    api(project(":navigation"))
    api(libs.mapboxSearch)
    api(libs.mapboxOfflineSearch)
}
