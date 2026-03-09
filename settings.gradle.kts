pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

@Suppress("UnstableApiUsage")
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
        maven("https://dl.cloudsmith.io/public/libp2p/jvm-libp2p/maven/")
        maven("https://artifacts.consensys.net/public/maven/maven/")
    }
}

rootProject.name = "qpeer-android-lib"
include(":lib")
