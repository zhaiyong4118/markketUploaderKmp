import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

val desktopRuntimeArtifact = run {
    val os = System.getProperty("os.name").lowercase()
    val arch = System.getProperty("os.arch").lowercase()
    val architecture = if (arch == "aarch64" || arch == "arm64") "arm64" else "x64"

    when {
        os.contains("mac") -> "macos-$architecture"
        os.contains("win") -> "windows-$architecture"
        else -> error("Desktop runtime is configured for macOS and Windows only (found: $os/$arch)")
    }
}

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
        }

        jvmMain.dependencies {
            implementation("com.google.auth:google-auth-library-oauth2-http:1.59.0")
            implementation("io.ktor:ktor-client-core:3.6.3")
            implementation("io.ktor:ktor-client-cio:3.6.3")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
            implementation("org.jetbrains.compose.desktop:desktop-jvm-$desktopRuntimeArtifact:${libs.versions.compose.multiplatform.get()}")
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.example.apkmarketuploader.MainKt"
        providers.gradleProperty("packagingJdk").orNull?.let { javaHome = it }
        jvmArgs += listOf("-Dapple.awt.application.name=APK 发布台", "-Dapple.awt.application.appearance=system")

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "APK 发布台"
            packageVersion = "1.0.0"
            macOS {
                iconFile.set(project.file("packaging/app-icon.icns"))
                bundleID = "com.example.apkmarketuploader.kmp"
            }
        }
    }
}

