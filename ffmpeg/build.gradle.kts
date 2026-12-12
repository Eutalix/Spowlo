import java.security.MessageDigest

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("maven-publish")
}

val versionName = "1.0.0"

val targetAbi = (findProperty("targetAbi") as String?) ?: "arm64-v8a"

val ffmpegBundleVersion = providers
    .fileContents(layout.projectDirectory.file("src/main/assets/$targetAbi/libffmpeg.tar.xz"))
    .asBytes.get()
    .let { MessageDigest.getInstance("SHA-256").digest(it) }
    .joinToString("") { "%02x".format(it.toInt() and 0xff) }

android {
    namespace = "com.bobbyesp.ffmpeg"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")

        buildConfigField("String", "FFMPEG_BUNDLE_VERSION", "\"$ffmpegBundleVersion\"")
    }

    flavorDimensions.add("bundling")

    productFlavors {
        create("bundled") {
            dimension = "bundling"
        }
        create("nonbundled") {
            dimension = "bundling"
        }
    }

    sourceSets {
        getByName("main") {
            assets.setSrcDirs(listOf("src/main/assets/$targetAbi"))
        }
        getByName("nonbundled") {
            java.srcDir("src/nonbundled/java")
            jniLibs.srcDirs("src/nonbundled/jniLibs")
        }
        getByName("bundled") {
            java.srcDir("src/bundled/java")
            jniLibs.srcDirs("src/bundled/jniLibs")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
    
    packaging {
        jniLibs.useLegacyPackaging = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar"))))
    implementation(libs.androidx.core.ktx)
    implementation(project(":library"))
    implementation(project(":common"))
    implementation(libs.commons.io)
}