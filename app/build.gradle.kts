plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// GitHub Actions の実行番号を版の番号にする（Releases のタグは v＋versionName）
val buildNumber = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1
val versionOffset = (project.findProperty("versionOffset") as String?)?.toIntOrNull() ?: 0
val versionMajor = (project.findProperty("versionMajor") as String?)?.toIntOrNull() ?: 1
val appVersionName = "$versionMajor.0.$buildNumber"
// build.yml がリリースのタグを作るのに使う
tasks.register("printVersionName") { doLast { println(appVersionName) } }

android {
    namespace = "com.example.slideremote"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.slideremote"
        minSdk = 31
        targetSdk = 35
        versionCode = buildNumber + versionOffset
        versionName = appVersionName
    }

    // 鍵のファイルはリポジトリに入れない（Actions が Secret から作る。控えは ~/keys/slide-remote-release.keystore）
    signingConfigs {
        create("release") {
            storeFile = file("release.keystore")
            storePassword = "slideremote"
            keyAlias = "slideremote"
            keyPassword = "slideremote"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug { signingConfig = signingConfigs.getByName("release") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")

    testImplementation("junit:junit:4.13.2")
}
