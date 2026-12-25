import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.compose)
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
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.gson)

    testImplementation(libs.junit)
}

compose.desktop {
    application {
        mainClass = "com.audiobook.player.desktop.MainKt"

        nativeDistributions {
            targetFormats(
                TargetFormat.Msi,
                TargetFormat.Exe,
                TargetFormat.Deb,
            )
            packageName = "AudiobookPlayer"
            packageVersion = "1.0.0"
            description = "Офлайн-плеер аудиокниг для Windows и Linux"
            vendor = "AudiobookPlayer"

            windows {
                menuGroup = "AudiobookPlayer"
                upgradeUuid = "9a3d9c52-84c6-4f3c-9c71-6e2b4d9a1c17"
                shortcut = true
            }
            linux {
                packageName = "audiobook-player"
                shortcut = true
            }
        }
    }
}
