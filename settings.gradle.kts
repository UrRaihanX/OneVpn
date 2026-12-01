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
        // OpenVPN engine (ics-openvpn based). Same artifact the Flutter app resolves today.
        maven(url = "https://jitpack.io") {
            content { includeGroup("com.github.nizwar") }
        }
    }
}

rootProject.name = "OneVPN"
include(":app")
