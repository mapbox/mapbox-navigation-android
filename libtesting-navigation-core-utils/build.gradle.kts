plugins {
    id("com.mapbox.navigation.android-library")
}

group = "com.mapbox.testing"

android {
    namespace = "com.mapbox.navigation.testing"
}

dependencies {
    // Mapbox Navigation SDK
    api(project(":libnavigation-android"))
    api(project(":ui-utils"))
    api(project(":libtesting-resources"))
    implementation(libs.mapboxSdkGson)

    // test
    api(project(":libtesting-ui"))

    testImplementation(project(":libtesting-navigation-base"))
}
