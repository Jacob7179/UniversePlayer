import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

val lyricDocuments = providers.gradleProperty("lyricDocuments").orNull == "true"

android {
    namespace = "com.moriafly.universeplayer.lyrics"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 31
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_21

if (lyricDocuments) {
    androidComponents.onVariants { variant ->
        variant.sources.kotlin?.addStaticSourceDirectory("src/lyricDocuments/kotlin")
        variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/lyricDocumentsTest/kotlin")
    }
    dependencies {
        implementation(libs.jsoup)
        implementation(libs.snakeyaml)
        androidTestImplementation(libs.androidx.test.runner)
        androidTestImplementation(libs.androidx.test.junit)
    }
}
