plugins {
    alias(libs.plugins.android.application) apply false
    // Kotlin 2.5.0 here also raises AGP's built-in Kotlin (2.2.10) to match.
    alias(libs.plugins.kotlin.compose) apply false
}
