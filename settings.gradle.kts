pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        if (providers.gradleProperty("lyricsOcr").map(String::toBooleanStrict).getOrElse(false)) {
            maven {
                url = uri("https://jitpack.io")
                content { includeGroup("cz.adaptech.tesseract4android") }
            }
        }
    }
}

rootProject.name = "UniversePlayer"
include(":app", ":player", ":lyrics")
