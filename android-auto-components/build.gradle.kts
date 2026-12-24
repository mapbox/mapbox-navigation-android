plugins {
    id("com.mapbox.navigation.sdk-library")
    id("com.mapbox.navigation.dokka")
    id("com.mapbox.navigation.track-public-apis")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.instrumentation-testing")
}

android {
    namespace = "com.mapbox.navigation.ui.androidauto"

    defaultConfig {
        testApplicationId = "com.mapbox.navigation.extensions.test"
        minSdk = libs.versions.carMinSdkVersion.get().toInt()
    }
}

dependencies {
    implementation(project(":libnavigation-android"))
    implementation(project(":utils"))

    api(libs.mapboxMapsAndroidAuto)
    api(libs.mapboxSearch)

    implementation(libs.androidXCore)
    implementation(libs.androidXAppCompat)
    // mapboxMapsAndroidAuto has an outdated androidXCarApp dependency,
    // so we need to add new version here to use the latest features
    implementation(libs.androidXCarApp)
    implementation(libs.glide)

    testImplementation(project(":libtesting-dispatchers"))
    testImplementation(libs.androidXLifecycleTesting)
    // instrumentation tests
    androidTestImplementation(project(":libtesting-ui"))
    androidTestImplementation(libs.testRules)
    androidTestImplementation(libs.androidxTestCore)
    androidTestImplementation(libs.mockkAndroid)
    constraints {
        // mockk-android generates the classes of its mocks with dexmaker at run time. Before 2.28.3
        // dexmaker leaves the dex files it writes writable, and Android 14+ refuses to load those.
        androidTestImplementation(libs.dexmaker)
    }
}

navigationDokka {
    moduleName = "Android Auto Components"
    suppressedPackages = "com.mapbox.navigation.ui.androidauto.internal.*"
    // Not every public declaration of this module is documented yet.
    reportUndocumented = false
}
