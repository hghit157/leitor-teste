// Top-level build file — as versões dos plugins vivem aqui (apply false);
// o módulo :app usa-as sem repetir a versão.
//
// Mesma base do Otaku Life (leitor-manga): Kotlin 2.2.21 + KSP
// 2.2.21-2.0.5, AGP 8.9.2, Gradle 8.14, compileSdk/targetSdk 35,
// minSdk 26. Não subir o Kotlin: o KSP 2.3.0 falhou na resolução no
// Actions e não há KSP para o Kotlin 2.4.
plugins {
    id("com.android.application") version "8.9.2" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    id("com.google.devtools.ksp") version "2.2.21-2.0.5" apply false
}
