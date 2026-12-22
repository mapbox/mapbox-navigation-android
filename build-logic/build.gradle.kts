plugins {
    `kotlin-dsl`
}

// The root build scripts put this build on their classpath by these coordinates.
group = "com.mapbox.navigation.gradle"

repositories {
    mavenCentral()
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
    }
}
