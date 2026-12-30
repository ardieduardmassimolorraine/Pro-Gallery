plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.progallery.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.progallery.app"
        minSdk = 28
        targetSdk = 34
        versionCode = 12
        versionName = "12"
        // los teléfonos; para probar en el emulador se añade x86_64 con -PconEmulador
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            if (project.hasProperty("conEmulador")) abiFilters += "x86_64"
        }
    }

    // en GitHub la firma se guarda entre compilaciones para poder actualizar sin desinstalar
    signingConfigs {
        getByName("debug") { System.getenv("FIRMA")?.let { storeFile = file(it) } }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // falla la compilación si se usa algo que no existe en Android 9
    lint { checkOnly += "NewApi"; abortOnError = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
        // las librerías van comprimidas dentro del APK: la descarga pesa bastante menos
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.github.bumptech.glide:glide:4.16.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.media3:media3-exoplayer:1.3.1")
    implementation("androidx.media3:media3-ui:1.3.1")
    implementation("androidx.media3:media3-session:1.3.1")
    // compila por adelantado el código de la app al instalarla: arranca y desliza más suave
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")
    // borrar objetos y quitar el fondo, dentro del teléfono
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.19.2")
}
