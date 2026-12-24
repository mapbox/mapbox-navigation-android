plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.sdk-versions")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation"
}

dependencies {
    api(project(":navigation"))
    api(project(":copilot"))
    api(project(":tripdata"))
    api(project(":voice"))
    api(project(":ui-maps"))
}
