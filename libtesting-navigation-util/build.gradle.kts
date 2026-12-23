plugins {
    id("com.mapbox.navigation.android-library")
}

group = "com.mapbox.testing"

android {
    namespace = "com.mapbox.navigation.testing"
}

dependencies {
    // testing modules should not transitively bring in project dependencies
    compileOnly(project(":utils"))
    implementation(libs.junit)
    implementation(libs.androidXAnnotation)
    implementation(libs.coroutinesTestAndroid)
    implementation(libs.kotlinReflect)
    implementation(libs.mockk)
}
