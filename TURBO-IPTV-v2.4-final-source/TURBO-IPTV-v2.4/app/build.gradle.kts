plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android { namespace = "com.turbo.iptv"; compileSdk = 35
 defaultConfig { applicationId = "com.turbo.iptv"; minSdk = 23; targetSdk = 35; versionCode = 16; versionName = "2.4" }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("androidx.media3:media3-exoplayer:1.5.1"); implementation("androidx.media3:media3-exoplayer-hls:1.5.1"); implementation("androidx.media3:media3-ui:1.5.1") }
