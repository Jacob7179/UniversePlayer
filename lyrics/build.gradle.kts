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

val lyricsArchives = providers.gradleProperty("lyricsArchives").map(String::toBooleanStrict).getOrElse(false)
if (lyricsArchives) {
    android.defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    androidComponents.onVariants { variant ->
        variant.sources.kotlin?.addStaticSourceDirectory("src/lyricsArchives/kotlin")
        variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/lyricsArchivesTest/kotlin")
    }
    dependencies {
        implementation("org.apache.commons:commons-compress:1.28.0")
        implementation("org.tukaani:xz:1.10")
        implementation("com.github.luben:zstd-jni:1.6.0-2@aar")
        androidTestImplementation(libs.androidx.test.runner)
        androidTestImplementation(libs.androidx.test.junit)
    }
}
