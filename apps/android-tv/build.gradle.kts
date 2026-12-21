import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas") // histórico do esquema, para migrações
}

// Assinatura de release: keystore.properties na raiz de meu-iptv/ (fora do git). Ver docs/release.md.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "app.meuiptv.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.meuiptv.tv"
        minSdk = 24
        targetSdk = 35
        versionName = providers.gradleProperty("APP_VERSION_NAME").get()
        versionCode = providers.gradleProperty("APP_VERSION_CODE").get().toInt()
        buildConfigField("String", "DEV_TEST_PLAYLIST", "\"\"")
        buildConfigField("String", "DEV_TEST_EPG", "\"\"")
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-dev"
            resValue("string", "app_name", "Meu IPTV (dev)")
            // Lista pública de teste: só em debug (CLAUDE.md §12).
            buildConfigField("String", "DEV_TEST_PLAYLIST", "\"https://iptv-org.github.io/iptv/countries/br.m3u\"")
            buildConfigField("String", "DEV_TEST_EPG", "\"https://epgshare01.online/epgshare01/epg_ripper_BR1.xml.gz\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            resValue("string", "app_name", "Meu IPTV")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(project(":packages:core"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.tv.material)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.room.paging)
    ksp(libs.room.compiler)
    implementation(libs.paging.compose)

    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.core) // QR code do envio pela rede
    implementation(libs.jmdns)      // nome meuiptv.local na rede de casa
    // Instala os perfis de compilação que o Compose já traz: a interface roda compilada, não interpretada.
    implementation(libs.profileinstaller)
}
