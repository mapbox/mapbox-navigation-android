import org.jetbrains.dokka.gradle.DokkaTaskPartial

plugins {
    id("com.mapbox.navigation.android-library")
    alias(libs.plugins.kotlinSerialization)
    id("org.jetbrains.dokka")
    id("com.jaredsburrows.license")
    id("com.mapbox.android.sdk.versions")
    id("com.mapbox.navigation.ktlint")
    id("com.mapbox.navigation.publish")
    id("com.mapbox.navigation.unit-testing")
    id("com.mapbox.navigation.track-public-apis")
    id("com.mapbox.navigation.jacoco")
}

val versionName: String by extra
val mapboxArtifactGroupId: String by extra
version = versionName
group = mapboxArtifactGroupId

android {
    namespace = "com.mapbox.navigation.core"

    buildFeatures {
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

    implementation(libs.kotlinStdLib)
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

val kdocPath: File by extra

tasks.named<DokkaTaskPartial>("dokkaHtmlPartial") {
    outputDirectory.set(kdocPath)
    moduleName.set("Core")
    dokkaSourceSets {
        configureEach {
            reportUndocumented.set(true)
            perPackageOption {
                matchingRegex.set("com.mapbox.navigation.core.internal.*")
                suppress.set(true)
            }
        }
    }
}
