// The Mapbox libraries in the `mapboxNdkLibraries` bundle of libs.versions.toml ship native code
// and are published once per NDK major: unsuffixed for NDK 23, the default, and with an `-ndkN`
// artifact ID suffix for any other major (currently 27). Build scripts declare them unsuffixed
// (`libs.mapboxMapSdk`). For a non-default `ndkMajor` Gradle property, this script rewrites the
// declared dependencies before Gradle uses them, so resolution, the published POM and Gradle
// module metadata, and apps that include this build to build the SDK from source all get the
// suffixed artifacts. A resolution-time dependency substitution would leave the published
// metadata unsuffixed.

// An app that includes this build sets ndkMajor in its own gradle.properties, which this build
// doesn't read, so the including builds' root projects are checked too.
fun findNdkMajor(): Any? {
    var ndkMajor: Any? = project.findProperty("ndkMajor")
    var parentGradle = gradle.parent
    while (ndkMajor == null && parentGradle != null) {
        ndkMajor = parentGradle.rootProject.findProperty("ndkMajor")
        parentGradle = parentGradle.parent
    }
    return ndkMajor
}

val ndkMajor = findNdkMajor()
val ndkVersionSuffix = if (ndkMajor != null && ndkMajor.toString() != "23") "-ndk$ndkMajor" else ""

if (ndkVersionSuffix.isNotEmpty()) {
    // Read from the root project: when this script is applied from the root build script's
    // subprojects { } block, the subproject doesn't have the catalog extension yet.
    val ndkModules = rootProject.the<VersionCatalogsExtension>().named("libs")
        .findBundle("mapboxNdkLibraries").get().get()
        .map { it.module.toString() }
        .toSet()

    fun Dependency.isNdkLibrary() = this is ExternalModuleDependency && "$group:$name" in ndkModules

    fun ExternalModuleDependency.withNdkSuffix(): Dependency {
        val notation = "$group:$name$ndkVersionSuffix:$version"
        val suffixed = project.dependencies.create(notation) as ExternalModuleDependency
        suffixed.isTransitive = isTransitive
        excludeRules.forEach { rule -> suffixed.exclude(group = rule.group, module = rule.module) }
        return suffixed
    }

    configurations.configureEach {
        withDependencies {
            val declared = toList()
            if (declared.any { it.isNdkLibrary() }) {
                // Rebuilt in the declared order, which the published POM keeps.
                clear()
                declared.forEach { dependency ->
                    add(
                        if (dependency.isNdkLibrary()) {
                            (dependency as ExternalModuleDependency).withNdkSuffix()
                        } else {
                            dependency
                        }
                    )
                }
            }
        }
    }
}
