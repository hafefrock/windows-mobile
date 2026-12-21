import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  // NDK yang sama dengan CI (android-build.yml) dan native-proot/build.sh.
  ndkVersion = "27.2.12479018"

  defaultConfig {
    applicationId = "com.aistudio.fluentdesktop.qvxkmr"
    minSdk = 24
    targetSdk = 37
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    // Target ABI: hanya ARM (armv7a = armeabi-v7a, armv8a = arm64-v8a).
    ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
  }

  // Phase 2: libwinmobile_pty.so (PTY asli via JNI) dibangun dari native-pty/ lewat CMake.
  externalNativeBuild {
    cmake {
      path = file("../native-pty/CMakeLists.txt")
      version = "3.22.1"
    }
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  // Phase 4: modul Shizuku (shizuku-embedded/) dikompilasi dengan Java 21, dan javac menolak memakai
  // kelas berversi lebih tinggi dari targetnya. Karena itu :app ikut Java 21 (CI harus memakai JDK 21).
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  packaging {
    jniLibs {
      useLegacyPackaging = true
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// ---------------------------------------------------------------------------------------------
// PRoot native (Phase 1): bangun libproot.so + libproot-loader.so ke src/main/jniLibs/<abi>/
// lewat native-proot/build.sh, sehingga ikut terbungkus di APK tanpa meng-commit binary.
// - Hanya jalan di Linux dan bila NDK ditemukan (ANDROID_NDK_HOME, atau
//   $ANDROID_HOME/ndk/27.2.12479018 seperti di GitHub Actions); selain itu dilewati.
// - Dilewati per-ABI bila libproot.so sudah ada (mis. dibangun/disalin manual).
// - Kegagalan hanya memberi peringatan agar build APK tidak ikut mati; tambahkan
//   -PrequireProot=true untuk membuatnya gagal keras.
// Semua nilai dibuat sebagai variabel LOKAL di dalam task (bukan properti script) supaya
// kompatibel dengan Gradle configuration cache.
// ---------------------------------------------------------------------------------------------
val buildNativeProot = tasks.register("buildNativeProot") {
  group = "native"
  description = "Bangun libproot.so & libproot-loader.so (arm64-v8a, armeabi-v7a) ke jniLibs."

  val script = rootProject.file("native-proot/build.sh")
  val abis = listOf("arm64-v8a", "armeabi-v7a")
  val jniDir = layout.projectDirectory.dir("src/main/jniLibs").asFile
  val repoRoot = rootProject.projectDir
  val required = providers.gradleProperty("requireProot").orNull == "true"
  val ndkVersion = "27.2.12479018"
  val isLinux = System.getProperty("os.name").contains("Linux", ignoreCase = true)

  onlyIf { script.exists() && isLinux && abis.any { !File(jniDir, "$it/libproot.so").exists() } }

  doLast {
    val ndk = System.getenv("ANDROID_NDK_HOME")?.takeIf { File(it).isDirectory }
      ?: listOfNotNull(System.getenv("ANDROID_HOME"), System.getenv("ANDROID_SDK_ROOT"))
        .map { File(it, "ndk/$ndkVersion") }
        .firstOrNull { it.isDirectory }
        ?.path
    if (ndk == null) {
      val msg = "NDK $ndkVersion tidak ditemukan; libproot tidak dibangun."
      if (required) throw GradleException(msg)
      logger.warn("WARN: $msg")
      return@doLast
    }
    for (abi in abis) {
      if (File(jniDir, "$abi/libproot.so").exists()) continue
      logger.lifecycle("Membangun PRoot native untuk $abi ...")
      val pb = ProcessBuilder("bash", script.path, abi)
        .directory(repoRoot)
        .inheritIO()
      pb.environment()["ANDROID_NDK_HOME"] = ndk
      val code = pb.start().waitFor()
      if (code != 0) {
        val msg = "native-proot/build.sh $abi gagal (exit $code)."
        if (required) throw GradleException(msg) else logger.warn("WARN: $msg")
      }
    }
  }
}
tasks.named("preBuild") { dependsOn(buildNativeProot) }

// ---------------------------------------------------------------------------------------------
// winmobile-daemon (Phase 3): bangun binary Rust ke src/main/jniLibs/<abi>/libwinmobile_daemon.so
// lewat winmobile-daemon/build.sh (rustup + clang dari NDK; tanpa cargo-ndk).
// - Hanya jalan di Linux, bila `cargo` ada, dan NDK ditemukan; selain itu dilewati.
// - Dibangun ulang bila berkas sumber (src/**, Cargo.toml, Cargo.lock, build.sh) lebih baru
//   dari .so hasil sebelumnya.
// - Kegagalan hanya memberi peringatan agar build APK tidak ikut mati; tambahkan
//   -PrequireDaemon=true untuk membuatnya gagal keras.
// Semua nilai dibuat sebagai variabel LOKAL di dalam task agar kompatibel dengan Gradle
// configuration cache.
// ---------------------------------------------------------------------------------------------
val buildWinmobileDaemon = tasks.register("buildWinmobileDaemon") {
  group = "native"
  description = "Bangun libwinmobile_daemon.so (Rust; arm64-v8a, armeabi-v7a) ke jniLibs."

  val crateDir = rootProject.file("winmobile-daemon")
  val script = File(crateDir, "build.sh")
  val abis = listOf("arm64-v8a", "armeabi-v7a")
  val jniDir = layout.projectDirectory.dir("src/main/jniLibs").asFile
  val repoRoot = rootProject.projectDir
  val required = providers.gradleProperty("requireDaemon").orNull == "true"
  val ndkVersion = "27.2.12479018"
  val isLinux = System.getProperty("os.name").contains("Linux", ignoreCase = true)

  fun newestSource(): Long =
    (crateDir.walkTopDown().onEnter { it.name != "target" }.filter { f ->
      f.isFile && (f.extension == "rs" || f.name == "Cargo.toml" || f.name == "Cargo.lock" || f.name == "build.sh")
    }.maxOfOrNull { it.lastModified() } ?: 0L)

  onlyIf {
    script.exists() && isLinux && run {
      val newest = newestSource()
      abis.any {
        val so = File(jniDir, "$it/libwinmobile_daemon.so")
        !so.exists() || so.lastModified() < newest
      }
    }
  }

  doLast {
    val hasCargo = try {
      ProcessBuilder("cargo", "--version").redirectErrorStream(true).start().also { it.inputStream.readBytes() }.waitFor() == 0
    } catch (e: Exception) {
      false
    }
    if (!hasCargo) {
      val msg = "cargo tidak ditemukan; libwinmobile_daemon tidak dibangun."
      if (required) throw GradleException(msg)
      logger.warn("WARN: $msg")
      return@doLast
    }
    val ndk = System.getenv("ANDROID_NDK_HOME")?.takeIf { File(it).isDirectory }
      ?: listOfNotNull(System.getenv("ANDROID_HOME"), System.getenv("ANDROID_SDK_ROOT"))
        .map { File(it, "ndk/$ndkVersion") }
        .firstOrNull { it.isDirectory }
        ?.path
    if (ndk == null) {
      val msg = "NDK $ndkVersion tidak ditemukan; libwinmobile_daemon tidak dibangun."
      if (required) throw GradleException(msg)
      logger.warn("WARN: $msg")
      return@doLast
    }
    val newest = newestSource()
    for (abi in abis) {
      val so = File(jniDir, "$abi/libwinmobile_daemon.so")
      if (so.exists() && so.lastModified() >= newest) continue
      logger.lifecycle("Membangun winmobile-daemon untuk $abi ...")
      val pb = ProcessBuilder("bash", script.path, abi)
        .directory(repoRoot)
        .inheritIO()
      pb.environment()["ANDROID_NDK_HOME"] = ndk
      val code = pb.start().waitFor()
      if (code != 0) {
        val msg = "winmobile-daemon/build.sh $abi gagal (exit $code)."
        if (required) throw GradleException(msg) else logger.warn("WARN: $msg")
      }
    }
  }
}
tasks.named("preBuild") { dependsOn(buildWinmobileDaemon) }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.tukaani.xz)
  // Phase 2: engine emulator terminal Termux (Apache-2.0, via JitPack). Hanya kelas Java
  // TerminalEmulator/TerminalBuffer yang dipakai; renderer & input ditulis sendiri di Compose.
  implementation("com.github.termux.termux-app:terminal-emulator:v0.118.0")
  // Phase 4 (mode elevated): Shizuku yang ditanam di shizuku-embedded/. :api = kelas Shizuku,
  // :provider = ShizukuProvider (penerima binder dari server), :shizuku-adb = klien ADB, pairing
  // Wireless Debugging, dan starter (libshizuku.so).
  implementation(project(":api"))
  implementation(project(":provider"))
  implementation(project(":shizuku-adb"))
  // Server Shizuku dijalankan lewat app_process dengan CLASSPATH = APK aplikasi ini
  // (libshizuku.so --apk=<base.apk>), jadi kelasnya (rikka.shizuku.server.ShizukuService,
  // moe.shizuku.starter.ServiceStarter) HARUS ada di dalam APK. Tidak dipakai langsung dari kode :app,
  // maka cukup runtimeOnly. Tanpa ini server mati seketika dengan ClassNotFoundException.
  runtimeOnly(project(":server"))
  runtimeOnly(project(":starter"))
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
