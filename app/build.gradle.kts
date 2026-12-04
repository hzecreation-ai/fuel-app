import com.android.build.api.artifact.SingleArtifact
import java.util.Properties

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

/*
 * Connexion Intervals.icu par OAuth (ticket 054, ADR 008 § 7). Le client_id n'est pas un secret mais n'est PAS commité :
 * propriété `intervals.clientId` de local.properties (ignoré par Git), sinon variable d'environnement
 * INTERVALS_CLIENT_ID (secret GitHub Actions du build de publication). Jamais de client_secret, nulle part.
 * Plan B : `intervals.disabled=true` (local.properties ou -P) masque Intervals.icu dans l'appli.
 */
val localProperties = Properties().apply {
    providers.fileContents(rootProject.layout.projectDirectory.file("local.properties")).asText.orNull
        ?.let { load(it.reader()) }
}
val intervalsClientId: String = (
    localProperties.getProperty("intervals.clientId")
        ?: providers.environmentVariable("INTERVALS_CLIENT_ID").orNull
    )?.trim().orEmpty()
require(intervalsClientId.isEmpty() || Regex("[A-Za-z0-9._~-]{1,128}").matches(intervalsClientId)) {
    "intervals.clientId / INTERVALS_CLIENT_ID : caractères non permis (lettres, chiffres, . _ ~ - ; 128 au plus)."
}
val intervalsDisabled: Boolean = (
    localProperties.getProperty("intervals.disabled")
        ?: providers.gradleProperty("intervals.disabled").orNull
    )?.trim() == "true"

/*
 * Build release sans client_id : échec explicite (ADR 008 § 7), sauf plan B volontaire. Branché sur l'empaquetage
 * (APK et AAB) seulement : compilation, lint et tests unitaires release restent possibles sans identifiant (CI).
 */
val checkIntervalsRelease = tasks.register("checkIntervalsReleaseConfig") {
    val missing = intervalsClientId.isEmpty() && !intervalsDisabled
    doLast {
        if (missing) {
            throw GradleException(
                "Build release sans identifiant client Intervals.icu : renseigner intervals.clientId dans " +
                    "local.properties ou la variable INTERVALS_CLIENT_ID (ticket 054, ADR 008 § 7), ou passer " +
                    "volontairement -Pintervals.disabled=true (plan B : Intervals.icu masqué dans l'appli)."
            )
        }
    }
}
tasks.matching { it.name == "packageRelease" || it.name == "packageReleaseBundle" }.configureEach {
    dependsOn(checkIntervalsRelease)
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
        // Ticket 054 (ADR 008 § 7) : identifiant client Intervals.icu (vide = connexion non configurée) et plan B.
        // L'adresse de retour est `${applicationId}:/oauth/intervals` (BuildConfig.APPLICATION_ID, manifeste).
        buildConfigField("String", "INTERVALS_CLIENT_ID", "\"$intervalsClientId\"")
        buildConfigField("boolean", "INTERVALS_ENABLED", (!intervalsDisabled).toString())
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
            // Ticket 054 (ADR 008 § 5) : saisie de la clé API Intervals.icu gardée en debug seulement.
            buildConfigField("boolean", "INTERVALS_API_KEY_ENTRY", "true")
        }
        release {
            buildConfigField("boolean", "INTERVALS_API_KEY_ENTRY", "false")
            // Ticket 103 (porteur, 04/12/2026) : R8 réduit, optimise et renomme le code ; ressources inutilisées
            // retirées. Règles : proguard-rules.pro et consumer-rules.pro des modules. mapping.txt
            // (build/outputs/mapping/release/) sert à relire les plantages du Play Store : jamais commité.
            isMinifyEnabled = true
            isShrinkResources = true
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
        unitTests.all {
            it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
            // Ticket 103 : RouteEnumKeepRulesTest lit proguard-rules.pro ; sans cette entrée, Gradle (cache de build
            // compris, en CI) réutiliserait un résultat vert après le retrait d'une règle.
            it.inputs.file("proguard-rules.pro").withPropertyName("proguardRules")
                .withPathSensitivity(PathSensitivity.RELATIVE)
        }
    }
}

/*
 * BUG-195 (garde-fou du CA4 du ticket 103, ADR 008 § 5) : la saisie de la clé API Intervals.icu est réservée au
 * debug. Après R8, la release échoue si mapping.txt contient le moindre cadre de code de cette saisie, même inliné
 * dans une autre méthode (ce que `-checkdiscard` ne voit pas). Branché sur l'empaquetage APK et AAB :
 * `assembleRelease` (CI) et `bundleRelease` (release.yml) le lancent. Détail : docs/deploiement.md, section « R8 ».
 */
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val variantName = variant.name.replaceFirstChar { it.uppercase() }
        val check = tasks.register<CheckApiKeyEntryAbsentTask>("check${variantName}ApiKeyEntryAbsent") {
            mappingFile.set(variant.artifacts.get(SingleArtifact.OBFUSCATION_MAPPING_FILE))
            // Propriétaire (nom complet d'origine) et méthode : la méthode, ses lambdas (`nom$…`) et ses classes
            // internes (`Propriétaire$nom$…`) sont visées. À compléter si la saisie de clé gagne du code dédié.
            forbidden.set(
                listOf(
                    "app.fuel.feature.settings.IntervalsSettingsKt#DevKeySection",
                    "app.fuel.feature.settings.IntervalsSettingsViewModel#saveAndTest"
                )
            )
            // Contre le faux vert après un renommage : chaque méthode visée doit encore être déclarée dans le code.
            sources.from(fileTree("src/main/kotlin") { include("**/*.kt") })
            report.set(layout.buildDirectory.file("reports/apiKeyEntry/${variant.name}.txt"))
        }
        tasks.matching { it.name == "package$variantName" || it.name == "package${variantName}Bundle" }
            .configureEach { dependsOn(check) }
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
    // Ticket 054 : Auth Tab / Custom Tab pour la connexion Intervals.icu (jamais de WebView, ADR 008).
    implementation(libs.androidx.browser)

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

