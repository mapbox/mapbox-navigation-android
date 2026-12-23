package com.mapbox.navigation.gradle

import com.android.build.gradle.LibraryExtension
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import groovy.lang.GroovyObject
import groovy.util.Node
import groovy.util.NodeList
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.extra
import org.gradle.kotlin.dsl.getByType

/**
 * Publishes an SDK library module: the `release` and `debug` Maven publications (with sources and
 * javadoc jars) under `com.mapbox.navigationcore`, and the SDK registry upload of `release`.
 *
 * Sets the extra properties the module scripts read: `mapboxArtifactGroupId`, `versionName`
 * (`VERSION_NAME`) and `kdocPath` (the Dokka output directory).
 */
class PublishPlugin : Plugin<Project> {

    override fun apply(project: Project): Unit = with(project) {
        val versionName = property("VERSION_NAME").toString()
        val snapshot = findProperty("snapshot")?.toString()?.toBoolean() ?: false
        val title = property("POM_ARTIFACT_TITLE").toString()
        val description = property("POM_DESCRIPTION").toString()
        val artifact = ARTIFACTS.getValue(name)
        val artifactId = publishedArtifactId(name)

        extra["mapboxArtifactGroupId"] = GROUP_ID
        extra["versionName"] = versionName
        extra["kdocPath"] = layout.buildDirectory.dir("kdoc").get().asFile

        extensions.getByType<LibraryExtension>().publishing {
            singleVariant("debug") {
                withSourcesJar()
                withJavadocJar()
            }
            singleVariant("release") {
                withSourcesJar()
                withJavadocJar()
            }
        }
        pluginManager.apply("maven-publish")
        pluginManager.apply("com.mapbox.sdkRegistry")

        afterEvaluate {
            configure<PublishingExtension> {
                publications {
                    create<MavenPublication>("release") {
                        from(components.getByName("release"))
                        groupId = GROUP_ID
                        this.artifactId = artifactId
                        version = versionName
                        pom.withXml {
                            describe(asNode(), title, description)
                            patchPomDependencies(asNode(), versionName)
                        }
                    }
                    create<MavenPublication>("debug") {
                        from(components.getByName("debug"))
                        groupId = GROUP_ID
                        this.artifactId = artifactId
                        version = versionName
                    }
                }
            }
        }

        // The SDK registry plugin isn't on build-logic's compile classpath (it comes from the
        // Mapbox Maven repository), so its extension is configured dynamically.
        (extensions.getByName("registry") as GroovyObject).apply {
            setProperty("sdkName", artifact.sdkName)
            setProperty("production", true)
            setProperty("snapshot", snapshot)
            setProperty("override", snapshot)
            setProperty("dryRun", registryDryRun())
            setProperty("publish", true)
            setProperty("publishMessage", "cc @mapbox/navigation-android")
            setProperty("publications", arrayOf("release"))
            setProperty("additionalPackageSuffixes", arrayOf("-ndk27"))
            setProperty("sbom", true)
        }

        val patchMetadata = tasks.register("patchArtifactMetadataFileTask") {
            doLast { patchArtifactMetadataFile(versionName) }
        }
        afterEvaluate {
            tasks.matching { it.name.startsWith("generateMetadataFileFor") }.configureEach {
                finalizedBy(patchMetadata)
            }
            tasks.matching { it.name.matches(Regex("publish\\w+PublicationToMavenLocal")) }
                .configureEach { dependsOn(patchMetadata) }
        }
    }

    private fun describe(pom: Node, title: String, description: String) {
        pom.appendNode("name", title)
        pom.appendNode("description", description)
        pom.appendNode("url", URL)
        pom.appendNode("licenses").appendNode("license").apply {
            appendNode("name", "Mapbox Terms of Service")
            appendNode("url", "https://www.mapbox.com/legal/tos/")
            appendNode("distribution", "repo")
        }
        pom.appendNode("developers").appendNode("developer").apply {
            appendNode("id", "mapbox")
            appendNode("name", "Mapbox")
        }
        pom.appendNode("scm").apply {
            appendNode("connection", SCM_URL)
            appendNode("developerConnection", SCM_URL)
            appendNode("url", URL)
        }
    }

    /**
     * Dependencies on other modules of this SDK are written with the module name as artifact ID;
     * points them at the published artifact ID and version.
     */
    private fun Project.patchPomDependencies(pom: Node, versionName: String) {
        var patched = false
        pom.children("dependencies").forEach { dependencies ->
            dependencies.children("dependency")
                .filter { it.text("groupId") == GROUP_ID && it.text("artifactId") in ARTIFACTS }
                .forEach { dependency ->
                    patched = true
                    val module = dependency.text("artifactId")
                    dependency.children("artifactId")[0].setValue(publishedArtifactId(module))
                    val version = dependency.children("version")
                    if (version.isNotEmpty()) {
                        version[0].setValue(versionName)
                    } else {
                        dependency.appendNode("version", versionName)
                    }
                }
        }
        if (patched) logger.info("pom file has successfully been patched")
    }

