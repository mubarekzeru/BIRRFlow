import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.File
import java.util.Base64

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.cbemoneytracker.kfxpzm"
    minSdk = 24
    targetSdk = 36
    versionCode = 3
    versionName = "1.1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.systemProperty(
          "robolectric.dependency.repo.url",
          "https://maven-central.storage-download.googleapis.com/maven2"
        )
      }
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
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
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
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

// Ensures clean CI runners (e.g., GitHub Actions) have debug.keystore ready before debug signing
// without requiring manually uploaded keystores/secrets and without altering signingConfigs.
abstract class EnsureDebugKeystoreTask : DefaultTask() {
  @get:org.gradle.api.tasks.Internal
  abstract val keystorePath: Property<String>

  @get:org.gradle.api.tasks.Internal
  abstract val base64Path: Property<String>

  @org.gradle.api.tasks.TaskAction
  fun ensureKeystore() {
    val keystoreFile = File(keystorePath.get())
    if (keystoreFile.exists() && keystoreFile.length() > 0L) {
      return
    }
    val base64File = File(base64Path.get())
    if (base64File.exists() && base64File.length() > 0L) {
      val decoded = Base64.getMimeDecoder().decode(base64File.readBytes())
      keystoreFile.writeBytes(decoded)
      return
    }
    val javaHome = System.getProperty("java.home").orEmpty()
    val keytoolCandidate = File(javaHome, "bin/keytool")
    val keytoolExecutable = if (keytoolCandidate.exists()) keytoolCandidate.absolutePath else "keytool"
    val process = ProcessBuilder(
      keytoolExecutable,
      "-genkeypair",
      "-noprompt",
      "-keystore", keystoreFile.absolutePath,
      "-storepass", "android",
      "-alias", "androiddebugkey",
      "-keypass", "android",
      "-keyalg", "RSA",
      "-keysize", "2048",
      "-validity", "10000",
      "-dname", "CN=Android Debug,O=Android,C=US"
    ).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().readText()
    val exitCode = process.waitFor()
    if (exitCode != 0 || !keystoreFile.exists()) {
      throw org.gradle.api.GradleException(
        "Failed to generate debug.keystore automatically (exit $exitCode): $output"
      )
    }
  }
}

val ensureDebugKeystore by tasks.registering(EnsureDebugKeystoreTask::class) {
  group = "verification"
  description = "Ensures root debug.keystore exists for debug builds on clean CI runners."
  keystorePath.set(rootProject.file("debug.keystore").absolutePath)
  base64Path.set(rootProject.file("debug.keystore.base64").absolutePath)
}

tasks.matching {
  it.name == "validateSigningDebug" ||
    it.name == "writeDebugSigningConfigVersions" ||
    it.name == "packageDebug"
}.configureEach {
  dependsOn(ensureDebugKeystore)
}

// Produces a clearly named standalone APK copy (e.g. dist/BirrFlow-v1.1.0.apk),
// ensures 4-byte/16 KB zipalignment, and signs with APK Signature Scheme v2 + v3
// using the existing debugConfig keystore without modifying signingConfigs, buildTypes,
// or Android's default output path (app/build/outputs/apk/debug/app-debug.apk).
abstract class ExportNamedApkTask : DefaultTask() {
  @get:org.gradle.api.tasks.InputFile
  @get:org.gradle.api.tasks.PathSensitive(org.gradle.api.tasks.PathSensitivity.RELATIVE)
  abstract val sourceApk: RegularFileProperty

  @get:org.gradle.api.tasks.InputFile
  @get:org.gradle.api.tasks.PathSensitive(org.gradle.api.tasks.PathSensitivity.NONE)
  abstract val keystoreFile: RegularFileProperty

  @get:org.gradle.api.tasks.Input
  abstract val keyAlias: Property<String>

  @get:org.gradle.api.tasks.Internal
  abstract val storePassword: Property<String>

  @get:org.gradle.api.tasks.Internal
  abstract val keyPassword: Property<String>

  @get:org.gradle.api.tasks.Internal
  abstract val sdkDir: DirectoryProperty

  @get:org.gradle.api.tasks.OutputFile
  abstract val targetApk: RegularFileProperty

  private fun findBuildTool(name: String): File {
    val buildToolsDir = File(sdkDir.get().asFile, "build-tools")
    if (!buildToolsDir.isDirectory) {
      throw org.gradle.api.GradleException("Android SDK build-tools directory not found: ${buildToolsDir.absolutePath}")
    }
    val tool = buildToolsDir.listFiles()
      ?.filter { it.isDirectory }
      ?.sortedBy { dir ->
        dir.name.split(".", "-").mapNotNull { it.toIntOrNull() }
          .let { parts -> parts.getOrElse(0) { 0 } * 1_000_000 + parts.getOrElse(1) { 0 } * 1_000 + parts.getOrElse(2) { 0 } }
      }
      ?.map { File(it, name) }
      ?.lastOrNull { it.isFile && it.canExecute() }
    return tool ?: throw org.gradle.api.GradleException("Required Android build-tool '$name' not found under ${buildToolsDir.absolutePath}")
  }

  private fun runTool(command: List<String>, extraEnv: Map<String, String> = emptyMap()): Pair<Int, String> {
    val pb = ProcessBuilder(command).redirectErrorStream(true)
    if (extraEnv.isNotEmpty()) {
      pb.environment().putAll(extraEnv)
    }
    val proc = pb.start()
    val output = proc.inputStream.bufferedReader().readText()
    return proc.waitFor() to output
  }

