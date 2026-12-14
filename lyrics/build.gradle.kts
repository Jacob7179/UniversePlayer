import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

val metadataLyrics = providers.gradleProperty("enableMetadataLyrics").map(String::toBooleanStrict).getOrElse(false)
val dwgLyrics = providers.gradleProperty("enableDwgLyrics").map(String::toBooleanStrict).getOrElse(false)
val includeMetadata = metadataLyrics || dwgLyrics

android {
    namespace = "com.moriafly.universeplayer.lyrics"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 31
        if (includeMetadata) testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_21

if (includeMetadata) {
    androidComponents.onVariants { variant ->
        variant.sources.kotlin?.addStaticSourceDirectory("src/metadata/kotlin")
        variant.sources.resources?.addStaticSourceDirectory("src/metadata/resources")
        variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/metadataTest/kotlin")
    }
    dependencies {
        implementation("org.brotli:dec:0.1.2")
        implementation("com.github.luben:zstd-jni:1.6.0-2@aar")
        androidTestImplementation(libs.androidx.test.runner)
        androidTestImplementation(libs.androidx.test.junit)
    }
}
