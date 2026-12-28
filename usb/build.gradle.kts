// Boards on a USB cable, through the USB host API of Android. The serial line itself is in the engine.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.tpp.debugger.usb"
    compileSdk = 37
    defaultConfig.minSdk = 31
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":engine"))
    implementation(libs.coroutines.android)
}
