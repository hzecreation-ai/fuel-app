// Clients HTTP Open-Meteo (ticket 011) et Intervals.icu (ticket 018) : Ktor (moteur OkHttp) + kotlinx.serialization.
// Kotlin est intégré à AGP 9 : pas de plugin kotlin-android.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.fuel.network"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    }
}

dependencies {
    // Règle d'architecture §4 : network → engine seulement (ticket 083 : plus de dépendance à `:data`, le sport est
    // dans le moteur et les identifiants Intervals.icu sont passés en paramètres).
    implementation(project(":engine"))

    // `api` : les fabriques exposent HttpClient / HttpClientEngine (injection d'un MockEngine dans les tests).
    api(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    // OkHttp 5.5 (tiré par Ktor 3.6) exige compileSdk 37 : version forcée, cf. catalogue.
    implementation(libs.okhttp) {
        version { strictly(libs.versions.okhttp.get()) }
    }
    implementation(libs.kotlinx.serialization.json)

    // Tests JVM : JUnit 4 comme :data et :app ; MockEngine + réponses Open-Meteo réelles enregistrées (fixtures).
    testImplementation(libs.junit4)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
}
