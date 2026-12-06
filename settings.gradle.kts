pluginManagement {
    includeBuild("build-logic")
    repositories {
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/") }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "AIFriend"
include(":app")
include(":core:ai")
include(":core:avatar")
include(":core:live2d")
include(":core:vrm")
include(":core:table")
include(":feature:werewolf")
include(":ui:werewolf")
include(":feature:undercover")
include(":ui:undercover")
include(":feature:clocktower")
include(":ui:clocktower")
include(":core:repository")
include(":core:network")
include(":feature:home")
include(":core:common")
include(":core:persona")
include(":core:tts")
include(":ui:common")
include(":ui:agent")
include(":ui:room")
include(":ui:home")
include(":feature:agent")
include(":feature:room")
