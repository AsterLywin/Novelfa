pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "Novelfa"
include(":app", ":core:domain", ":core:common", ":core:parser", ":core:data", ":core:ui", ":feature:reader", ":feature:library", ":feature:settings")
