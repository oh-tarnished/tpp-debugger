// The Bluetooth driver of the Link runtime, from the copy in runtime/sources, and the connect that lets the app watch it.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.tpp.debugger.bluetooth"
    compileSdk = 37
    defaultConfig.minSdk = 33
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets["main"].kotlin.directories += listOf("gatt", "platform", "link").map {
        rootDir.resolve("runtime/sources/android/bluetooth/$it/src/main/kotlin").path
    }
}

dependencies {
    api(project(":link"))
    api(project(":engine"))
    implementation(libs.coroutines.android)
}
