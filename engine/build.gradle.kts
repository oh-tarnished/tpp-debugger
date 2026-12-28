// The debugger without a screen: contracts, decoding, the log, problems and tests. Plain JVM code.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    api(project(":link"))
    implementation(project(":updates"))
    implementation(libs.protobuf.java)
    implementation(libs.serialization.json)
    testImplementation(libs.kotlin.test)
    testImplementation(testFixtures(project(":updates")))
}
