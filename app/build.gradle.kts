plugins {
    id("com.android.application")
}

val buildNumber = System.getenv("BUILD_NUMBER")?.toIntOrNull() ?: 1
val buildName = System.getenv("BUILD_NAME") ?: "0.1.$buildNumber"

// An HTTPS origin for the off-Play debug checkout; absent builds cannot take payments.
val giftOrigin = System.getenv("SEVENDAYS_GIFT_ORIGIN").orEmpty()
require(giftOrigin.isEmpty() || Regex("https://[A-Za-z0-9.-]+(?::[0-9]{1,5})?").matches(giftOrigin)) {
    "SEVENDAYS_GIFT_ORIGIN must be an HTTPS origin without a path"
}

android {
    buildFeatures { buildConfig = true }
    namespace = "com.prankdom.sevendays"
    compileSdk = 36

    signingConfigs {
        create("dev") {
            storeFile = file("sevendays-debug.keystore")
            storePassword = "sevendays"
            keyAlias = "sevendaysdebug"
            keyPassword = "sevendays"
        }
    }

    defaultConfig {
        applicationId = "com.prankdom.sevendays"
        minSdk = 33
        targetSdk = 36
        versionCode = buildNumber
        versionName = buildName
        buildConfigField("String", "GIFT_ORIGIN", "\"\"")
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("dev")
            buildConfigField("String", "GIFT_ORIGIN", "\"${giftOrigin}\"")
        }
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.17.0")
    debugImplementation("androidx.core:core:1.13.1")
}
