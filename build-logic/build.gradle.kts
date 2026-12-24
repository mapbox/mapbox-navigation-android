plugins {
    `kotlin-dsl`
}

// The root build scripts put this build on their classpath by these coordinates.
group = "com.mapbox.navigation.gradle"

repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
}

dependencies {
    // Compile-time only: build-logic shares the root build scripts' buildscript classpath, so at
    // run time the plugins use the AGP, versions and Dokka plugins the builds already load.
    compileOnly(libs.androidGradlePlugin)
    compileOnly(libs.dependencyUpdatesPlugin)
    compileOnly(libs.dokkaPlugin)
}

gradlePlugin {
    plugins {
        create("ktlint") {
            id = "com.mapbox.navigation.ktlint"
            implementationClass = "com.mapbox.navigation.gradle.KtlintPlugin"
        }
        create("detekt") {
            id = "com.mapbox.navigation.detekt"
            implementationClass = "com.mapbox.navigation.gradle.DetektPlugin"
        }
        create("unitTesting") {
            id = "com.mapbox.navigation.unit-testing"
            implementationClass = "com.mapbox.navigation.gradle.UnitTestingPlugin"
        }
        create("ciAbiFilters") {
            id = "com.mapbox.navigation.ci-abi-filters"
            implementationClass = "com.mapbox.navigation.gradle.CiAbiFiltersPlugin"
        }
        create("dependencyUpdates") {
            id = "com.mapbox.navigation.dependency-updates"
            implementationClass = "com.mapbox.navigation.gradle.DependencyUpdatesPlugin"
        }
        create("jacoco") {
            id = "com.mapbox.navigation.jacoco"
            implementationClass = "com.mapbox.navigation.gradle.JacocoReportsPlugin"
        }
        create("trackPublicApis") {
            id = "com.mapbox.navigation.track-public-apis"
            implementationClass = "com.mapbox.navigation.gradle.TrackPublicApisPlugin"
        }
        create("publish") {
            id = "com.mapbox.navigation.publish"
            implementationClass = "com.mapbox.navigation.gradle.PublishPlugin"
        }
        create("androidLibrary") {
            id = "com.mapbox.navigation.android-library"
            implementationClass = "com.mapbox.navigation.gradle.AndroidLibraryPlugin"
        }
        create("dokka") {
            id = "com.mapbox.navigation.dokka"
            implementationClass = "com.mapbox.navigation.gradle.DokkaPlugin"
        }
        create("sdkVersions") {
            id = "com.mapbox.navigation.sdk-versions"
            implementationClass = "com.mapbox.navigation.gradle.SdkVersionsPlugin"
        }
        create("compose") {
            id = "com.mapbox.navigation.compose"
            implementationClass = "com.mapbox.navigation.gradle.ComposePlugin"
        }
        create("instrumentationTesting") {
            id = "com.mapbox.navigation.instrumentation-testing"
            implementationClass = "com.mapbox.navigation.gradle.InstrumentationTestingPlugin"
        }
        create("sdkLibrary") {
            id = "com.mapbox.navigation.sdk-library"
            implementationClass = "com.mapbox.navigation.gradle.SdkLibraryPlugin"
        }
    }
}
