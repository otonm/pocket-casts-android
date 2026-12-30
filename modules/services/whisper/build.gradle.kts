plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.pocketcasts.whisper"
    buildFeatures {
        buildConfig = true
    }
    defaultConfig {
        consumerProguardFiles("proguard-rules.pro")
    }
}

dependencies {
    testImplementation(libs.junit)
}
