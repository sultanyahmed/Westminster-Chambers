plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
}

// Android's AAPT can mistake AppleDouble files for compiled resources on external volumes.
providers.environmentVariable("WESTMINSTER_BUILD_ROOT").orNull?.let { path ->
    val output = rootProject.file(path)
    allprojects {
        val module = if (this == rootProject) "root" else name
        layout.buildDirectory.set(output.resolve(module))
    }
}
