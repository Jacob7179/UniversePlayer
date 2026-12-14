import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

// The optional native codec is only needed for compressed DiffScope projects.
val packedDspx = providers.gradleProperty("packedDspx").map { it.toBoolean() }.orElse(false).get()
val lyricDocuments = providers.gradleProperty("lyricDocuments").orNull == "true"
val lyricsArchives = providers.gradleProperty("lyricsArchives").map(String::toBooleanStrict).getOrElse(false)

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
    val codecSource = if (packedDspx) "src/zstd/kotlin" else "src/plain/kotlin"
    variant.sources.kotlin!!.addStaticSourceDirectory(codecSource)
    if (lyricDocuments) {
        variant.sources.kotlin?.addStaticSourceDirectory("src/lyricDocuments/kotlin")
        variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/lyricDocumentsTest/kotlin")
    }
    if (lyricsArchives) {
        variant.sources.kotlin?.addStaticSourceDirectory("src/lyricsArchives/kotlin")
        variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/lyricsArchivesTest/kotlin")
    }
}

dependencies {
    implementation(libs.snakeyaml)
    implementation("net.lingala.zip4j:zip4j:2.12.0")
    if (packedDspx || lyricsArchives) implementation("com.github.luben:zstd-jni:1.6.0-2@aar")
    if (lyricsArchives) {
        implementation("org.apache.commons:commons-compress:1.28.0")
        implementation("org.tukaani:xz:1.10")
    }
    if (lyricDocuments) {
        implementation(libs.jsoup)
    }
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}

kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_21
