import java.time.LocalDate

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/** Runs Git in the project, or returns null where there is no Git or no repository. */
fun git(vararg args: String): String? = runCatching {
    val run = providers.exec {
        workingDir(rootDir)
        commandLine("git", *args)
        isIgnoreExitValue = true
    }
    run.standardOutput.asText.get().trim().takeIf { run.result.get().exitValue == 0 }
}.getOrNull()

// Says which commit a build came from, such as "+1a2b3c4d", with ".dirty" if files had changed since.
val commit = git("rev-parse", "--short=8", "HEAD")?.let { hash ->
    val changed = git("status", "--porcelain", "--", ".", ":!.idea")
    "+$hash" + if (changed.isNullOrEmpty()) "" else ".dirty"
}.orEmpty()

android {
    namespace = "com.delyk.contactcopy"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.delyk.contactcopy"
        minSdk = 36
        targetSdk = 37
        versionCode = 1
        versionName = "0.1$commit"
        // Shown under About, to tell which build is on a phone.
        buildConfigField("String", "BUILD_DATE", "\"${LocalDate.now()}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.all { it.useJUnitPlatform() }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)

    androidTestImplementation(libs.androidx.runner)
    androidTestImplementation(libs.androidx.junit)
}
