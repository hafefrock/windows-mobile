pluginManagement {
  repositories {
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

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
    // Phase 2: engine emulator terminal Termux (Apache-2.0) hanya tersedia lewat JitPack.
    maven {
      url = uri("https://jitpack.io")
      content { includeGroup("com.github.termux.termux-app") }
    }
  }
}

rootProject.name = "Windows Mobile"

include(":app")
