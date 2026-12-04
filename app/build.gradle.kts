// Application Android (Compose). Kotlin est intégré à AGP 9 : pas de plugin kotlin-android.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    // Ticket 010 : instantanés JSON de la séance (entrées, détail du calcul).
    alias(libs.plugins.kotlin.serialization)
}

/*
 * Version (ticket 021, docs/deploiement.md « Versions ») : propriétés Gradle `kerozen.versionCode` et
 * `kerozen.versionName` ; valeurs du dépôt dans gradle.properties, surchargées par `-P` (workflow release.yml).
 */
val appVersionCode: Int = providers.gradleProperty("kerozen.versionCode").get().let { raw ->
    val code = raw.trim().toIntOrNull()
    require(code != null && code in 1..2_100_000_000) {
        "kerozen.versionCode doit être un entier entre 1 et 2100000000 (reçu : « $raw »)."
    }
    code
}
val appVersionName: String = providers.gradleProperty("kerozen.versionName").get().trim().also { name ->
    require(Regex("""\d+\.\d+\.\d+(-[0-9A-Za-z.]+)?""").matches(name)) {
        "kerozen.versionName doit suivre MAJEUR.MINEUR.CORRECTIF[-suffixe] (reçu : « $name »)."
    }
}

/*
 * Signature release (ticket 021) : clé d'upload du porteur, JAMAIS dans le dépôt. Chaque valeur est lue dans une
 * variable d'environnement (CI) ou, à défaut, une propriété Gradle (~/.gradle/gradle.properties, hors dépôt).
 * Aucune valeur : release non signée (le build local sans clé continue de marcher). Valeurs partielles : erreur.
 */
fun signingValue(env: String, property: String): Pair<String, String?> = "$env / $property" to
    (providers.environmentVariable(env).orNull ?: providers.gradleProperty(property).orNull)?.takeIf {
        it.isNotBlank()
    }

val signingStoreFile = signingValue("KEROZEN_KEYSTORE_PATH", "kerozen.signing.storeFile")
val signingStorePassword = signingValue("KEROZEN_KEYSTORE_PASSWORD", "kerozen.signing.storePassword")
val signingKeyAlias = signingValue("KEROZEN_KEY_ALIAS", "kerozen.signing.keyAlias")
val signingKeyPassword = signingValue("KEROZEN_KEY_PASSWORD", "kerozen.signing.keyPassword")
val signingValues = listOf(signingStoreFile, signingStorePassword, signingKeyAlias, signingKeyPassword)
val hasReleaseSigning: Boolean = signingValues.all { it.second != null }
require(hasReleaseSigning || signingValues.all { it.second == null }) {
    "Signature release incomplète, valeurs manquantes : " +
        signingValues.filter { it.second == null }.joinToString { it.first } + " (voir docs/deploiement.md)."
}

android {
    // Package du code : reste `app.fuel` (invisible). L'identifiant public est l'applicationId (décision D4).
    namespace = "app.fuel"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        // Décision D4 (porteur, 04/12/2026) : définitif dès la première publication sur le Play Store.
        applicationId = "com.hze.kerozen"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    if (hasReleaseSigning) {
        signingConfigs {
            create("release") {
                storeFile = file(signingStoreFile.second!!)
                storePassword = signingStorePassword.second
                keyAlias = signingKeyAlias.second
                keyPassword = signingKeyPassword.second
            }
        }
    }

    buildTypes {
        // Porteur, 04/12/2026 : le debug (« Kerozen dev », com.hze.kerozen.debug) cohabite avec la version Play sur le
        // téléphone, données séparées. Nom affiché : app/src/debug/res/values/strings.xml.
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            // R8 désactivé : son activation reste un point à trancher (docs/deploiement.md, « Versions »).
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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
