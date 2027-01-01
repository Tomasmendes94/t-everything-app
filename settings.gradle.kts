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
include(":app", ":core:ai", ":core:data", ":core:files", ":core:map", ":core:module", ":core:push", ":core:reminders", ":core:ui", ":core:vault", ":core:watch", ":feature:alerts", ":feature:audiobooks", ":feature:birthdays", ":feature:books", ":feature:codes", ":feature:diet", ":feature:lisbon", ":feature:money", ":feature:passwords", ":wear")
