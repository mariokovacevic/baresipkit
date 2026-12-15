import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// A git-ignored profile for one deployment (see README.md, "A profile for your deployment").
val local = file("src/local")
val localProperties =
    Properties().apply {
        local
            .resolve("local.properties")
            .takeIf { it.isFile }
            ?.inputStream()
            ?.use { load(it) }
    }

android {
    namespace = "io.github.mariokovacevic.baresipkit.sample"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.mariokovacevic.baresipkit.sample"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        localProperties.getProperty("applicationId")?.let { applicationId = it }
        localProperties.getProperty("versionCode")?.let { versionCode = it.toInt() }
        localProperties.getProperty("versionName")?.let { versionName = it }
    }

    localProperties.getProperty("signing.storeFile")?.let { storeFile ->
        val localSigning =
            signingConfigs.create("local") {
                this.storeFile = file(storeFile)
                storePassword = localProperties.getProperty("signing.storePassword")
                keyAlias = localProperties.getProperty("signing.keyAlias")
                keyPassword = localProperties.getProperty("signing.keyPassword")
            }
        buildTypes.getByName("debug").signingConfig = localSigning
        buildTypes.getByName("release").signingConfig = localSigning
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    if (local.resolve("kotlin").isDirectory) {
        sourceSets.getByName("main").java.srcDir(local.resolve("kotlin"))
    }
    // Resources and a manifest of the profile go on the build types, so they can replace the
    // sample's own resources, which the main source set holds.
    for (buildType in listOf("debug", "release")) {
        sourceSets.getByName(buildType) {
            if (local.resolve("res").isDirectory) res.srcDir(local.resolve("res"))
            if (local.resolve("AndroidManifest.xml").isFile) manifest.srcFile(local.resolve("AndroidManifest.xml"))
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":baresipkit"))
    implementation(project(":baresipkit-audio"))
    implementation(project(":baresipkit-video"))
    implementation(project(":baresipkit-telecom"))
    implementation(project(":baresipkit-push"))
    implementation(project(":baresipkit-compose"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.core.telecom)
    implementation(libs.lifecycle.process)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.uiautomator)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    localProperties
        .getProperty("dependencies")
        ?.split(',')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.forEach { implementation(it) }
}
