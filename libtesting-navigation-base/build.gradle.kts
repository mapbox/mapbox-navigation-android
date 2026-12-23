plugins {
    id("com.mapbox.navigation.android-library")
}

group = "com.mapbox.testing"

android {
    namespace = "com.mapbox.navigation.testing"
}

dependencies {
    api(project(":libtesting-thirdparty"))
    implementation(project(":libtesting-navigation-util"))
    // testing modules should not transitively bring in project dependencies
    compileOnly(project(":base"))
    compileOnly(libs.mapboxCommonNative)
    compileOnly(project(":utils"))
    implementation(libs.coroutinesAndroid)
    implementation(libs.junit)
    implementation(libs.mockk)
}
