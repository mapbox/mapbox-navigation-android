// Gradle plugins shared by the public and the root builds. Both settings files include this build,
// and Gradle loads it once even when both builds are in one composite, which a buildSrc in each
// build would not do. The root build scripts put it on their classpath as
// com.mapbox.navigation.gradle:build-logic.
rootProject.name = "build-logic"

dependencyResolutionManagement {
    versionCatalogs {
        // The SDK's catalog: the plugins compile against the plugin versions the builds load.
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}
