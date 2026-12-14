import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

// The release key lives outside the repository, as the dApp Store guide asks: a keystore.properties
// file names the keystore and its passwords. Its default home is ~/.config/wick; -Pwick.keystore=<path> overrides it.
val keys = file(providers.gradleProperty("wick.keystore").orNull ?: "${System.getProperty("user.home")}/.config/wick/keystore.properties")
    .takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }
val apiBase = providers.gradleProperty("wick.apiBase").get()
val siteUrl = providers.gradleProperty("wick.siteUrl").get()

android {
    namespace = "com.wick"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.wick"
        minSdk = 31
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // The API key never ships: the app only knows the address of the Wick server.
        buildConfigField("String", "API_BASE", "\"$apiBase\"")
        buildConfigField("String", "SITE_URL", "\"$siteUrl\"")
        // Lets a wallet with no USDC walk the whole trade flow. On in debug builds only, for the emulator.
        buildConfigField("boolean", "ALLOW_UNFUNDED", "false")
        // Plain http is only allowed when the build points at a local server.
        manifestPlaceholders["cleartext"] = apiBase.startsWith("http://").toString()
    }

    signingConfigs {
        if (keys != null) create("release") {
            storeFile = file(keys.getProperty("storeFile"))
            storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias")
            keyPassword = keys.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "ALLOW_UNFUNDED", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keys != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.multimult)
    implementation(libs.okhttp)
    implementation(libs.seeker.connect)
    implementation(libs.seeker.connect.compose)
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
