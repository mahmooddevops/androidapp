import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(kotlin("test"))
}

// Real (sanitized) dumps live in <root>/fixtures/<app>/ and are read by the tests as classpath resources.
sourceSets.test {
    resources.srcDir("../fixtures")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "failed", "skipped")
        showStandardStreams = false
    }
}

// ./gradlew :core:run --args="indrive path/to/dump.xml"
application {
    mainClass.set("com.rideassist.core.DumpCheckKt")
}
