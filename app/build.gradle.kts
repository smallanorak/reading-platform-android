import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.reading.platform.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.reading.platform.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 16
        versionName = "1.7.7"

        // 线上服务地址；用 -PapiBase=... 可在打包时覆盖
        val apiBase = (project.findProperty("apiBase") as String?)
            ?: "https://www.nohub.site/reading/api"
        buildConfigField("String", "API_BASE", "\"$apiBase\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            // 签名信息不写进仓库：优先读 local.properties（本地开发），其次读环境变量（CI）
            val props = Properties().apply {
                val f = rootProject.file("local.properties")
                if (f.exists()) f.inputStream().use { load(it) }
            }
            fun conf(key: String, env: String): String? =
                props.getProperty(key) ?: System.getenv(env)
            val storePath = conf("RELEASE_STORE_FILE", "RELEASE_STORE_FILE")
                ?: "keystore/reading-release.jks"
            val store = rootProject.file(storePath)
            val storePwd = conf("RELEASE_STORE_PASSWORD", "RELEASE_STORE_PASSWORD")
            val alias = conf("RELEASE_KEY_ALIAS", "RELEASE_KEY_ALIAS")
            val keyPwd = conf("RELEASE_KEY_PASSWORD", "RELEASE_KEY_PASSWORD")
            if (store.exists() && storePwd != null && alias != null && keyPwd != null) {
                storeFile = store
                storePassword = storePwd
                keyAlias = alias
                keyPassword = keyPwd
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 只有拿到完整签名配置才签名，否则留给 assembleRelease 输出未签名包
            if (signingConfigs.getByName("release").storeFile != null) {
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
        viewBinding = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("androidx.fragment:fragment-ktx:1.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.4")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("io.coil-kt:coil:2.6.0")

    testImplementation("junit:junit:4.13.2")
}




