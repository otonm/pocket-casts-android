plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "au.com.shiftyjelly.pocketcasts.selfupdate"
    buildFeatures {
        buildConfig = true
    }
    defaultConfig {
        // Repo to check for updates against; overridable per build.
        buildConfigField("String", "GITHUB_UPDATE_OWNER", "\"otonm\"")
        buildConfigField("String", "GITHUB_UPDATE_REPO", "\"pocket-casts-android\"")
        // Upstream repo the fork tracks for new releases (rc tags ship as pre-releases).
        buildConfigField("String", "UPSTREAM_UPDATE_OWNER", "\"Automattic\"")
        buildConfigField("String", "UPSTREAM_UPDATE_REPO", "\"pocket-casts-android\"")
    }
}

dependencies {
    ksp(libs.dagger.hilt.compiler)
    ksp(libs.hilt.compiler)
    ksp(libs.moshi.kotlin.codegen)

    api(libs.dagger.hilt.android)
    api(libs.okhttp)
    implementation(libs.androidx.core.ktx)
    implementation(libs.coroutines.core)
    implementation(libs.moshi)
    implementation(libs.retrofit)
    implementation(libs.retrofit.moshi)
    implementation(libs.timber)
    implementation(projects.modules.services.localization)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okHttp.mockwebserver)
    testImplementation(libs.turbine)
}