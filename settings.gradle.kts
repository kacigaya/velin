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
        exclusiveContent {
            forRepository {
                maven("https://repo1.maven.org/maven2")
            }
            filter {
                includeModule("org.jetbrains.kotlin", "compose-group-mapping")
            }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "velin"

includeBuild("kit") {
    dependencySubstitution {
        substitute(module("app.kit:theme")).using(project(":theme"))
        substitute(module("app.kit:ui")).using(project(":ui"))
        substitute(module("app.kit:update")).using(project(":update"))
    }
}

include(":app")
include(":core:designsystem")
include(":feature:auth")
include(":feature:mail")

include(":core:domain")
include(":core:sdk")
include(":core:network")
include(":core:data")
include(":core:html")
include(":core:notifications")
