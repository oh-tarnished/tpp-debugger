// The host side of firmware updates (runtime-kotlin's updates), compiled from the copy in runtime/sources. The test fixtures
// are a pretend board: the scripted device of runtime-kotlin behind a UDP socket. Only it checks signatures, so the adapter for
// that is not in the app.
plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-test-fixtures`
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

val copied = rootDir.resolve("runtime/sources")

sourceSets {
    main {
        kotlin.setSrcDirs(
            listOf(
                "updates/core/src/main/kotlin",
                "updates/src/main/kotlin",
                "updates/generated",
                "link/adapters/protobuf/src/main/kotlin",
            ).map(copied::resolve),
        )
        resources.setSrcDirs(listOf(copied.resolve("updates/schema")))
    }
    testFixtures {
        kotlin.setSrcDirs(listOf(copied.resolve("updates/src/test/kotlin"), copied.resolve("updates/adapters/jca/src/main/kotlin"), file("src/testFixtures/kotlin")))
    }
}

dependencies {
    api(project(":link"))
    implementation(libs.protobuf.java)
    testFixturesImplementation(libs.protobuf.java)
}
