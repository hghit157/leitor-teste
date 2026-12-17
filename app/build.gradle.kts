plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.multifontes.leitor.teste"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.multifontes.leitor.teste"
        minSdk = 26
        targetSdk = 35
        versionCode = 7
        versionName = "1.5.0"
    }

    // 1.4.1: só arm64-v8a — o APK universal da 1.4.0 (~520 MB) não
    // baixa no telemóvel do usuário; o Edge 30 Pro é arm64-v8a.
    // 1.5.0 mantém o split (mesmo motivo).
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = false
        }
    }

    // OpenCV e libmpv trazem o mesmo libc++_shared.so; sem isto o
    // mergeDebugNativeLibs falha com "2 files found with path
    // 'lib/arm64-v8a/libc++_shared.so'" (build #71 da 1.4.0).
    packaging {
        jniLibs {
            pickFirsts += "**/libc++_shared.so"
        }
    }

    // Assinatura FIXA de debug (ver README): a keystore é a mesma do
    // Otaku Life (debug.keystore.b64 no repositório; chave de debug
    // pública, sem identidade real). Sem isto cada build no Actions
    // gerava uma chave nova e a APK não atualizava por cima da anterior.
    // NÃO usar create("debug") — o AGP já cria esse SigningConfig.
    signingConfigs {
        getByName("debug") {
            storeFile = file("../debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    // Rota B (pesquisa em research-libraries.md):
    // Coil 2.7.0 — o Coil 3.6.3 foi REMOVIDO no fix do build #22: os
    // AARs do Coil 3 (e o Compose 1.12.0 que ele puxa) exigem
    // compileSdk 37, e esta base usa 35 (ver STATUS.md). O Coil 2.7.0
    // tem minCompileSdk=1 (verificado no AAR real) e a API do
    // AsyncImage usada nas telas é igual nas duas versões. Sem
    // coil-network-okhttp: o Coil 2 já traz o fetcher OkHttp.
    implementation("io.coil-kt:coil-compose:2.7.0")
    // Telephoto 0.19.0 — zoom/pan no leitor (zoomable + ZoomableAsyncImage
    // p/ Coil 2). A variante coil3 foi removida no mesmo fix do build #22.
    implementation("me.saket.telephoto:zoomable:0.19.0")
    implementation("me.saket.telephoto:zoomable-image-coil:0.19.0")
    // Lottie 6.7.1 — animações (loadings, empty states).
    implementation("com.airbnb.android:lottie-compose:6.7.1")
    // DataStore — preferências/ajustes (substituto do SharedPreferences).
    implementation("androidx.datastore:datastore-preferences:1.1.7")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")

    // Player: Media3 1.6.1 (mesma versão provada no Otaku Life) +
    // libmpv 0.5.1 (dev.jdtech.mpv, Maven Central, min API 26, GPL-3.0
    // — é o que leva o APK universal aos 100–150 MB; o repo é público,
    // por isso a obrigação GPL de oferecer o código fica satisfeita).
    // O libmpv 1.4.0 (midasvo) foi REMOVIDO no fix do build #22: o AAR
    // 1.4.0 (e o 1.3.0, verificado) exige compileSdk 37; o 0.5.1 tem
    // minCompileSdk=1 (verificado no AAR real, 44 MB, 4 ABIs). A API
    // do 0.5.1 é o singleton estático com observers — ver MpvPlayer.kt.
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    implementation("dev.jdtech.mpv:libmpv:0.5.1")

    // 1.4.0 — 9 dependências novas (todas com minCompileSdk=1 no AAR
    // real, verificadas na onda 1; cabem no compileSdk 35):
    // Palette 1.0.0 — cor de destaque da capa (tema pela capa, função 10b).
    implementation("androidx.palette:palette:1.0.0")
    // ML Kit OCR no aparelho (função 1): latim base + japonês, coreano e
    // chinês (os textos de mangá/manhwa usam estes scripts).
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:text-recognition-japanese:16.0.1")
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    // ML Kit Translate no aparelho (função 1): modelos só via Play
    // Services, não dá para embutir no APK.
    implementation("com.google.mlkit:translate:17.0.3")
    // ONNX Runtime Android (função 1): detetor de balões de fala.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    // OpenCV 4.12.0 (função 2): upscaling Lanczos4 + denoise no leitor.
    // ~+110 MB no APK universal — aceite pelo usuário ("pode tacar");
    // sem restrição de ABIs.
    implementation("org.opencv:opencv:4.12.0")
    // NanoHTTPD 2.3.1 (função 9): servidor OPDS local. ATENÇÃO: a
    // 2.3.2 NÃO EXISTE no Maven Central — usar a 2.3.1.
    implementation("org.nanohttpd:nanohttpd:2.3.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

// PENDENTE (onda de downloads — verificar antes de adicionar):
// - Fetch 3.5.3 (com.github.tonyofrancis.Fetch:fetch2, via JitPack):
//   o 3.5.x exige compileSdk 36+; esta base usa 35. Ou sobe-se o
//   compileSdk, ou usa-se uma versão anterior. Não adivinhar a versão.
// - WorkManager (androidx.work:work-runtime-ktx): confirmar a versão
//   estável atual antes de declarar.
