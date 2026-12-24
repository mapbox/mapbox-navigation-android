plugins {
    id("com.mapbox.navigation.sdk-library")
    alias(libs.plugins.kotlinSerialization)
    id("com.mapbox.navigation.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.navigation.sdk-versions")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.instrumentation-testing")
    id("com.mapbox.navigation.track-public-apis")
}

val versionName: String by extra

android {
    namespace = "com.mapbox.navigation.core"

    buildFeatures {
        // For the module's own fields below, not only for the SDK versions plugin.
        buildConfig = true
    }

    defaultConfig {
        buildConfigField("String", "MAPBOX_NAVIGATION_VERSION_NAME", "\"$versionName\"")
        buildConfigField("String", "NAV_NATIVE_SDK_VERSION", "\"${libs.versions.mapboxNavigator.get()}\"")
    }
}

dependencies {
    implementation(libs.mapboxAnnotations)
    api(libs.mapboxAndroidCommon)

    api(project(":base"))
    api(project(":utils"))
    implementation(project(":navigator"))
    runtimeOnly(project(":notification"))
    runtimeOnly(libs.mapboxLogger)
    implementation(project(":metrics"))
    implementation(libs.mapboxSdkTurf)
    implementation(libs.mapboxSdkRefreshModels)

    implementation(libs.kotlinSerialization)
    implementation(libs.coroutinesAndroid)
    implementation(libs.androidStartup)

    api(libs.androidXLifecycleRuntime)
    implementation(libs.androidXFragment)
    testImplementation(libs.androidXCore)

    testImplementation(project(":libtesting-navigation-base"))
    testImplementation(libs.commonsIO)

    testImplementation(project(":notification"))

    androidTestImplementation(project(":libtesting-ui"))
}

navigationDokka {
    moduleName = "Core"
    suppressedPackages = "com.mapbox.navigation.core.internal.*"
}
