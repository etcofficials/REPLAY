// REPLAY for Windows (ETC Labs). A separate Gradle build from the Android app; run from G:\ETC-Music with
// .\gradlew.bat -p desktop <task>
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}
rootProject.name = "replay-desktop"
