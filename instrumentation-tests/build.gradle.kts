import com.android.build.gradle.api.ApkVariantOutput
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("com.android.application")
    id("kotlin-android")
    id("com.mapbox.maps.token")
    id("com.mapbox.navigation.ktlint")
    id("com.mapbox.navigation.instrumentation-testing")
}

val nroDefault = findProperty("nroDefault")?.toString() ?: "false"

android {
    namespace = "com.mapbox.navigation.instrumentation_tests"
    compileSdk = libs.versions.compileSdkVersion.get().toInt()

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    defaultConfig {
        applicationId = "com.mapbox.navigation.instrumentation_tests"
        minSdk = libs.versions.minSdkVersion.get().toInt()
        targetSdk = libs.versions.targetSdkVersion.get().toInt()
        versionCode = 1
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
        vectorDrawables.useSupportLibrary = true

        // Thread that drives the Mapbox SDKs in the tests, set through the MapboxThreadProvider
        // manifest meta-data. -PmapboxThreadProvider=one runs them on a dedicated background
        // thread; the default keeps them on the main thread. The runner argument tells
        // MapboxThreadProviderTest which thread a local run has to find.
        val mapboxThreadProvider = findProperty("mapboxThreadProvider")?.toString() ?: "main"
        manifestPlaceholders["mapboxThreadProvider"] = when (mapboxThreadProvider) {
            "main" -> "com.mapbox.common.MainMapboxThreadProvider"
            "one" -> "com.mapbox.common.OneMapboxThreadProvider"
            else -> throw GradleException(
                "Unknown mapboxThreadProvider '$mapboxThreadProvider', use 'main' or 'one'",
            )
        }
        testInstrumentationRunnerArguments["mapboxThreadProvider"] = mapboxThreadProvider

        // Thread the tests call the SDK from, which is the thread of the sdkTest block.
        // -PsdkTestThread=mapbox calls it on the Mapbox thread; the default keeps the calls on
        // the main thread, like an app that did not move them. Only a runner argument: the same
        // APKs serve both.
        val sdkTestThread = findProperty("sdkTestThread")?.toString() ?: "main"
        if (sdkTestThread !in setOf("main", "mapbox")) {
            throw GradleException("Unknown sdkTestThread '$sdkTestThread', use 'main' or 'mapbox'")
        }
        testInstrumentationRunnerArguments["sdkTestThread"] = sdkTestThread
    }

    buildFeatures {
        viewBinding = true
    }

    // kotlinx-coroutines-debug and its dependencies ship these files more than once.
    packaging {
        resources.excludes += setOf(
            "**/attach_hotspot_windows.dll",
            "META-INF/licenses/**",
            "META-INF/AL2.0",
            "META-INF/LGPL2.1",
        )
    }

    // App APK name when nroDefault=true (test APK moved in afterEvaluate to avoid read-only output)
    if (nroDefault == "true") {
        applicationVariants.all {
            outputs.all {
                val output = this as ApkVariantOutput
                val name = output.outputFile?.name
                if (name != null && name.endsWith(".apk")) {
                    output.outputFileName = name.replace(".apk", "-nro.apk")
                }
            }
        }
    }
}

dependencies {
    // Mapbox Navigation SDK
    api(project(":libnavigation-android"))
    api(project(":ui-utils"))
    api(project(":utils"))
    api(project(":ui-components"))

    // test
    androidTestImplementation(project(":libtesting-ui"))
    androidTestImplementation(project(":libtesting-navigation-core-utils"))
    androidTestImplementation(project(":libtesting-router"))
    androidTestImplementation(libs.mapboxNavigator)
    androidTestImplementation(libs.mapboxOfflineSearch)
    implementation(project(":libtesting-resources"))

    // Coroutines
    implementation(libs.coroutinesAndroid)

    // Support libraries
    implementation(libs.bundles.appSupportLibraries)

    implementation(libs.gmsLocation)
}

tasks.withType<KotlinCompile>().configureEach {
    kotlinOptions {
        freeCompilerArgs += "-opt-in=com.mapbox.navigation.base.ExperimentalPreviewMapboxNavigationAPI"
    }
}

fun moveApks(from: File, to: File, accepts: (String) -> Boolean, rename: (String) -> String) {
    from.listFiles()?.filter { accepts(it.name) }?.forEach { apk ->
        to.mkdirs()
        Files.copy(apk.toPath(), to.resolve(rename(apk.name)).toPath(), StandardCopyOption.REPLACE_EXISTING)
        apk.delete()
    }
}

afterEvaluate {
    tasks.matching { it.name.matches(Regex("assemble\\w+(AndroidTest)?$")) }.configureEach {
        inputs.property("nroDefault", nroDefault)
    }
    val nroSuffix = if (nroDefault == "true") "nro-true" else "nro-false"
    // Move app APK to variant-nro-true/ or variant-nro-false/ so both coexist in CI workspace
    val appAssemble = Regex("assemble(\\w+)")
    tasks.matching { it.name.matches(appAssemble) && !it.name.endsWith("AndroidTest") }.configureEach {
        val variant = appAssemble.matchEntire(name)!!.groupValues[1].lowercase()
        doLast {
            moveApks(
                file("build/outputs/apk/$variant"),
                file("build/outputs/apk/$variant-$nroSuffix"),
                accepts = { it.endsWith(".apk") },
                rename = { it },
            )
        }
    }
    // Move androidTest APK to variant-nro-true/ or variant-nro-false/
    val androidTestAssemble = Regex("assemble(\\w+)AndroidTest")
    tasks.matching { it.name.matches(androidTestAssemble) }.configureEach {
        val variant = androidTestAssemble.matchEntire(name)!!.groupValues[1].lowercase()
        doLast {
            moveApks(
                file("build/outputs/apk/androidTest/$variant"),
                file("build/outputs/apk/androidTest/$variant-$nroSuffix"),
                accepts = { it.endsWith("-androidTest.apk") || it.endsWith("-androidTest-nro.apk") },
                rename = {
                    if (nroDefault == "true") {
                        it.replace("-androidTest.apk", "-androidTest-nro.apk")
                    } else {
                        it.replace("-androidTest-nro.apk", "-androidTest.apk")
                    }
                },
            )
        }
    }
}