  @org.gradle.api.tasks.TaskAction
  fun exportApk() {
    val src = sourceApk.get().asFile
    if (!src.exists() || src.length() == 0L) {
      throw org.gradle.api.GradleException("Source APK missing or empty: ${src.absolutePath}")
    }
    val ks = keystoreFile.get().asFile
    if (!ks.exists() || ks.length() == 0L) {
      throw org.gradle.api.GradleException("Signing keystore missing or empty: ${ks.absolutePath}")
    }

    val zipalign = findBuildTool("zipalign")
    val apksigner = findBuildTool("apksigner")
    val dst = targetApk.get().asFile
    dst.parentFile?.mkdirs()

    val tempAligned = File.createTempFile("birrflow-aligned-", ".apk", dst.parentFile)
    val tempSigned = File.createTempFile("birrflow-signed-", ".apk", dst.parentFile)
    try {
      // Check if source APK is already aligned (16 KB page alignment for Android 15+, falling back to 4-byte).
      val (check16Code, check16Out) = runTool(listOf(zipalign.absolutePath, "-c", "-P", "16", "4", src.absolutePath))
      val apkToSign = when {
        check16Code == 0 -> src
        check16Out.contains("unknown option", ignoreCase = true) || check16Out.contains("invalid option", ignoreCase = true) -> {
          val (check4Code, _) = runTool(listOf(zipalign.absolutePath, "-c", "4", src.absolutePath))
          if (check4Code == 0) {
            src
          } else {
            val (alignCode, alignOut) = runTool(listOf(zipalign.absolutePath, "-f", "-p", "4", src.absolutePath, tempAligned.absolutePath))
            if (alignCode != 0) throw org.gradle.api.GradleException("zipalign (4-byte) failed (exit $alignCode): $alignOut")
            tempAligned
          }
        }
        else -> {
          val (alignCode, alignOut) = runTool(listOf(zipalign.absolutePath, "-f", "-p", "-P", "16", "4", src.absolutePath, tempAligned.absolutePath))
          if (alignCode != 0) throw org.gradle.api.GradleException("zipalign (-P 16 4) failed (exit $alignCode): $alignOut")
          tempAligned
        }
      }

      // Sign exported APK with both APK Signature Scheme v2 and v3 using the exact same keystore.
      val signEnv = mapOf(
        "BIRRFLOW_KS_PASS" to storePassword.get(),
        "BIRRFLOW_KEY_PASS" to keyPassword.get()
      )
      val (signCode, signOut) = runTool(
        listOf(
          apksigner.absolutePath, "sign",
          "--v1-signing-enabled", "false",
          "--v2-signing-enabled", "true",
          "--v3-signing-enabled", "true",
          "--v4-signing-enabled", "false",
          "--ks", ks.absolutePath,
          "--ks-key-alias", keyAlias.get(),
          "--ks-pass", "env:BIRRFLOW_KS_PASS",
          "--key-pass", "env:BIRRFLOW_KEY_PASS",
          "--out", tempSigned.absolutePath,
          apkToSign.absolutePath
        ),
        signEnv
      )
      if (signCode != 0 || !tempSigned.exists() || tempSigned.length() == 0L) {
        throw org.gradle.api.GradleException("apksigner v2/v3 signing failed (exit $signCode): $signOut")
      }

      // Verify v2 + v3 signature immediately before publishing to dist/.
      val (verifyCode, verifyOut) = runTool(listOf(apksigner.absolutePath, "verify", "--verbose", tempSigned.absolutePath))
      if (verifyCode != 0 ||
        !verifyOut.contains("Verified using v2 scheme (APK Signature Scheme v2): true") ||
        !verifyOut.contains("Verified using v3 scheme (APK Signature Scheme v3): true")
      ) {
        throw org.gradle.api.GradleException("Exported APK failed v2/v3 signature verification (exit $verifyCode):\n$verifyOut")
      }

      tempSigned.copyTo(dst, overwrite = true)
      logger.lifecycle("Exported zipaligned v2+v3 signed standalone APK: ${dst.absolutePath} (${dst.length()} bytes)")
    } finally {
      tempAligned.delete()
      tempSigned.delete()
      File("${tempSigned.absolutePath}.idsig").delete()
    }
  }
}

val birrFlowVersionName: String = android.defaultConfig.versionName ?: "1.0.1"
val debugSigningConfig = android.signingConfigs.getByName("debugConfig")
val exportNamedDebugApk by tasks.registering(ExportNamedApkTask::class) {
  group = "distribution"
  description = "Exports a zipaligned, v2+v3 signed debug APK to dist/BirrFlow-v${birrFlowVersionName}.apk without moving the default output."
  dependsOn("assembleDebug", ensureDebugKeystore)
  sourceApk.set(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
  keystoreFile.set(debugSigningConfig.storeFile)
  keyAlias.set(debugSigningConfig.keyAlias ?: "androiddebugkey")
  storePassword.set(debugSigningConfig.storePassword ?: "android")
  keyPassword.set(debugSigningConfig.keyPassword ?: "android")
  sdkDir.set(androidComponents.sdkComponents.sdkDirectory)
  targetApk.set(rootProject.layout.projectDirectory.file("dist/BirrFlow-v${birrFlowVersionName}.apk"))
}


