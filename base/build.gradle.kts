import org.jetbrains.dokka.gradle.DokkaTaskPartial

plugins {
    id("com.mapbox.navigation.android-library")
    id("org.jetbrains.dokka")
    id("com.jaredsburrows.license")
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

val nroDefault = findProperty("nroDefault")?.toString() ?: "false"
println("Native Route Object default is set to: $nroDefault")

android {
    namespace = "com.mapbox.navigation.base"

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        buildConfigField("String", "MAPBOX_NAVIGATION_VERSION_NAME", "\"$versionName\"")
        buildConfigField("boolean", "NATIVE_ROUTE_OBJECT_DEFAULT", nroDefault)
    }
}

dependencies {
    implementation(project(":utils"))
    api(libs.mapboxCommonNative)
    api(libs.mapboxSdkDirectionsModels)
    api(libs.mapboxSdkServicesCore)
    implementation(libs.mapboxSdkServices)
    implementation(libs.mapboxSdkGson)
    // Navigator
    implementation(libs.mapboxNavigator)

    implementation(libs.androidXAnnotation)
    implementation(libs.androidXCoreKtx)
    implementation(libs.coroutinesAndroid)
    implementation(libs.kotlinStdLib)

    // Ships the Navigation SDK lint checks (thread checks for @OnMapboxThread) inside the AAR,
    // so apps get them from any module that depends on base. The module is part of the build
    // only where its sources are present, see settings.gradle.kts.
    if (findProject(":mapbox-thread-lint-rules") != null) {
        lintPublish(project(":mapbox-thread-lint-rules"))
    }

    testImplementation(project(":libtesting-navigation-base"))
    testImplementation(project(":libtesting-dispatchers"))
}

val kdocPath: File by extra

tasks.named<DokkaTaskPartial>("dokkaHtmlPartial") {
    outputDirectory.set(kdocPath)
    moduleName.set("Base")
    dokkaSourceSets {
        configureEach {
            reportUndocumented.set(true)
            perPackageOption {
                matchingRegex.set("com.mapbox.navigation.base.internal.*")
                suppress.set(true)
            }
        }
    }
}
