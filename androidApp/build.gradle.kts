import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use(::load)
}
fun rawSetting(name: String): String? =
    providers.environmentVariable(name).orNull ?: local.getProperty(name)

fun setting(name: String, fallback: String = "") =
    (rawSetting(name) ?: fallback)
        .replace("\\", "\\\\").replace("\"", "\\\"").let { "\"$it\"" }

android {
    namespace = "com.westminsterchambers.android"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.westminsterchambers"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "1.0.5"
        buildConfigField("String", "SUPABASE_URL", setting("SUPABASE_URL", "https://mchyrpiryedhqftgqoyk.supabase.co"))
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", setting("SUPABASE_PUBLISHABLE_KEY"))
        buildConfigField("String", "APP_PRIVACY_POLICY_URL", setting("APP_PRIVACY_POLICY_URL", "https://sultanyahmed.github.io/Westminster-Chambers/"))
        buildConfigField("String", "FCM_APP_ID", setting("FCM_APP_ID"))
        buildConfigField("String", "FCM_PROJECT_ID", setting("FCM_PROJECT_ID"))
        buildConfigField("String", "FCM_SENDER_ID", setting("FCM_SENDER_ID"))
        buildConfigField("String", "FCM_API_KEY", setting("FCM_API_KEY"))
    }
    val uploadFile = rawSetting("ANDROID_UPLOAD_KEYSTORE")?.takeIf(String::isNotBlank)
    if (uploadFile != null) {
        val upload = signingConfigs.create("chambersUpload") {
            storeFile = rootProject.file(uploadFile)
            storePassword = requireNotNull(rawSetting("ANDROID_UPLOAD_STORE_PASSWORD"))
            keyAlias = requireNotNull(rawSetting("ANDROID_UPLOAD_KEY_ALIAS"))
            keyPassword = requireNotNull(rawSetting("ANDROID_UPLOAD_KEY_PASSWORD"))
        }
        buildTypes.named("release") { signingConfig = upload }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }
dependencies {
    implementation(project(":composeApp"))
    implementation(libs.activity)
    implementation(libs.firebase)
    implementation(libs.foundation)
    implementation(libs.material3)
}
