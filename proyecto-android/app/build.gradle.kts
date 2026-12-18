plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.tuu.semaforo"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.tuu.semaforo"
        // Vulkan 1.1 (requisito del motor 100% GPU) llega a Android en la
        // API 28: con minSdk 26 el stub de libvulkan no exporta
        // vkGetPhysicalDeviceFeatures2 y el enlazado falla (run #28).
        // Android 9 (2018) en adelante.
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0-bunker"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            // FindVulkan exige el componente glslc, disponible desde
            // CMake 3.24; el SDK por defecto trae 3.22.1. La 3.31.6 es
            // la que usa el propio CI de llama.cpp para Android.
            version = "3.31.6"
        }
    }

    buildFeatures {
        compose = true
    }

    composeOptions {
        // Kotlin 1.9.24 requiere Compose Compiler 1.5.14.
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // Bloque 5: Jetpack Compose (solo UI; sin dependencias de red en runtime).
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // CameraX (bloque 3): motor de vision pasiva. Sin permiso INTERNET.
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    // LifecycleOwner para CameraX en la Activity (ComponentActivity)
    implementation("androidx.activity:activity-ktx:1.9.3")
    // Ciclo de vida del servicio para CameraX (bloque 3)
    implementation("androidx.lifecycle:lifecycle-service:2.6.2")
    // Bloque 3.5: Buzon Central cifrado (capa D minima) y visor de camara
    implementation("net.zetetic:sqlcipher-android:4.5.6") // paquete net.zetetic.database.sqlcipher (el artefacto antiguo usaba net.sqlcipher)
    implementation("androidx.sqlite:sqlite:2.4.0")
    implementation("androidx.camera:camera-view:1.3.4")
    // Bloque 3.5, modulo 3.1: clasificador local (sin modelo aun en assets)
    implementation("org.tensorflow:tensorflow-lite:2.14.0")
    // Bloque 4.0: pruebas unitarias del motor de triaje (locales, sin red)
    testImplementation("junit:junit:4.13.2")
    // Solo tests locales: la APK sigue usando el org.json de Android.
    testImplementation("org.json:json:20250517")
    // Bloque 3.5, modulo 3.3: OCR offline (Tesseract nativo; sin red).
    // Bloque 3.5, modulo 3.3: OCR offline (Tesseract nativo; sin red).
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
}
