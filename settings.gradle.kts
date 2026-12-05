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
        // NewPipe Extractor (vivos de YouTube) se publica en JitPack
        maven("https://jitpack.io")
    }
}
rootProject.name = "MiRadio"
include(":app")