/*
 * BUG-195 : échoue si le mapping R8 de la release contient un cadre (méthode gardée ou inlinée, lambda, classe interne)
 * d'une méthode interdite. Format du mapping : en-tête de classe `nom.origine -> obf:` puis membres indentés
 * `[début:fin:]type [Classe.d.origine.]méthode(args)[:lignes] -> obf` (nom qualifié quand le code vient d'une autre
 * classe, cas de l'inlining). La section synthétique `ComposeStackTrace -> $$compose:` (table des clés de groupes Compose,
 * sans code) est ignorée : elle cite les fonctions @Composable même retirées.
 */
@CacheableTask
abstract class CheckApiKeyEntryAbsentTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mappingFile: RegularFileProperty

    @get:Input
    abstract val forbidden: ListProperty<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val targets = forbidden.get().map { it.substringBefore('#') to it.substringAfter('#') }
        // La méthode doit être déclarée chez son propriétaire : `XxxKt` = fichier `paquet/Xxx.kt`, sinon `class Xxx`
        // dans un fichier du paquet. Un fichier ou une classe renommés rendraient sinon le contrôle muet (QA BUG-195).
        val files = sources.files.map { it.invariantSeparatorsPath to it.readText() }
        val undeclared = targets.filterNot { (cls, method) ->
            val dir = "/" + cls.substringBeforeLast('.').replace('.', '/') + "/"
            val simple = cls.substringAfterLast('.')
            val declares = Regex("""\bfun\s+$method\s*\(""")
            files.any { (path, text) ->
                val owned = if (simple.endsWith("Kt")) {
                    path.endsWith(dir + simple.removeSuffix("Kt") + ".kt")
                } else {
                    dir in path && Regex("""\bclass\s+$simple\b""").containsMatchIn(text)
                }
                owned && declares.containsMatchIn(text)
            }
        }
        if (undeclared.isNotEmpty()) {
            throw GradleException(
                "Garde-fou de la clé API (BUG-195) : méthode(s) introuvable(s) chez leur propriétaire dans " +
                    "src/main/kotlin : " + undeclared.joinToString { "${it.first}.${it.second}" } +
                    ". Renommée(s) ou déplacée(s) ? Mettre à jour la liste dans app/build.gradle.kts " +
                    "(checkReleaseApiKeyEntryAbsent)."
            )
        }
        val header = Regex("""^(\S+) -> (\S+):$""")
        val member = Regex("""^\s+(?:\d+:\d+:)?\S+ ([^\s(]+)\(""")
        val hits = mutableListOf<String>()
        var owner = ""
        var composeTable = false
        mappingFile.get().asFile.useLines { lines ->
            lines.forEachIndexed { index, line ->
                if (line.startsWith("#") || line.isBlank()) return@forEachIndexed
                val head = header.matchEntire(line)
                if (head != null) {
                    owner = head.groupValues[1]
                    composeTable = head.groupValues[2] == "\$\$compose"
                    if (!composeTable && targets.any { (cls, method) -> owner.startsWith("$cls\$$method\$") }) {
                        hits += "${index + 1}: $line"
                    }
                    return@forEachIndexed
                }
                if (composeTable) return@forEachIndexed
                val name = member.find(line)?.groupValues?.get(1) ?: return@forEachIndexed
                val cls = if ('.' in name) name.substringBeforeLast('.') else owner
                val method = name.substringAfterLast('.')
                if (targets.any { (c, m) -> c == cls && (method == m || method.startsWith("$m\$")) }) {
                    hits += "${index + 1}: ${line.trim()}"
                }
            }
        }
        report.get().asFile.writeText(
            if (hits.isEmpty()) {
                "OK : aucun cadre de ${forbidden.get()} dans ${mappingFile.get().asFile.name}\n"
            } else {
                hits.joinToString("\n", postfix = "\n")
            }
        )
        if (hits.isNotEmpty()) {
            throw GradleException(
                "La saisie de la clé API Intervals.icu est atteignable en release (BUG-195, ADR 008 § 5) : " +
                    "${hits.size} cadre(s) dans le mapping R8, par exemple :\n" + hits.take(5).joinToString("\n") +
                    "\nListe complète : ${report.get().asFile}. " +
                    "BuildConfig.INTERVALS_API_KEY_ENTRY doit rester false en release."
            )
        }
    }
}
