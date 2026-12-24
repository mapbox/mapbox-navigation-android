plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.mapbox.navigation.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.sdk-versions")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
}

android {
    namespace = "com.mapbox.navigation.ui.components"

    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    api(project(":ui-base"))
    api(project(":ui-maps"))
    api(project(":tripdata"))
    api(project(":voice"))
    implementation(project(":utils"))

    implementation(libs.androidXAppCompat)
    implementation(libs.androidXCardView)
    implementation(libs.androidXConstraintLayout)
    implementation(libs.materialDesign)

    implementation(libs.coroutinesAndroid)
}

navigationDokka {
    moduleName = "UI Components"
    suppressedPackages = "com.mapbox.navigation.ui.components.*.internal.*"
}
