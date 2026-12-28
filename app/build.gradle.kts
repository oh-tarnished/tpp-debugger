// The Android app: the screens over the engine.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "dev.tpp.debugger"
    compileSdk = 37
    defaultConfig {
        applicationId = "dev.tpp.debugger"
        minSdk = 31
        targetSdk = 37
        versionCode = 10
        versionName = "0.1.9"
    }
    buildFeatures.compose = true
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging.resources.excludes += listOf("google/protobuf/**", "META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin")
    testOptions.unitTests.isIncludeAndroidResources = true
    lint {
        abortOnError = true
        checkDependencies = false
    }
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":bluetooth"))
    implementation(project(":usb"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtime)
    implementation(libs.coroutines.android)
    debugImplementation(libs.compose.test.manifest)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test)
    testImplementation(libs.kotlin.test)
    testImplementation(testFixtures(project(":updates")))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi.core)
    testImplementation(libs.roborazzi.compose)
}
