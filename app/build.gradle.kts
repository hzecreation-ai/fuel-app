// Application Android (Compose). Kotlin est intégré à AGP 9 : pas de plugin kotlin-android.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    // Ticket 010 : instantanés JSON de la séance (entrées, détail du calcul).
    alias(libs.plugins.kotlin.serialization)
}

android {
    // Package provisoire (décision D4) : à remplacer quand le nom de l'appli sera choisi.
    namespace = "app.fuel"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "app.fuel"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    }

    buildFeatures {
        compose = true
        // BuildConfig.DEBUG : écran de debug des rappels (ticket 002) visible seulement en debug.
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Tests Robolectric répartis sur plusieurs JVM : moitié des cœurs, plafonnée à 4 (mémoire ; 1 sur un runner 2 cœurs).
        unitTests.all { it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4) }
    }
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":data"))
    implementation(project(":network"))
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    // Tests JVM (Robolectric + Compose UI test, JUnit 4 imposé par Robolectric).
    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    // Ticket 009 : ViewModels (Dispatchers.Main de test) et DataStore en mémoire pour les tests.
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.datastore.preferences)
    // Ticket 010 : base Room en mémoire (FuelDatabase) dans les tests du parcours séance.
    testImplementation(libs.room.runtime)
    // Ticket 089 : `FuelDatabase.createInMemory` vient des testFixtures de :data.
    testImplementation(testFixtures(project(":data")))
    // Ticket 022 : client Intervals.icu réel sur MockEngine dans les tests du ViewModel de l'accueil.
    testImplementation(libs.ktor.client.mock)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)

    // Tests instrumentés (émulateur / appareil).
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
}
