import java.io.FileInputStream
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val keystoreProps = Properties()
val keystorePropsFile = rootProject.file("keystore.properties")
if (keystorePropsFile.isFile) {
  FileInputStream(keystorePropsFile).use { keystoreProps.load(it) }
}

fun signingProp(propKey: String, envKey: String): String =
  (keystoreProps.getProperty(propKey) ?: System.getenv(envKey)).orEmpty().trim()

val releaseStorePath = signingProp("storeFile", "ZJNU_KEYSTORE_PATH")
val releaseStorePassword = signingProp("storePassword", "ZJNU_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingProp("keyAlias", "ZJNU_KEY_ALIAS")
val releaseKeyPassword = signingProp("keyPassword", "ZJNU_KEY_PASSWORD")
val hasReleaseSigning = releaseStorePath.isNotBlank() &&
  releaseStorePassword.isNotBlank() &&
  releaseKeyAlias.isNotBlank() &&
  releaseKeyPassword.isNotBlank() &&
  file(releaseStorePath).isFile

android {
  namespace = "edu.zjnu.campus"
  compileSdk = 36
  defaultConfig {
    applicationId = "edu.zjnu.campus"
    minSdk = 26
    targetSdk = 36
    versionCode = 16
    versionName = "2.0.0"

    val defaultUpdateRepo = (project.findProperty("zjnuUpdateRepo") as String? ?: "").trim()
    val defaultUpdateMirror = (project.findProperty("zjnuUpdateMirror") as String? ?: "").trim()
    buildConfigField("String", "DEFAULT_UPDATE_REPO", "\"$defaultUpdateRepo\"")
    buildConfigField("String", "DEFAULT_UPDATE_MIRROR", "\"$defaultUpdateMirror\"")
  }

  signingConfigs {
    if (hasReleaseSigning) {
      create("release") {
        storeFile = file(releaseStorePath)
        storePassword = releaseStorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (hasReleaseSigning) {
        signingConfig = signingConfigs.getByName("release")
      }
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = true
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(JvmTarget.JVM_17)
  }
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.work.runtime.ktx)

  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons)

  implementation(libs.okhttp)
  implementation(libs.jsoup)
  implementation(libs.kotlinx.serialization.json)

  debugImplementation(libs.androidx.compose.ui.tooling)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}
