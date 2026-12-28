// The Link runtime for Kotlin (core, coroutines layer, UDP driver, encryption through the JCA), compiled from the copy in runtime/sources.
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

sourceSets {
    main {
        kotlin.setSrcDirs(
            listOf("link/core", "link", "link/drivers/udp", "link/adapters/jca").map { rootDir.resolve("runtime/sources/$it/src/main/kotlin") },
        )
    }
}

dependencies {
    api(libs.coroutines.core)
}
