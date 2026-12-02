// Données locales : Room, DataStore, coffre à secrets, export/import (ticket 008 et suivants).
// Kotlin est intégré à AGP 9 : pas de plugin kotlin-android. Room via KSP ; schéma exporté dans data/schemas/.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "app.fuel.data"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    // Ticket 089 : aides de test partagées avec :app (base Room en mémoire), hors du code livré.
    testFixtures {
        enable = true
    }

    // Schémas exportés lisibles par MigrationTestHelper dans les tests Robolectric.
    sourceSets.getByName("test").assets.srcDir("$projectDir/schemas")
}

room {
    // Schéma versionné dans le dépôt (ADR 002) : base des tests de migration dès la version 2.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    // Règle d'architecture §4 : data → engine.
    // `api` : les entités exposent des types du moteur (ex. `IntensityLevel`).
    api(project(":engine"))

    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    // Ticket 018 : coffre à secrets (Tink AEAD + Android Keystore, ADR 002).
    implementation(libs.tink.android)

    // Ticket 089 : `FuelDatabase.createInMemory` (src/testFixtures) construit la base avec Room.
    testFixturesImplementation(libs.room.runtime)

    // Tests JVM : Robolectric (SQLite Android) + JUnit 4, imposé par Robolectric comme dans :app.
    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.room.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
