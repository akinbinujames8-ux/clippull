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

val siteUrl = envOrProperty(
    "SITE_URL",
    "siteUrl",
    "https://ideas-enjoy-empirical-executives.trycloudflare.com",
)
val admobAppId = envOrProperty(
    "ADMOB_APP_ID",
    "admobAppId",
    "ca-app-pub-3940256099942544~3347511713",
)
val admobBannerId = envOrProperty(
    "ADMOB_BANNER_ID",
    "admobBannerId",
    "ca-app-pub-3940256099942544/6300978111",
)
val admobAppOpenId = envOrProperty(
    "ADMOB_APP_OPEN_ID",
    "admobAppOpenId",
    "ca-app-pub-3940256099942544/9257395921",
)
val admobInterstitialId = envOrProperty(
    "ADMOB_INTERSTITIAL_ID",
    "admobInterstitialId",
    "ca-app-pub-3940256099942544/1033173712",
)
val admobRewardedId = envOrProperty(
    "ADMOB_REWARDED_ID",
    "admobRewardedId",
    "ca-app-pub-3940256099942544/5224354917",
)

android {
    namespace = "com.clippull.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.clippull.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"

        manifestPlaceholders["admobAppId"] = admobAppId
        buildConfigField("String", "SITE_URL", "\"${escaped(siteUrl)}\"")
        buildConfigField("String", "ADMOB_BANNER_ID", "\"${escaped(admobBannerId)}\"")
        buildConfigField("String", "ADMOB_APP_OPEN_ID", "\"${escaped(admobAppOpenId)}\"")
        buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"${escaped(admobInterstitialId)}\"")
        buildConfigField("String", "ADMOB_REWARDED_ID", "\"${escaped(admobRewardedId)}\"")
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

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation("com.google.android.gms:play-services-ads:23.2.0")
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")
}
