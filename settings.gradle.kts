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
include(":app", ":core:ai", ":core:data", ":core:files", ":core:module", ":core:reminders", ":core:ui", ":feature:alerts", ":feature:audiobooks", ":feature:birthdays", ":feature:books", ":feature:diet", ":feature:money")
