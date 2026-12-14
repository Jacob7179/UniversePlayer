import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

val lyricsInspection = providers.gradleProperty("lyricsInspection").map(String::toBooleanStrict).getOrElse(false)
// The optional native codec is only needed for compressed DiffScope projects.
val packedDspx = providers.gradleProperty("packedDspx").map { it.toBoolean() }.orElse(false).get()
val lyricDocuments = providers.gradleProperty("lyricDocuments").orNull == "true"
val lyricsArchives = providers.gradleProperty("lyricsArchives").map(String::toBooleanStrict).getOrElse(false)
val metadataLyrics = providers.gradleProperty("enableMetadataLyrics").map(String::toBooleanStrict).getOrElse(false)
val dwgLyrics = providers.gradleProperty("enableDwgLyrics").map(String::toBooleanStrict).getOrElse(false)
val includeMetadata = metadataLyrics || dwgLyrics
val lyricsVideo = providers.gradleProperty("lyricsVideo").map(String::toBooleanStrict).getOrElse(false)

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
    if (lyricsArchives || lyricsInspection) {
        variant.sources.kotlin!!.addStaticSourceDirectory("src/lyricMembers/kotlin")
    }
    if (lyricsInspection) {
        variant.sources.kotlin!!.addStaticSourceDirectory("src/lyricsInspection/kotlin")
        variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/lyricsInspectionTest/kotlin")
    }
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
    if (includeMetadata) {
        variant.sources.kotlin?.addStaticSourceDirectory("src/metadata/kotlin")
        variant.sources.resources?.addStaticSourceDirectory("src/metadata/resources")
        variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/metadataTest/kotlin")
    }
    if (lyricsVideo) {
        variant.sources.kotlin!!.addStaticSourceDirectory("src/lyricsVideo/kotlin")
        variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/lyricsVideoTest/kotlin")
    }
}

dependencies {
    implementation(libs.snakeyaml)
    implementation("net.lingala.zip4j:zip4j:2.12.0")
    if (packedDspx || lyricsArchives || includeMetadata) implementation("com.github.luben:zstd-jni:1.6.0-2@aar")
    if (lyricsArchives) {
        implementation("org.apache.commons:commons-compress:1.28.0")
        implementation("org.tukaani:xz:1.10")
    }
    if (lyricDocuments) {
        implementation(libs.jsoup)
    }
    if (includeMetadata) {
        implementation("org.brotli:dec:0.1.2")
    }
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}

kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_21
