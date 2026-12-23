import org.jetbrains.dokka.gradle.DokkaTaskPartial

plugins {
    id("com.mapbox.navigation.android-library")
    id("org.jetbrains.dokka")
    id("com.mapbox.navigation.ktlint")
    id("com.mapbox.navigation.track-public-apis")
    id("com.mapbox.navigation.jacoco")
    id("com.mapbox.navigation.publish")
    id("com.mapbox.navigation.unit-testing")
}

val versionName: String by extra
val mapboxArtifactGroupId: String by extra
version = versionName
group = mapboxArtifactGroupId

android {
    namespace = "com.mapbox.navigation.ui.androidauto"

    defaultConfig {
        testApplicationId = "com.mapbox.navigation.extensions.test"
        minSdk = libs.versions.carMinSdkVersion.get().toInt()
    }

    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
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
    androidTestImplementation(libs.testRunner)
    androidTestImplementation(libs.testRules)
    androidTestImplementation(libs.androidxTestCore)
    androidTestImplementation(libs.mockkAndroid)
    androidTestUtil(libs.testOrchestrator)
}

val kdocPath: File by extra

tasks.named<DokkaTaskPartial>("dokkaHtmlPartial") {
    outputDirectory.set(kdocPath)
    moduleName.set("Android Auto Components")
    dokkaSourceSets {
        configureEach {
            // Not every public declaration of this module is documented yet.
            reportUndocumented.set(false)
            perPackageOption {
                matchingRegex.set("com.mapbox.navigation.ui.androidauto.internal.*")
                suppress.set(true)
            }
        }
    }
}
