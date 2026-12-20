plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

fun envOrProperty(envName: String, propertyName: String, fallback: String): String {
    val fromEnv = System.getenv(envName)
    if (!fromEnv.isNullOrBlank()) return fromEnv
    val fromProperty = project.findProperty(propertyName) as String?
    if (!fromProperty.isNullOrBlank()) return fromProperty
    return fallback
}

fun escaped(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")

val admobAppId = envOrProperty(
    "ADMOB_APP_ID",
    "admobAppId",
    "ca-app-pub-7148599788013254~5520077375",
)
val admobBannerId = envOrProperty(
    "ADMOB_BANNER_ID",
    "admobBannerId",
    "ca-app-pub-7148599788013254/7266430002",
)
val admobAppOpenId = envOrProperty(
    "ADMOB_APP_OPEN_ID",
    "admobAppOpenId",
    "ca-app-pub-7148599788013254/1309882979",
)
val admobInterstitialId = envOrProperty(
    "ADMOB_INTERSTITIAL_ID",
    "admobInterstitialId",
    "ca-app-pub-7148599788013254/7763097333",
)
val admobRewardedId = envOrProperty(
    "ADMOB_REWARDED_ID",
    "admobRewardedId",
    "ca-app-pub-7148599788013254/2814536332",
)
val admobRewardedInterstitialId = envOrProperty(
    "ADMOB_REWARDED_INTERSTITIAL_ID",
    "admobRewardedInterstitialId",
    "ca-app-pub-7148599788013254/5107170522",
)
val admobNativeId = envOrProperty(
    "ADMOB_NATIVE_ID",
    "admobNativeId",
    "ca-app-pub-7148599788013254/7571525645",
)

val keystorePath = System.getenv("KEYSTORE_PATH")?.trim().orEmpty()
val releaseKeystore = keystorePath.takeIf { it.isNotEmpty() }?.let { file(it) }?.takeIf { it.isFile }
val keystorePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
val keyAliasName = System.getenv("KEY_ALIAS") ?: ""
val keyPasswordValue = System.getenv("KEY_PASSWORD") ?: ""

android {
    namespace = "com.clippull.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.clippull.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 14
        versionName = "2.0.1"

        ndk {
            // Native yt-dlp + ffmpeg payloads are ~50 MB per ABI.
            abiFilters += listOf("arm64-v8a")
        }

        manifestPlaceholders["admobAppId"] = admobAppId
        buildConfigField("String", "ADMOB_BANNER_ID", "\"${escaped(admobBannerId)}\"")
        buildConfigField("String", "ADMOB_APP_OPEN_ID", "\"${escaped(admobAppOpenId)}\"")
        buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"${escaped(admobInterstitialId)}\"")
        buildConfigField("String", "ADMOB_REWARDED_ID", "\"${escaped(admobRewardedId)}\"")
        buildConfigField("String", "ADMOB_REWARDED_INTERSTITIAL_ID", "\"${escaped(admobRewardedInterstitialId)}\"")
        buildConfigField("String", "ADMOB_NATIVE_ID", "\"${escaped(admobNativeId)}\"")
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = keystorePassword
                keyAlias = keyAliasName
                keyPassword = keyPasswordValue
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseKeystore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("com.google.android.gms:play-services-ads:23.2.0")
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("com.android.billingclient:billing:7.1.1")
}
