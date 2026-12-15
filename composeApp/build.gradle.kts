import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose)
    alias(libs.plugins.android.library)
}
kotlin {
    androidTarget { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
    listOf(iosArm64(), iosSimulatorArm64(), iosX64()).forEach { target ->
        target.binaries.framework {
            baseName = "Chambers"
            isStatic = true
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.material3)
            implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
            implementation(libs.lifecycle.compose)
            implementation(libs.lifecycle.runtime)
            implementation(libs.navigation)
            implementation(libs.coroutines)
            implementation(libs.serialization)
            implementation(libs.koin)
            implementation(libs.auth)
            implementation(libs.postgrest)
            implementation(libs.realtime)
            implementation(libs.coil)
        }
        androidMain.dependencies { implementation(libs.ktor.okhttp) }
        iosMain.dependencies { implementation(libs.ktor.darwin) }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
android {
    namespace = "com.westminsterchambers.shared"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
compose.resources { packageOfResClass = "com.westminsterchambers.resources" }
