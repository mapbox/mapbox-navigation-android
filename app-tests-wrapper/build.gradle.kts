// An empty app: Firebase Test Lab installs it as the app under test for the libraries'
// instrumentation APKs.
plugins {
    id("com.android.application")
}

android {
    namespace = "com.mapbox.navigation.testswrapper"
    compileSdk = libs.versions.compileSdkVersion.get().toInt()

    defaultConfig {
        applicationId = "com.mapbox.navigation.testswrapper"
        minSdk = libs.versions.minSdkVersion.get().toInt()
        targetSdk = libs.versions.targetSdkVersion.get().toInt()
    }
}
