// REPLAY for Windows (ETC Labs). Compose for Desktop on the JVM: a native Windows app, packaged with its own runtime.
// It shares REPLAY's backend (Supabase: ETC Account, REPLAY Cloud, Blend) and theme names with the Android app.
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.util.Properties

plugins {
    kotlin("jvm") version "2.3.10"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.10"
    id("org.jetbrains.compose") version "1.11.1"
}

group = "com.etclabs.replay"
version = "2.0.0"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.components.resources)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
    testImplementation(kotlin("test"))
}

kotlin { jvmToolchain(21) }

tasks.test { useJUnitPlatform() }

// the same public values the Android build reads: the Supabase URL and publishable key, and REPLAY's Discord
// application ID (none of them secret). Read from ../local.properties or the environment, written into the app.
val generatedDir = layout.buildDirectory.dir("generated/replay")
val generateConfig by tasks.registering {
    val props = Properties().apply {
        val f = rootProject.file("../local.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    fun setting(name: String) = (props.getProperty(name) ?: System.getenv(name) ?: "").trim()
    val values = mapOf(
        "SUPABASE_URL" to setting("ETC_SUPABASE_URL").trimEnd('/'),
        "SUPABASE_KEY" to setting("ETC_SUPABASE_ANON_KEY"),
        "DISCORD_APP_ID" to setting("DISCORD_CLIENT_ID"),
        "VERSION" to project.version.toString(),
    )
    inputs.properties(values)
    outputs.dir(generatedDir)
    doLast {
        val out = generatedDir.get().file("com/etclabs/replay/desktop/BuildConfig.kt").asFile
        out.parentFile.mkdirs()
        out.writeText(
            "package com.etclabs.replay.desktop\n\n// generated from local.properties; public values only\nobject BuildConfig {\n" +
                values.entries.joinToString("\n") { (k, v) -> "    const val $k = \"${v.replace("\"", "")}\"" } + "\n}\n",
        )
    }
}
kotlin.sourceSets.main { kotlin.srcDir(generatedDir) }
// REPLAY 2.0: the recommendation rules both apps share (mixes, taste, languages), compiled into each app; their tests run here
kotlin.sourceSets.main { kotlin.srcDir("../shared/intel/src/main/kotlin") }
kotlin.sourceSets.main { kotlin.srcDir("../shared/design/src/main/kotlin") }
kotlin.sourceSets.test { kotlin.srcDir("../shared/intel/src/test/kotlin") }
tasks.named("compileKotlin") { dependsOn(generateConfig) }

compose.desktop {
    application {
        mainClass = "com.etclabs.replay.desktop.MainKt"
        jvmArgs += listOf("-Xms64m", "-Xmx512m", "-XX:+UseSerialGC", "-Dsun.java2d.uiScale.enabled=true")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "REPLAY"
            packageVersion = project.version.toString()
            description = "REPLAY by ETC Labs. Your music. Your moment."
            vendor = "ETC Labs"
            copyright = "ETC Labs. GPL-3.0. Built on Mochy Music by realidkroo."
            licenseFile.set(rootProject.file("../LICENSE"))
            appResourcesRootDir.set(project.layout.projectDirectory.dir("appResources"))
            modules("java.net.http", "java.desktop", "jdk.unsupported", "java.naming")
            windows {
                iconFile.set(project.file("packaging/replay.ico"))
                menu = true
                menuGroup = "ETC Labs"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "6f1d3f0e-4c8b-4f7e-9a5b-2f3c0e7d9a41"
            }
        }
    }
}
