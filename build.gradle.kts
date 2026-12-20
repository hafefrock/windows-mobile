// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.secrets) apply false
  alias(libs.plugins.google.services) apply false
  // Phase 4: modul Shizuku memakai id plugin tanpa versi; ditaruh di classpath root di sini.
  alias(libs.plugins.rikka.refine) apply false
}

// Phase 4: pengganti pengaturan bawaan upstream Shizuku (compileSdk, NDK, Java) untuk modul
// di shizuku-embedded/. Tidak menyentuh :app.
apply(from = "shizuku-embedded/shizuku-defaults.gradle")
