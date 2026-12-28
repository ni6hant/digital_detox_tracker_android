pluginManagement {
    includeBuild("build-logic")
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

rootProject.name = "DigitalDetoxTracker"
include(":app")
include(":core:domain")
include(":core:data")
include(":core:ui")
include(":feature:trackers")
include(":feature:reminders")
include(":feature:achievements")
include(":feature:settings")
include(":platform:notifications")
include(":platform:widget")