    /** The same for the Gradle module metadata of the publication the build publishes. */
    @Suppress("UNCHECKED_CAST")
    private fun Project.patchArtifactMetadataFile(versionName: String) {
        val publication = if (gradle.startParameter.taskNames.any { it.contains("Debug") }) {
            "debug"
        } else {
            "release"
        }
        val moduleFile = layout.buildDirectory.file("publications/$publication/module.json")
            .get().asFile
        if (!moduleFile.exists()) {
            logger.info("$moduleFile file doesn't exist")
            return
        }
        val moduleData = JsonSlurper().parse(moduleFile) as MutableMap<String, Any?>
        var patched = false
        (moduleData["variants"] as List<Map<String, Any?>>?)?.forEach { variant ->
            (variant["dependencies"] as List<MutableMap<String, Any?>>?)?.forEach { dependency ->
                val module = dependency["module"]
                if (dependency["group"] == GROUP_ID && module in ARTIFACTS) {
                    patched = true
                    dependency["module"] = publishedArtifactId(module as String)
                    dependency["version"] = mapOf("requires" to versionName)
                }
            }
        }
        if (patched) {
            moduleFile.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(moduleData)))
            logger.info("module.json file has successfully been patched")
        }
    }

    /** The published artifact ID of a module of this SDK. */
    private fun Project.publishedArtifactId(module: String): String =
        ARTIFACTS.getValue(module).artifactId + ndkSuffix()

    /** `-ndk<major>` for NDK majors other than the default 23, also read from parent builds. */
    private fun Project.ndkSuffix(): String {
        var ndkMajor = findProperty("ndkMajor")
        var parent = gradle.parent
        while (ndkMajor == null && parent != null) {
            ndkMajor = parent.rootProject.findProperty("ndkMajor")
            parent = parent.parent
        }
        return if (ndkMajor != null && ndkMajor.toString() != "23") "-ndk$ndkMajor" else ""
    }

    private fun Project.registryDryRun(): Boolean =
        findProperty("mapbox.dryRun")?.toString()?.toBoolean()
            ?: System.getenv("SDK_REGISTRY_DRYRUN")?.toBoolean()
            ?: true

    private fun Node.children(name: String): List<Node> =
        (get(name) as NodeList).filterIsInstance<Node>()

    private fun Node.text(name: String): String = (get(name) as NodeList).text()

    private class Artifact(val artifactId: String, val sdkName: String)

    private companion object {
        const val GROUP_ID = "com.mapbox.navigationcore"
        const val URL = "https://github.com/mapbox/mapbox-navigation-android"
        const val SCM_URL = "scm:git@github.com:mapbox/mapbox-navigation-android.git"

        /** Module name to its artifact ID (without the NDK suffix) and SDK registry name. */
        val ARTIFACTS = mapOf(
            "libnavigation-android" to Artifact("android", "navigation-core-android"),
            "base" to Artifact("base", "navigation-core-base"),
            "navigation" to Artifact("navigation", "navigation-core-navigation"),
            "copilot" to Artifact("copilot", "navigation-core-copilot"),
            "metrics" to Artifact("metrics", "navigation-core-metrics"),
            "tripdata" to Artifact("tripdata", "navigation-core-tripdata"),
            "utils" to Artifact("utils", "navigation-core-utils"),
            "voice" to Artifact("voice", "navigation-core-voice"),
            "navigator" to Artifact("navigator", "navigation-core-navigator"),
            "ui-base" to Artifact("ui-base", "navigation-core-ui-base"),
            "ui-maps" to Artifact("ui-maps", "navigation-core-ui-maps"),
            "ui-utils" to Artifact("ui-utils", "navigation-core-ui-utils"),
            "notification" to Artifact("notification", "navigation-core-notification"),
            "search" to Artifact("search", "navigation-core-search"),
            "ui-components" to Artifact("ui-components", "navigation-core-ui-components"),
            "android-auto-components" to
                Artifact("android-auto-components", "navigation-core-androidauto"),
            "android-auto-virtual-display" to
                Artifact(
                    "android-auto-virtual-display",
                    "navigation-core-androidauto-virtual-display",
                ),
            "libtesting-router" to Artifact("test-router", "navigation-core-testing-router"),
            "libnavigation-custom-route" to Artifact("customroute", "navigation-core-custom-route"),
            "datainputs" to Artifact("datainputs", "navigation-core-datainputs"),
            "adasis" to Artifact("adasis", "navigation-core-adasis"),
            "ev" to Artifact("ev", "navigation-core-ev"),
            "ev-offline" to Artifact("ev-offline", "navigation-core-ev-offline"),
            "ev-rangemap" to Artifact("ev-rangemap", "navigation-core-ev-rangemap"),
            "ev-ui" to Artifact("ev-ui", "navigation-core-ev-ui"),
            "weather" to Artifact("weather", "navigation-core-weather"),
            "roadcam" to Artifact("roadcam", "navigation-core-roadcam"),
            "roadcam-ui" to Artifact("roadcam-ui", "navigation-core-roadcam-ui"),
            "libnavigation-compose" to Artifact("compose", "navigation-core-compose"),
            "libnavigation-compose-core" to
                Artifact("compose-core", "navigation-core-compose-core"),
            "libnavigation-compose-foundation" to
                Artifact("compose-foundation", "navigation-core-compose-foundation"),
            "coordination" to Artifact("coordination", "navigation-core-coordination"),
            "coordination-full-hd" to
                Artifact("coordination-full-hd", "navigation-core-coordination-full-hd"),
            "core-mapgpt" to Artifact("core-mapgpt", "navigation-core-mapgpt-core"),
            "ui-mapgpt" to Artifact("ui-mapgpt", "navigation-core-mapgpt-ui"),
            "applemusic-mapgpt" to
                Artifact("applemusic-mapgpt", "navigation-core-mapgpt-applemusic"),
            "driver-notification" to
                Artifact("driver-notification", "navigation-core-driver-notification"),
            "ev-driver-notification" to
                Artifact("ev-driver-notification", "navigation-core-ev-driver-notification"),
            "audio" to Artifact("audio", "navigation-core-audio"),
            "noa" to Artifact("noa", "navigation-core-noa"),
        )
    }
}
