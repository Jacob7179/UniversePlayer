import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

val lyricsInspection = providers.gradleProperty("lyricsInspection").map(String::toBooleanStrict).getOrElse(false)
// The optional native codec is only needed for compressed DiffScope projects.
val packedDspx = providers.gradleProperty("packedDspx").map { it.toBoolean() }.orElse(false).get()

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

androidComponents.onVariants { variant ->
    if (lyricsInspection) {
        variant.sources.kotlin!!.addStaticSourceDirectory("src/lyricsInspection/kotlin")
        variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/lyricsInspectionTest/kotlin")
    }
    val codecSource = if (packedDspx) "src/zstd/kotlin" else "src/plain/kotlin"
    variant.sources.kotlin!!.addStaticSourceDirectory(codecSource)
}

dependencies {
    implementation("org.yaml:snakeyaml:2.5")
    implementation("net.lingala.zip4j:zip4j:2.12.0")
    if (packedDspx) implementation("com.github.luben:zstd-jni:1.6.0-2@aar")
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}

kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_21
