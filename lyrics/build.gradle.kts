import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

// The optional native codec is only needed for compressed DiffScope projects.
val packedDspx = providers.gradleProperty("packedDspx").map { it.toBoolean() }.orElse(false).get()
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
    if (includeMetadata) {
        variant.sources.kotlin?.addStaticSourceDirectory("src/metadata/kotlin")
        variant.sources.resources?.addStaticSourceDirectory("src/metadata/resources")
        variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/metadataTest/kotlin")
    }
}

dependencies {
    implementation("org.yaml:snakeyaml:2.5")
    implementation("net.lingala.zip4j:zip4j:2.12.0")
    if (packedDspx || includeMetadata) implementation("com.github.luben:zstd-jni:1.6.0-2@aar")
    if (includeMetadata) {
        implementation("org.brotli:dec:0.1.2")
    }
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}

kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_21
