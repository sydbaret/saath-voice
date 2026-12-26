plugins {
  id("com.android.application") version "9.0.1"
}

android {
  namespace = "in.saath.voice"
  compileSdk = 34

  defaultConfig {
    applicationId = "in.saath.voice"
    minSdk = 29
    targetSdk = 34
    versionCode = 1
    versionName = "1.0"
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
}

dependencies {
  implementation("com.google.code.gson:gson:2.10.1")
  implementation("androidx.core:core-ktx:1.12.0")
  implementation("androidx.appcompat:appcompat:1.6.1")
  implementation("androidx.lifecycle:lifecycle-runtime:2.6.2")
  implementation("androidx.activity:activity:1.8.2")
  testImplementation("androidx.test:core:1.6.1")
  testImplementation("junit:junit:4.13.2")
  testImplementation("org.mockito:mockito-core:5.11.0")
  testImplementation("org.mockito:mockito-inline:5.2.0")
  testImplementation("org.robolectric:robolectric:4.11.1")
  androidTestImplementation("androidx.test.ext:junit:1.1.5")
  androidTestImplementation("androidx.test:core:1.6.1")
  androidTestImplementation("androidx.test:runner:1.6.1")
  androidTestImplementation("org.mockito:mockito-core:5.11.0")
}
