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
    }
}

rootProject.name = "T"
include(":app", ":core:ai", ":core:data", ":core:module", ":core:reminders", ":core:ui", ":feature:birthdays", ":feature:diet")
