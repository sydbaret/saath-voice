import com.android.build.api.variant.HostTestBuilder

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.ksp)
}
android {
  namespace = "in.saath.voice"
  compileSdk = 36
  buildFeatures { compose = true }
  bundle.language.enableSplit = false
  // A real Android-to-Node fixture is opt-in and never points at the user's bridge.
  if (providers.gradleProperty("bridgeContract").isPresent) {
    sourceSets.getByName("androidTest").java.srcDir("src/bridgeTest/java")
  }
  testOptions { unitTests.isIncludeAndroidResources = true }
  defaultConfig {
    applicationId = "in.saath.voice"
    minSdk = 29
    targetSdk = 36
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    versionCode = 1
    versionName = "1.0"
  }
  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
}
androidComponents {
  // AGP 9 otherwise creates host tests only for the instrumented build type.
  beforeVariants(selector().withBuildType("release")) {
    it.hostTests.getValue(HostTestBuilder.UNIT_TEST_TYPE).enable = true
  }
}
ksp {
  arg("room.schemaLocation", layout.projectDirectory.dir("schemas").asFile.absolutePath)
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.appcompat)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.bundles.compose)
  implementation(libs.koin.android)
  implementation(libs.androidx.lifecycle.process)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.androidx.room.runtime)
  ksp(libs.androidx.room.compiler)
  implementation(libs.bundles.network)

  debugImplementation(libs.androidx.compose.ui.tooling)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  implementation("androidx.compose.animation:animation:1.10.0")
  testImplementation(libs.bundles.unit)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.bundles.instrumentation)
}
