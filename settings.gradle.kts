include(
    ":app-tests-wrapper",
    ":instrumentation-tests",
    ":libnavigation-android",
    ":navigator",
    ":base",
    ":metrics",
    ":notification",
    ":utils",
    ":navigation",
    ":copilot",
    ":tripdata",
    ":voice",
    ":libtesting-dispatchers",
    ":libtesting-ui",
    ":libtesting-utils",
    ":ui-base",
    ":ui-maps",
    ":ui-utils",
    ":libtesting-thirdparty",
    ":libtesting-router",
    ":libtesting-navigation-base",
    ":libtesting-navigation-util",
    ":libtesting-navigation-core-utils",
    ":libtesting-resources",
    ":search",
    ":android-auto-components",
    ":ui-components",
    ":driver-notification",
)

// Gradle plugins shared with the root build (put on the classpath by build.gradle.kts).
includeBuild("build-logic")

// Lint checks that ship inside the base AAR. The module is kept outside this folder, and is part
// of the build only where its sources are present.
val mapboxThreadLintRulesDir = File(settingsDir, "../mapbox-thread-lint-rules")
if (mapboxThreadLintRulesDir.isDirectory) {
    include(":mapbox-thread-lint-rules")
    project(":mapbox-thread-lint-rules").projectDir = mapboxThreadLintRulesDir.canonicalFile
}
