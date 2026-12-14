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

    if (lyricDocuments) {
        sourceSets.getByName("main").kotlin.srcDir("src/lyricDocuments/kotlin")
        sourceSets.getByName("androidTest").kotlin.srcDir("src/lyricDocumentsTest/kotlin")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_21

if (lyricDocuments) {
    dependencies {
        implementation(libs.jsoup)
        implementation(libs.snakeyaml)
        androidTestImplementation(libs.androidx.test.runner)
        androidTestImplementation(libs.androidx.test.junit)
    }
}
