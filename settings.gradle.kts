@file:Suppress("UnstableApiUsage", "JcenterRepositoryObsolete")

pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://gitlab.e.foundation/api/v4/groups/9/-/packages/maven")
        maven("https://jitpack.io")
    }
}

enableFeaturePreview("VERSION_CATALOGS")

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")

rootProject.name = "PearLauncher"
