plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "uy.adrian.miradio"
    compileSdk = 35

    defaultConfig {
        applicationId = "uy.adrian.miradio"
        minSdk = 26
        targetSdk = 35
        // En GitHub cada compilación sube el número, así el teléfono ve que hay versión nueva.
        // +955000 desde 2026-12-26: la tele tenía pruebas con número 9549xx y así la publicada instala encima,
        // sin desinstalar (se perdían las memorias y la sesión de las cámaras). Igual en compilar.yml
        val corrida = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt() + 955_000
        versionCode = corrida
        versionName = "0.1.$corrida"
        // Túnel con projectM (C++): la tele (Chromecast con Google TV) es de 32 bits; el teléfono, de 64
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
        externalNativeBuild {
            cmake { arguments += listOf("-DANDROID_STL=c++_static") }
        }
    }

    // Versiones fijas: GitHub Actions las baja solas si faltan
    ndkVersion = "27.2.12479018"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.5"
        }
    }

    // Firma fija (guardada como secreto en GitHub) para que las actualizaciones instalen encima
    val clave = System.getenv("FIRMA_ARCHIVO")
    // En GitHub nunca publicar con la clave debug: no instalaría encima de la app de papá
    if (System.getenv("CI") != null && clave == null) error("Falta el secreto FIRMA_B64: no se publica sin la firma propia")
    signingConfigs {
        if (clave != null) {
            create("propia") {
                storeFile = file(clave)
                storePassword = System.getenv("FIRMA_CLAVE")
                keyAlias = "miradio"
                keyPassword = System.getenv("FIRMA_CLAVE")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (clave != null) signingConfigs.getByName("propia") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // NewPipe Extractor usa java.nio de Java moderno: con minSdk < 33 hace falta desugaring
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions { jvmTarget = "17" }
    // La .so del túnel va comprimida en el APK (pesa la mitad para bajar; Android la descomprime al instalar)
    packaging { jniLibs { useLegacyPackaging = true } }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val media3 = "1.5.1"
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-session:$media3")
    // Cámaras del salvapantallas que solo se ven en su página (Antel, Skyline): silenciar el WebView
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("com.google.guava:guava:33.3.1-android")

    // Vivos de YouTube (solo la capa de datos por ahora)
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.4")

    testImplementation("junit:junit:4.13.2")
    // org.json de verdad para los tests en la PC (el de Android es un esqueleto vacío)
    testImplementation("org.json:json:20240303")
}
