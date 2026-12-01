pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        mavenCentral()
        google()
    }
}

rootProject.name = "ride-offer-assistant"

// :core is plain Kotlin/JVM (parser, rule engine, adapters) and builds anywhere.
include(":core")

// :app is the Android module. It is only included when an Android SDK is configured
// (Android Studio writes local.properties with sdk.dir automatically).
val hasAndroidSdk =
    (file("local.properties").takeIf { it.exists() }?.readText()?.contains("sdk.dir") == true) ||
        System.getenv("ANDROID_HOME") != null ||
        System.getenv("ANDROID_SDK_ROOT") != null
if (hasAndroidSdk) {
    include(":app")
}
