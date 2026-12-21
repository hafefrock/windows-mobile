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

// Phase 4 (mode elevated): modul Shizuku yang ditanam di shizuku-embedded/.
// Nama proyek sengaja sama dengan upstream supaya project(":aidl") dst. di build.gradle
// mereka tetap cocok tanpa diubah. Pengaturan bawaan (compileSdk, NDK, Java) ada di
// shizuku-embedded/shizuku-defaults.gradle. Modul `manager` dan `shell` tidak dipetakan
// (UI Shizuku tidak dipakai); kode ADB/pairing/starter-nya dibungkus modul :shizuku-adb.
val shizukuApiModules = listOf("aidl", "shared", "api", "provider", "rish", "server-shared")
val shizukuServerModules = listOf("server", "starter", "common")
for (name in shizukuApiModules) {
  include(":$name")
  project(":$name").projectDir = file("shizuku-embedded/Shizuku-API/$name")
}
for (name in shizukuServerModules) {
  include(":$name")
  project(":$name").projectDir = file("shizuku-embedded/Shizuku/$name")
}

// Modul milik Windows Mobile (bukan upstream): klien ADB, pairing Wireless Debugging, starter.
include(":shizuku-adb")
project(":shizuku-adb").projectDir = file("shizuku-embedded/adb-core")
