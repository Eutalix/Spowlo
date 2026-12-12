import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    alias(libs.plugins.kotlin.serialization)
    id("maven-publish")
}

val versionName = "1.0.0"

val targetAbi = (findProperty("targetAbi") as String?) ?: "arm64-v8a"

val pythonBundleVersion = providers
    .fileContents(layout.projectDirectory.file("src/bundled/assets/$targetAbi/libpython.tar.xz"))
    .asBytes.get()
    .let { MessageDigest.getInstance("SHA-256").digest(it) }
    .joinToString("") { "%02x".format(it.toInt() and 0xff) }

val localProperties = Properties().apply {
    val file = project.rootDir.resolve("local.properties")
    if (file.exists()) {
        load(file.inputStream())
    }
}

android {
    namespace = "com.bobbyesp.library"
    compileSdk = 36

    defaultConfig {
        minSdk = 26

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")

        buildConfigField("String", "PYTHON_BUNDLE_VERSION", "\"$pythonBundleVersion\"")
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
        getByName("nonbundled") {
            java.srcDir("src/nonbundled/java")
            jniLibs.srcDirs("src/nonbundled/jniLibs")
        }
        getByName("bundled") {
            java.srcDir("src/bundled/java")
            assets.setSrcDirs(listOf("src/bundled/assets/$targetAbi"))
            jniLibs.srcDirs("src/bundled/jniLibs")
        }
    }

    buildTypes {
        all {
            val clientId = localProperties.getProperty("CLIENT_ID") ?: "null"
            val clientSecret = localProperties.getProperty("CLIENT_SECRET") ?: "null"
            
            buildConfigField("String", "CLIENT_ID", "\"$clientId\"")
            buildConfigField("String", "CLIENT_SECRET", "\"$clientSecret\"")
        }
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
    api(project(":core"))
    implementation(project(":common"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android) 

    implementation(libs.commons.io)

    //Serialization
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit4)
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.test.espresso.core)
}