pluginManagement {
    repositories {
        google { content { includeGroupByRegex("com\\.android.*|androidx.*|com\\.google\\.android.*") } }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google { content { includeGroupByRegex("com\\.android.*|androidx.*|com\\.google\\.android.*|com\\.google\\.ai.*|com\\.google\\.testing.*") } }
        mavenCentral()
    }
}
rootProject.name = "TypeDot"
include(":engine", ":app")
