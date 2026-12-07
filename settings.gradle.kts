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
        // Linphone SDK (motor SIP)
        maven {
            url = uri("https://download.linphone.org/maven_repository")
            content { includeGroupByRegex("org\\.linphone.*") }
        }
    }
}

rootProject.name = "CallRouter"
include(":app")
