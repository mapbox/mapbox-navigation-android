import org.jetbrains.dokka.gradle.DokkaTaskPartial

plugins {
    id("com.mapbox.navigation.android-library")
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
    namespace = "com.mapbox.navigation.voice"

    buildFeatures {
        // The SDK versions plugin reads the version code from the BuildConfig generation task.
        buildConfig = true
    }
}

dependencies {
    api(project(":ui-base"))

    api(libs.mapboxSdkServices)

    implementation(libs.kotlinStdLib)

    implementation(libs.coroutinesAndroid)

    // androidX
    implementation(libs.androidXAppCompat)
}

val kdocPath: File by extra

tasks.named<DokkaTaskPartial>("dokkaHtmlPartial") {
    outputDirectory.set(kdocPath)
    moduleName.set("Voice")
    dokkaSourceSets {
        configureEach {
            reportUndocumented.set(true)
            perPackageOption {
                matchingRegex.set("com.mapbox.navigation.voice.internal.*")
                suppress.set(true)
            }
        }
    }
}
