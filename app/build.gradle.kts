import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val localProperties = Properties().apply {
    val localFile = rootProject.file("local.properties")
    if (localFile.exists()) {
        localFile.inputStream().use { load(it) }
    }
}

val certificateStoreFile = localProperties.getProperty("CERTIFICATE_STORE_FILE")
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?.let { rootProject.file(it) }
val certificateStorePassword = localProperties.getProperty("CERTIFICATE_STORE_PASSWORD")
val certificateKeyAlias = localProperties.getProperty("CERTIFICATE_KEY_ALIAS")
val certificateKeyPassword = localProperties.getProperty("CERTIFICATE_KEY_PASSWORD")
val hasCertificate = certificateStoreFile?.exists() == true &&
    !certificateStorePassword.isNullOrBlank() &&
    !certificateKeyAlias.isNullOrBlank() &&
    !certificateKeyPassword.isNullOrBlank()

android {
    namespace = "com.ron.reelaudio"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.ron.reelaudio"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasCertificate) {
            create("certificate") {
                storeFile = certificateStoreFile
                storePassword = certificateStorePassword
                keyAlias = certificateKeyAlias
                keyPassword = certificateKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            if (hasCertificate) {
                signingConfig = signingConfigs.getByName("certificate")
            }
        }
        release {
            if (hasCertificate) {
                signingConfig = signingConfigs.getByName("certificate")
            }
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata)
    implementation(libs.androidx.recyclerview)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.session)
    implementation(libs.androidx.media)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
