import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.moriafly.universeplayer.lyrics"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 31
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_21

val lyricsInspection = providers.gradleProperty("lyricsInspection").map(String::toBooleanStrict).getOrElse(false)
if (lyricsInspection) {
    android.sourceSets.getByName("main").kotlin.srcDir("src/lyricsInspection/kotlin")
    android.sourceSets.getByName("androidTest").kotlin.srcDir("src/lyricsInspectionTest/kotlin")
    android.defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    dependencies {
        androidTestImplementation(libs.androidx.test.runner)
        androidTestImplementation(libs.androidx.test.junit)
    }
}
