plugins {
    id("com.android.application") version "8.13.0"
    id("org.jetbrains.kotlin.android") version "2.2.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
}

// Android needs a manifest. It is generated here, so the project holds no XML file.
val manifestFile = layout.buildDirectory.file("AndroidManifest.xml").get().asFile.apply {
    parentFile.mkdirs()
    writeText(
        """
        <manifest xmlns:android="http://schemas.android.com/apk/res/android">
          <application android:label="Kitapchy" android:theme="@android:style/Theme.Material.Light.NoActionBar">
            <activity android:name=".MainActivity" android:exported="true" android:windowSoftInputMode="adjustResize"
              android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboard|keyboardHidden">
              <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
              </intent-filter>
            </activity>
          </application>
        </manifest>
        """.trimIndent()
    )
}

android {
    namespace = "com.partsez.kitapchy"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.partsez.kitapchy"
        minSdk = 28
        targetSdk = 36
        versionCode = 17
        versionName = "1.7"
        ndk { abiFilters += "arm64-v8a" }
    }
    sourceSets.getByName("main") {
        manifest.srcFile(manifestFile)
        java.setSrcDirs(listOf("src"))
        kotlin.setSrcDirs(listOf("src"))
    }
    // Same key as before, so the new APK installs over the old one and books stay.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    lint { checkReleaseBuilds = false }
    packaging { resources.excludes += "META-INF/*.version" }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
}
