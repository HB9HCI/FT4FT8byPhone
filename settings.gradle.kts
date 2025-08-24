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

rootProject.name = "FT4FT8byPhone"
include(":app")
include(":audio-processing")
include(":ft4-decoder")
include(":ft8-decoder")
include(":ft4-encoder")
include(":ft8-encoder")
include(":dsp-core")
include(":protocol-common")
include(":ui-components")
include(":feature-main")
