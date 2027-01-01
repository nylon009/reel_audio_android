import java.util.Base64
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

// 优先读取环境变量（用于 CI/GitHub Actions），其次读取 local.properties。
fun signingValue(name: String): String? =
    System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }
        ?: localProperties.getProperty(name)?.trim()?.takeIf { it.isNotEmpty() }

// CI 环境支持直接以 Base64 形式存放 keystore，构建时解码到 build 目录（不会提交到仓库）。
val certificateStoreBase64 = signingValue("CERTIFICATE_STORE_BASE64")
val certificateStoreFile = certificateStoreBase64?.let { encoded ->
    val outFile = rootProject.layout.buildDirectory.file("signing/release.keystore").get().asFile
    outFile.parentFile.mkdirs()
    outFile.writeBytes(Base64.getDecoder().decode(encoded))
    outFile
} ?: signingValue("CERTIFICATE_STORE_FILE")?.let { rootProject.file(it) }
val certificateStorePassword = signingValue("CERTIFICATE_STORE_PASSWORD")
val certificateKeyAlias = signingValue("CERTIFICATE_KEY_ALIAS")
val certificateKeyPassword = signingValue("CERTIFICATE_KEY_PASSWORD")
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
        versionCode = 1000000
        versionName = "1.0.0"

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
