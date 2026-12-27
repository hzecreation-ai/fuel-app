package app.fuel.data.backup

import app.fuel.data.db.dao.DatabaseContent
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.PlanTemplateEntity
import app.fuel.data.db.entity.PlanTemplateItemEntity
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.db.waterVenueOf
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakePortion
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Stock
import app.fuel.data.model.Symptom
import app.fuel.data.model.Units
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.engine.multisport.MultisportLeg
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/*
 * Fichier d'export (ticket 017, HIS-5, architecture §5.4) : un seul JSON lisible, versionné.
 *
 * - `format` identifie le fichier ; `formatVersion` est la version de CE format (à incrémenter à toute évolution
 *   incompatible, avec relecture des versions précédentes) ; `schemaVersion` est la version de la base à l'export.
 * - Une version (format ou schéma) plus récente que celle de l'appli est refusée : l'appli ne sait pas ce qu'elle
 *   perdrait.
 * - **Jamais** de secret : ni clé Intervals.icu (coffre), ni identifiant d'athlète, ni localisation.
 * - Les énumérations sont écrites par leur nom ; les colonnes JSON de la séance (entrée moteur, paramètres, étapes) et
 *   les instantanés produit sont **imbriqués** en JSON (lisibles) et réécrits à l'identique à l'import.
 */

/** Identifiant du format, pour reconnaître un fichier de l'appli. */
const val BACKUP_FORMAT_ID: String = "app.fuel.backup"

/**
 * Version courante du format d'export.
 *
 * - 1 (ticket 017) : ressenti `energy` et `digestiveComfort` (1–5, obligatoires).
 * - 2 (ticket 034) : ressenti `effort` (1–5), `form` (1–5), `digestion` (1–4) et `digestiveComfortLegacy` (1–5),
 *   tous facultatifs. Un fichier version 1 reste importable : même correspondance que la migration de la base v6 → v7
 *   (`energy` → `form`, `digestiveComfort` → `digestiveComfortLegacy`, effort et digestion non notés).
 *
 * Ticket 049 (sans changement de version, ajouts facultatifs) : `stock` et `stockAlertThreshold` des produits,
 * `portions` des prises. Un fichier qui ne les a pas s'importe sans stock suivi (et sans décompte des prises).
 *
 * Ticket 081 (sans changement de version, ajout facultatif) : réglage `showPlanProducts` du profil ; absent = désactivé.
 *
 * Ticket 097 (sans changement de version, ajout facultatif) : réglage `trainedGut` du profil ; absent = désactivé.
 *
 * Ticket 126 (sans changement de version, ajout facultatif) : réglage `departureReminderEnabled` du profil ; absent =
 * **actif** (défaut du réglage).
 *
 * Ticket 084-d (sans changement de version, ajouts facultatifs, schéma 9) : `waterVenue`, `waterTempC`, `wetsuit` et
 * `feedSupport` des séances de natation ; absents (fichier plus ancien, séance à terre) = `null`.
 *
 * Ticket 085-f (sans changement de version, ajouts facultatifs, schéma 11, décision du porteur du 09/12/2026) :
 * `format` et `segments` de la séance, `segmentPosition` des produits emportés et des prises. Jamais écrits pour une
 * séance simple : son export reste identique à celui du schéma 9 ; absents (fichier plus ancien) = séance simple.
 */
const val BACKUP_FORMAT_VERSION: Int = 2

/** Taille maximale d'un fichier lu à l'import (20 Mo) : bien au-delà d'années d'historique. */
const val BACKUP_MAX_BYTES: Int = 20 * 1024 * 1024

/** Configuration JSON du fichier : lisible (indenté), valeurs par défaut écrites, champs inconnus tolérés. */
internal val BackupJson: Json = Json {
    prettyPrint = true
    encodeDefaults = true
    ignoreUnknownKeys = true
}

@Serializable
internal data class BackupFile(
    val format: String = BACKUP_FORMAT_ID,
    val formatVersion: Int = BACKUP_FORMAT_VERSION,
    val schemaVersion: Int,
    /** Date de l'export, epoch ms (UTC). */
    val exportedAt: Long,
    val profile: BackupProfile,
    val products: List<BackupProduct> = emptyList(),
    val templates: List<BackupTemplate> = emptyList(),
    val sessions: List<BackupSession> = emptyList()
)

/**
 * Profil et réglages, **sans** l'acceptation de l'avertissement santé (propre à la personne qui utilise ce
 * téléphone) ni l'identifiant d'athlète Intervals.icu (lié à la clé du coffre, jamais exportée).
 */
@Serializable
internal data class BackupProfile(
    val mainSport: Sport? = null,
    val sports: List<Sport> = emptyList(),
    val ftpW: Int? = null,
    val weightKg: Double? = null,
    val sweatProfile: SweatProfile = SweatProfile.MEDIUM,
    val reminderIntervalMin: Int = UserProfile.DEFAULT_REMINDER_INTERVAL_MIN,
    val units: Units = Units.METRIC,
    val hydrationRhythmMin: Int = UserProfile.DEFAULT_HYDRATION_RHYTHM_MIN,
    val sipRemindersEnabled: Boolean = false,
    /** Ticket 081 : produits du ravito sur les séances planifiées ; absent (fichier plus ancien) = désactivé. */
    val showPlanProducts: Boolean = false,
    /** Ticket 097 : intestin entraîné ; absent (fichier plus ancien) = désactivé. */
    val trainedGut: Boolean = false,
    /** Ticket 126 : rappel de départ ; absent (fichier plus ancien) = actif, comme le défaut du réglage. */
    val departureReminderEnabled: Boolean = true
) {
    /** Applique le fichier au profil [current] : seuls avertissement accepté et identifiant d'athlète sont gardés. */
    fun applyTo(current: UserProfile): UserProfile = UserProfile(
        mainSport = mainSport,
        sports = sports.toSet(),
        ftpW = ftpW,
        weightKg = weightKg,
        sweatProfile = sweatProfile,
        reminderIntervalMin = reminderIntervalMin,
        disclaimerAcceptedVersion = current.disclaimerAcceptedVersion,
        intervalsAthleteId = current.intervalsAthleteId,
        units = units,
        hydrationRhythmMin = hydrationRhythmMin,
        sipRemindersEnabled = sipRemindersEnabled,
        showPlanProducts = showPlanProducts,
        trainedGut = trainedGut,
        departureReminderEnabled = departureReminderEnabled
    )

    companion object {
        fun of(profile: UserProfile) = BackupProfile(
            mainSport = profile.mainSport,
            sports = profile.sports.sortedBy { it.ordinal },
            ftpW = profile.ftpW,
            weightKg = profile.weightKg,
            sweatProfile = profile.sweatProfile,
            reminderIntervalMin = profile.reminderIntervalMin,
            units = profile.units,
            hydrationRhythmMin = profile.hydrationRhythmMin,
            sipRemindersEnabled = profile.sipRemindersEnabled,
            showPlanProducts = profile.showPlanProducts,
            trainedGut = profile.trainedGut,
            departureReminderEnabled = profile.departureReminderEnabled
        )
    }
}

/** Produit, y compris les génériques (`builtInKey`) et les produits supprimés logiquement (référencés). */
@Serializable
internal data class BackupProduct(
    val id: Long,
    val name: String,
    val type: ProductType,
    val carbsG: Double,
    val sodiumMg: Double? = null,
    val volumeMl: Double? = null,
    val caffeineMg: Double? = null,
    val fructoseRatio: Double? = null,
    val isFavorite: Boolean = false,
    val isBuiltIn: Boolean = false,
    val builtInKey: String? = null,
    val deletedAt: Long? = null,
    /** Nom de l'icône (ticket 032) ; inconnu ou absent = icône du type. */
    val icon: String? = null,
    /** Nom de l'accent (ticket 032) ; inconnu ou absent = vert. */
    val accent: String? = null,
    /** Stock en unités (ticket 049) ; absent = non suivi. */
    val stock: Double? = null,
    /** Seuil d'alerte « Stock bas » (ticket 049) ; absent = aucun. */
    val stockAlertThreshold: Double? = null
) {
    fun toEntity() = ProductEntity(
        id = id,
        name = name,
        type = type,
        carbsG = carbsG,
        sodiumMg = sodiumMg,
        volumeMl = volumeMl,
        caffeineMg = caffeineMg,
        isFavorite = isFavorite,
        isBuiltIn = isBuiltIn,
        builtInKey = builtInKey,
        deletedAt = deletedAt,
        fructoseRatio = fructoseRatio,
        icon = ProductIcon.fromName(icon),
        accent = ProductAccent.fromName(accent),
        // Décision du porteur (ticket 049) : un stock sur une boisson est ignoré, sans refuser le fichier.
        // Bornés à Stock.MAX comme dans l'éditeur : un fichier retouché à la main reste enregistrable.
        stock = stock.takeIf { Stock.tracks(type) }?.coerceAtMost(Stock.MAX),
        stockAlertThreshold = stockAlertThreshold.takeIf { Stock.tracks(type) }?.coerceAtMost(Stock.MAX)
    )

    companion object {
        fun of(p: ProductEntity) = BackupProduct(
            id = p.id,
            name = p.name,
            type = p.type,
            carbsG = p.carbsG,
            sodiumMg = p.sodiumMg,
            volumeMl = p.volumeMl,
            caffeineMg = p.caffeineMg,
            fructoseRatio = p.fructoseRatio,
            isFavorite = p.isFavorite,
            isBuiltIn = p.isBuiltIn,
            builtInKey = p.builtInKey,
            deletedAt = p.deletedAt,
            icon = p.icon?.name,
            accent = p.accent?.name,
            stock = p.stock,
            stockAlertThreshold = p.stockAlertThreshold
        )
    }
}

@Serializable
internal data class BackupTemplate(
    val id: Long,
    val name: String,
    val sport: Sport,
    val durationMin: Int,
    val createdAt: Long,
    val items: List<BackupTemplateItem> = emptyList()
)

@Serializable
internal data class BackupTemplateItem(val productId: Long, val quantity: Double)

@Serializable
internal data class BackupSession(
    val id: Long,
    val sport: Sport,
    val plannedStartAt: Long,
    val durationMin: Int,
    val distanceKm: Double? = null,
    val elevationGainM: Double? = null,
    val intensityMode: IntensityMode,
    val intensityValue1: Double? = null,
    val intensityValue2: Double? = null,
    val intensityLevel: IntensityLevel? = null,
    val tempC: Double? = null,
    val humidityPct: Double? = null,
    val weatherSource: WeatherSource = WeatherSource.NONE,
    val status: SessionStatus = SessionStatus.DRAFT,
    val startedAt: Long? = null,
    val pausedAt: Long? = null,
    val endedAt: Long? = null,
    val pausedTotalMs: Long = 0,
    val origin: SessionOrigin = SessionOrigin.MANUAL,
    val originExternalId: String? = null,
    val originName: String? = null,
    val intakeIntervalMin: Int? = null,
    val hydrationRhythmMin: Int? = null,
    val sipRemindersEnabled: Boolean? = null,
    /**
     * Natation (ticket 084-d, même format, ajouts facultatifs) : lieu de nage par son nom (inconnu ou absent = `null`,
     * comme l'icône d'un produit), température de l'eau, combinaison et ravitaillement déclaré. Jamais écrits pour une
     * séance à terre (`EncodeDefault.NEVER`) : son export reste identique à celui du schéma 8.
     */
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val waterVenue: String? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val waterTempC: Double? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val wetsuit: Boolean? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val feedSupport: Boolean? = null,
    /**
     * Triathlon (ticket 085-f, même format, ajouts facultatifs) : `MULTISPORT` et ses cinq segments. Jamais écrits pour
     * une séance simple (`EncodeDefault.NEVER`) ; absents (fichier plus ancien) = séance simple sans segment.
     */
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val format: SessionFormat = SessionFormat.SINGLE,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val segments: List<BackupSegment> = emptyList(),
    val engineVersion: Int,
    /** Entrée complète du moteur (colonne `inputsJson`). */
    val inputs: JsonElement,
    /** `EngineParameters` (colonne `paramsJson`). */
    val params: JsonElement,
    /** Étapes du calcul (colonne `calcDetailsJson`). */
    val calcDetails: JsonElement,
    val targetCarbsGph: Double,
    val targetCarbsTotalG: Double,
    val targetWaterMlph: Double,
    val targetSodiumMgph: Double,
    val items: List<BackupSessionItem> = emptyList(),
    val intakes: List<BackupIntake> = emptyList(),
    val feedback: BackupFeedback? = null
)

/** Produit emporté, avec son instantané (qui fait foi pour l'affichage de la séance). */
@Serializable
internal data class BackupSessionItem(
    val id: Long,
    val productId: Long? = null,
    @SerialName("product") val snapshot: JsonElement,
    val quantity: Double,
    /** Segment du triathlon où le produit est emporté (ticket 085-f) ; jamais écrit pour une séance simple. */
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val segmentPosition: Int? = null
)

/**
 * Segment d'un triathlon (ticket 085-f, ADR 014 § 1) : colonnes de `session_segment` sauf les identifiants (l'id est
 * redonné à l'import, la séance est celle qui le contient). Conventions de [SessionSegmentEntity].
 */
@Serializable
internal data class BackupSegment(
    val position: Int,
    val kind: SegmentKind,
    val sport: Sport? = null,
    val durationMin: Int,
    val distanceKm: Double? = null,
    val elevationGainM: Double? = null,
    val intensityMode: IntensityMode? = null,
    val intensityValue1: Double? = null,
    val intensityValue2: Double? = null,
    val intensityLevel: IntensityLevel? = null,
    val startedAt: Long? = null,
    val intakeIntervalMin: Int? = null,
    val hydrationRhythmMin: Int? = null
) {
    fun toEntity(sessionId: Long) = SessionSegmentEntity(
        sessionId = sessionId,
        position = position,
        kind = kind,
        sport = sport,
        durationMin = durationMin,
        distanceKm = distanceKm,
        elevationGainM = elevationGainM,
        intensityMode = intensityMode,
        intensityValue1 = intensityValue1,
        intensityValue2 = intensityValue2,
        intensityLevel = intensityLevel,
        startedAt = startedAt,
        intakeIntervalMin = intakeIntervalMin,
        hydrationRhythmMin = hydrationRhythmMin
    )

    companion object {
        fun of(s: SessionSegmentEntity) = BackupSegment(
            position = s.position,
            kind = s.kind,
            sport = s.sport,
            durationMin = s.durationMin,
            distanceKm = s.distanceKm,
            elevationGainM = s.elevationGainM,
            intensityMode = s.intensityMode,
            intensityValue1 = s.intensityValue1,
            intensityValue2 = s.intensityValue2,
            intensityLevel = s.intensityLevel,
            startedAt = s.startedAt,
            intakeIntervalMin = s.intakeIntervalMin,
            hydrationRhythmMin = s.hydrationRhythmMin
        )
    }
}

@Serializable
internal data class BackupIntake(
    val id: Long,
    val sessionItemId: Long? = null,
    val plannedOffsetSec: Int,
    val kind: IntakeKind,
    val label: String,
    val carbsG: Double,
    val waterMl: Double,
    val sodiumMg: Double,
    val status: IntakeStatus = IntakeStatus.PENDING,
    val firedAtElapsed: Long? = null,
    val firedAtWall: Long? = null,
    val actedAt: Long? = null,
    /** Part de chaque produit dans la prise et ce qui en est retiré du stock (ticket 049) ; absent = aucune. */
    val portions: List<IntakePortion> = emptyList(),
    /** Segment du triathlon de la prise (ticket 085-f) ; jamais écrit pour une séance simple. */
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val segmentPosition: Int? = null
)

/** Ressenti (format 2, ticket 034) : notes absentes = non notées ; voir `FeedbackEntity` pour les échelles. */
@Serializable
internal data class BackupFeedback(
    val effort: Int? = null,
    val form: Int? = null,
    val digestion: Int? = null,
    val digestiveComfortLegacy: Int? = null,
    val symptoms: List<Symptom> = emptyList(),
    val comment: String? = null,
    val createdAt: Long
)

/** Pourquoi un fichier est refusé (aucune donnée n'est alors modifiée). */
enum class BackupError {
    /** Pas un fichier de l'appli, JSON abîmé ou données incohérentes. */
    INVALID,

    /** Créé par une version plus récente de l'appli (format ou schéma). */
    FUTURE_VERSION,

    /** Fichier trop volumineux pour être une sauvegarde de l'appli. */
    TOO_LARGE,

    /** Lecture ou écriture du fichier impossible. */
    IO,

    /** Une séance est en cours : l'import attend qu'elle soit terminée (ses rappels tournent). */
    SESSION_IN_PROGRESS
}

/** Ce que contient un fichier, montré avant de confirmer l'import. */
data class BackupSummary(val exportedAt: Long, val products: Int, val templates: Int, val sessions: Int)

/** Fichier lu et vérifié, prêt à remplacer les données ; obtenu par `DataBackup.check`. */
class ParsedBackup internal constructor(
    internal val profile: BackupProfile,
    internal val content: DatabaseContent,
    val summary: BackupSummary
)

/** Résultat de la lecture d'un fichier. */
sealed interface BackupCheck {
    data class Valid(val backup: ParsedBackup) : BackupCheck

    data class Invalid(val error: BackupError) : BackupCheck
}

/** Conversions base ↔ fichier et vérification d'un fichier (fonctions pures, testées sans Android). */
internal object BackupCodec {
    private const val MS_PER_MINUTE = 60_000L

    fun encode(profile: UserProfile, content: DatabaseContent, schemaVersion: Int, exportedAt: Long): String {
        val itemsBySession = content.sessionItems.groupBy { it.sessionId }
        val intakesBySession = content.intakes.groupBy { it.sessionId }
        val feedbackBySession = content.feedbacks.associateBy { it.sessionId }
        val segmentsBySession = content.segments.groupBy { it.sessionId }
        val itemsByTemplate = content.templateItems.groupBy { it.templateId }
        val file = BackupFile(
            schemaVersion = schemaVersion,
            exportedAt = exportedAt,
            profile = BackupProfile.of(profile),
            products = content.products.map(BackupProduct::of),
            templates = content.templates.map { t ->
                BackupTemplate(
                    id = t.id,
                    name = t.name,
                    sport = t.sport,
                    durationMin = t.durationMin,
                    createdAt = t.createdAt,
                    items = itemsByTemplate[t.id].orEmpty().map { BackupTemplateItem(it.productId, it.quantity) }
                )
            },
            sessions = content.sessions.map { s ->
                s.toBackup(
                    items = itemsBySession[s.id].orEmpty(),
                    intakes = intakesBySession[s.id].orEmpty(),
                    feedback = feedbackBySession[s.id],
                    segments = segmentsBySession[s.id].orEmpty()
                )
            }
        )
        return BackupJson.encodeToString(BackupFile.serializer(), file)
    }

    /**
     * Lit et vérifie [text] sans rien écrire. L'en-tête (format, versions) est lu **avant** le reste, pour qu'un
     * fichier d'une version future soit signalé comme tel et non comme « abîmé ».
     */
    fun decode(text: String, supportedSchemaVersion: Int): BackupCheck {
        val root = try {
            BackupJson.parseToJsonElement(text) as? JsonObject
        } catch (e: SerializationException) {
            null
        } ?: return BackupCheck.Invalid(BackupError.INVALID)
        if ((root["format"] as? JsonPrimitive)?.contentOrNull != BACKUP_FORMAT_ID) {
            return BackupCheck.Invalid(BackupError.INVALID)
        }
        val formatVersion = (root["formatVersion"] as? JsonPrimitive)?.intOrNull
        val schemaVersion = (root["schemaVersion"] as? JsonPrimitive)?.intOrNull
        if (formatVersion == null || schemaVersion == null || formatVersion < 1 || schemaVersion < 1) {
            return BackupCheck.Invalid(BackupError.INVALID)
        }
        if (formatVersion > BACKUP_FORMAT_VERSION || schemaVersion > supportedSchemaVersion) {
            return BackupCheck.Invalid(BackupError.FUTURE_VERSION)
        }
        val file = try {
            BackupJson.decodeFromJsonElement(BackupFile.serializer(), upgradeToCurrentFormat(root, formatVersion))
        } catch (e: IllegalArgumentException) {
            // `SerializationException` (champ manquant, type ou énumération inconnue…) en hérite.
            return BackupCheck.Invalid(BackupError.INVALID)
        }
        val content = toContent(file) ?: return BackupCheck.Invalid(BackupError.INVALID)
        if (!isConsistent(content) || !hasConsistentSegments(content) || !isPlausible(file.profile, content)) {
            return BackupCheck.Invalid(BackupError.INVALID)
        }
        val summary = BackupSummary(
            exportedAt = file.exportedAt,
            products = content.products.count { !it.isBuiltIn && it.deletedAt == null },
            templates = content.templates.size,
            sessions = content.sessions.size
        )
        return BackupCheck.Valid(ParsedBackup(file.profile, content, summary))
    }

    /** Fichier → tables ; `null` si une colonne JSON ou un instantané est illisible. */
    private fun toContent(file: BackupFile): DatabaseContent? {
        val sessions = mutableListOf<SessionEntity>()
        val items = mutableListOf<SessionItemEntity>()
        val intakes = mutableListOf<ScheduledIntakeEntity>()
        val feedbacks = mutableListOf<FeedbackEntity>()
        val segments = mutableListOf<SessionSegmentEntity>()
        for (s in file.sessions) {
            val session = s.toEntity() ?: return null
            val sessionItems = s.items.map { item ->
                val snapshot = item.snapshot.toColumn() ?: return null
                // L'instantané doit rester lisible par la fiche de la séance.
                if (runCatching { ProductSnapshot.fromJson(snapshot) }.isFailure) return null
                SessionItemEntity(item.id, s.id, item.productId, snapshot, item.quantity, item.segmentPosition)
            }
            var sessionIntakes = s.intakes.map { it.toEntity(s.id) }
            val active = session.status == SessionStatus.RUNNING || session.status == SessionStatus.PAUSED
            sessions += if (active) {
                sessionIntakes = sessionIntakes.map { it.missedIfPending() }
                session.interrupted(file.exportedAt)
            } else {
                session
            }
            items += sessionItems
            intakes += sessionIntakes
            s.feedback?.let { feedbacks += it.toEntity(s.id) }
            segments += s.segments.map { it.toEntity(s.id) }
        }
        return DatabaseContent(
            products = file.products.map(BackupProduct::toEntity),
            templates = file.templates.map {
                PlanTemplateEntity(it.id, it.name, it.sport, it.durationMin, it.createdAt)
            },
            templateItems = file.templates.flatMap { t ->
                t.items.map { PlanTemplateItemEntity(t.id, it.productId, it.quantity) }
            },
            sessions = sessions,
            sessionItems = items,
            intakes = intakes,
            feedbacks = feedbacks,
            segments = segments
        )
    }

    /**
     * Triathlons (ticket 085-f, ADR 014 § 1) : une séance simple n'a ni segment ni `segmentPosition` ; une séance
     * `MULTISPORT` a ses cinq segments dans l'ordre fixe ([MultisportLeg] : natation, T1, vélo, T2, course), chacun
     * cohérent ([SessionSegmentEntity.isConsistent]) et du sport de sa position, `session.sport` = sport du vélo ; tout
     * `segmentPosition` de ses produits et prises désigne un segment où l'appli place des prises (vélo ou course,
     * BUG-214 : sur la natation, une prise n'apparaîtrait dans aucun segment des horaires) ; `null` reste accepté.
     */
    private fun hasConsistentSegments(c: DatabaseContent): Boolean {
        val segmentsBySession = c.segments.groupBy { it.sessionId }
        val sessions = c.sessions.associateBy { it.id }
        if (segmentsBySession.keys.any { it !in sessions }) return false
        val legs = MultisportLeg.entries.associateBy { it.position }
        val sessionsOk = c.sessions.all { s ->
            val segments = segmentsBySession[s.id].orEmpty()
            when (s.format) {
                SessionFormat.SINGLE -> segments.isEmpty()

                SessionFormat.MULTISPORT ->
                    s.sport == MultisportLeg.BIKE.sport &&
                        segments.map { it.position }.sorted() == legs.keys.sorted() &&
                        segments.all { seg ->
                            val leg = legs.getValue(seg.position)
                            val expectedKind = if (leg.sport == null) SegmentKind.TRANSITION else SegmentKind.SPORT
                            seg.isConsistent() && seg.kind == expectedKind && seg.sport == leg.sport
                        }
            }
        }
        // Segments où l'appli place des prises : vélo et course (comme les horaires d'un triathlon).
        val fueledPositions = setOf(MultisportLeg.BIKE.position, MultisportLeg.RUN.position)
        fun designatesSportSegment(sessionId: Long, position: Int?): Boolean {
            if (position == null) return true
            if (sessions[sessionId]?.format != SessionFormat.MULTISPORT) return false
            if (position !in fueledPositions) return false
            return segmentsBySession[sessionId].orEmpty()
                .any { it.position == position && it.kind == SegmentKind.SPORT }
        }
        return sessionsOk &&
            c.sessionItems.all { designatesSportSegment(it.sessionId, it.segmentPosition) } &&
            c.intakes.all { designatesSportSegment(it.sessionId, it.segmentPosition) }
    }

    /** Identifiants uniques, références existantes, notes du ressenti dans leurs échelles (ticket 034). */
    private fun isConsistent(c: DatabaseContent): Boolean {
        val productIds = c.products.map { it.id }
        val templateIds = c.templates.map { it.id }
        val sessionIds = c.sessions.map { it.id }
        val itemIds = c.sessionItems.map { it.id }
        val intakeIds = c.intakes.map { it.id }
        val builtInKeys = c.products.mapNotNull { it.builtInKey }
        val allIds = listOf(productIds, templateIds, sessionIds, itemIds, intakeIds)
        if (allIds.any { ids -> ids.any { it <= 0 } || ids.toSet().size != ids.size }) return false
        if (builtInKeys.toSet().size != builtInKeys.size) return false
        val products = productIds.toSet()
        val templateLines = c.templateItems.map { it.templateId to it.productId }
        if (templateLines.toSet().size != templateLines.size) return false
        if (c.templateItems.any { it.productId !in products }) return false
        if (c.sessionItems.any { it.productId != null && it.productId !in products }) return false
        val itemSession = c.sessionItems.associate { it.id to it.sessionId }
        if (c.intakes.any { it.sessionItemId != null && itemSession[it.sessionItemId] != it.sessionId }) return false
        // Ticket 049 : les parts d'une prise désignent des produits du fichier.
        if (c.intakes.any { intake -> Stock.decode(intake.portionsJson).any { it.productId !in products } }) {
            return false
        }
        // Ticket 034 : chaque note dans son échelle. Ticket 099 (BUG-174) : au moins une information (note, symptôme ou
        // note libre) ; un ressenti entièrement vide est incohérent.
        return c.feedbacks.all { it.isWithinScales && it.hasAnyInformation }
    }

    /**
     * Fichier d'un format antérieur → format courant, sur l'arbre JSON avant lecture. Version 1 (ticket 017) : le
     * ressenti `{ energy, digestiveComfort }` devient `{ form, digestiveComfortLegacy }`, comme la migration de la
     * base v6 → v7 (ticket 034). Les clés absentes ou déjà nouvelles sont laissées telles quelles.
     */
    fun upgradeToCurrentFormat(root: JsonObject, formatVersion: Int): JsonObject {
        if (formatVersion >= FEEDBACK_SCALES_FORMAT) return root
        val sessions = root["sessions"] as? JsonArray ?: return root
        val upgraded = sessions.map { session ->
            val obj = session as? JsonObject ?: return@map session
            val feedback = obj["feedback"] as? JsonObject ?: return@map session
            val renamed = feedback.mapKeys { (key, _) -> LEGACY_FEEDBACK_KEYS[key] ?: key }
            JsonObject(obj + ("feedback" to JsonObject(renamed)))
        }
        return JsonObject(root + ("sessions" to JsonArray(upgraded)))
    }

    /** Première version du format avec les échelles du ticket 034. */
    private const val FEEDBACK_SCALES_FORMAT = 2

    /** Clés du ressenti au format 1 → clés actuelles (même valeur). */
    private val LEGACY_FEEDBACK_KEYS = mapOf("energy" to "form", "digestiveComfort" to "digestiveComfortLegacy")

    /** Bornes de l'écran Profil (PRO-1 CA2, `ProfileLimits`), issues des garde-fous du moteur. */
    private val FTP_RANGE: IntRange = EngineParameters.DEFAULT.cycling.let {
        ceil(it.minFtpWatts).toInt()..floor(it.maxFtpWatts).toInt()
    }
    private val WEIGHT_RANGE: ClosedFloatingPointRange<Double> =
        EngineParameters.DEFAULT.hydration.let { it.minBodyMassKg..it.maxBodyMassKg }

    private fun Double?.isNonNegative() = this == null || this >= 0.0

    /**
     * BUG-040 : valeurs impossibles à saisir dans l'appli (négatives, durée nulle, profil hors bornes, générique sans
     * clé), qui fausseraient totaux, historique ou calculs une fois écrites en base. Un export de l'appli n'en contient
     * jamais : le fichier est refusé comme abîmé.
     */
    private fun isPlausible(profile: BackupProfile, c: DatabaseContent): Boolean {
        val profileOk = (profile.ftpW == null || profile.ftpW in FTP_RANGE) &&
            (profile.weightKg == null || profile.weightKg in WEIGHT_RANGE)
        val productsOk = c.products.all {
            it.carbsG >= 0.0 && it.sodiumMg.isNonNegative() && it.volumeMl.isNonNegative() &&
                it.caffeineMg.isNonNegative() && it.fructoseRatio.isNonNegative() &&
                (!it.isBuiltIn || it.builtInKey != null) &&
                // Ticket 049 : stock et seuil jamais négatifs ; un générique n'a pas de stock.
                it.stock.isNonNegative() && it.stockAlertThreshold.isNonNegative() &&
                (!it.isBuiltIn || (it.stock == null && it.stockAlertThreshold == null))
        }
        val templatesOk = c.templates.all { it.durationMin > 0 } && c.templateItems.all { it.quantity >= 0.0 }
        val sessionsOk = c.sessions.all {
            it.durationMin > 0 && it.pausedTotalMs >= 0 && it.distanceKm.isNonNegative() &&
                it.elevationGainM.isNonNegative() && it.targetCarbsGph >= 0.0 && it.targetCarbsTotalG >= 0.0 &&
                it.targetWaterMlph >= 0.0 && it.targetSodiumMgph >= 0.0 && it.hasPlausibleWater()
        }
        val itemsOk = c.sessionItems.all { it.quantity >= 0.0 }
        // Ticket 085-f : durées des transitions ≥ 0 (0 accepté par le moteur), des segments sportifs > 0.
        val segmentsOk = c.segments.all {
            it.durationMin >= (if (it.kind == SegmentKind.TRANSITION) 0 else 1) &&
                it.distanceKm.isNonNegative() && it.elevationGainM.isNonNegative() &&
                (it.intakeIntervalMin ?: 1) > 0 && (it.hydrationRhythmMin ?: 1) > 0
        }
        val intakesOk = c.intakes.all {
            it.plannedOffsetSec >= 0 && it.carbsG >= 0.0 && it.waterMl >= 0.0 && it.sodiumMg >= 0.0 &&
                Stock.decode(it.portionsJson).all { p ->
                    p.quantity >= 0.0 && p.deducted.isNonNegative() && (p.deducted ?: 0.0) <= p.quantity
                }
        }
        return profileOk && productsOk && templatesOk && sessionsOk && itemsOk && segmentsOk && intakesOk
    }

    /**
     * Colonnes d'eau (ticket 084-d) cohérentes avec le sport, comme la saisie que le moteur accepte (décision D2) :
     * aucune pour un sport à terre ; lieu proposé par le sport ; ravitaillement refusé seulement pour un lieu **connu** qui
     * ne le permet pas (piscine) : un lieu inconnu (toléré en `null`) ou absent garde son ravitaillement (BUG-203).
     */
    private fun SessionEntity.hasPlausibleWater(): Boolean = if (sport.waterVenues.isEmpty()) {
        waterVenue == null && waterTempC == null && wetsuit == null && feedSupport == null
    } else {
        (waterVenue == null || waterVenue in sport.waterVenues) &&
            (feedSupport != true || waterVenue == null || waterVenue.feedSupportPossible)
    }

    /**
     * Séance en cours ou en pause dans le fichier : jamais reprise comme active ici (pas d'alarmes, heures sans
     * signification sur ce téléphone, comme une séance restaurée par la sauvegarde Android, ticket 015). Elle devient
     * « Interrompue », terminée à sa dernière heure connue : début de la pause en cours, sinon fin prévue décalée des
     * pauses terminées, bornée à l'heure de l'export (la séance ne peut pas avoir duré au-delà).
     */
    private fun SessionEntity.interrupted(exportedAt: Long): SessionEntity {
        val start = startedAt ?: plannedStartAt
        val plannedEnd = start + durationMin * MS_PER_MINUTE + pausedTotalMs
        return copy(
            status = SessionStatus.ABANDONED,
            endedAt = endedAt ?: pausedAt ?: plannedEnd.coerceAtMost(exportedAt).coerceAtLeast(start),
            pausedAt = null
        )
    }

    private fun ScheduledIntakeEntity.missedIfPending(): ScheduledIntakeEntity =
        if (status == IntakeStatus.PENDING || status == IntakeStatus.FIRED) copy(status = IntakeStatus.MISSED) else this

    private fun SessionEntity.toBackup(
        items: List<SessionItemEntity>,
        intakes: List<ScheduledIntakeEntity>,
        feedback: FeedbackEntity?,
        segments: List<SessionSegmentEntity>
    ) = BackupSession(
        id = id,
        sport = sport,
        plannedStartAt = plannedStartAt,
        durationMin = durationMin,
        distanceKm = distanceKm,
        elevationGainM = elevationGainM,
        intensityMode = intensityMode,
        intensityValue1 = intensityValue1,
        intensityValue2 = intensityValue2,
        intensityLevel = intensityLevel,
        tempC = tempC,
        humidityPct = humidityPct,
        weatherSource = weatherSource,
        status = status,
        startedAt = startedAt,
        pausedAt = pausedAt,
        endedAt = endedAt,
        pausedTotalMs = pausedTotalMs,
        origin = origin,
        originExternalId = originExternalId,
        originName = originName,
        intakeIntervalMin = intakeIntervalMin,
        hydrationRhythmMin = hydrationRhythmMin,
        sipRemindersEnabled = sipRemindersEnabled,
        waterVenue = waterVenue?.name,
        waterTempC = waterTempC,
        wetsuit = wetsuit,
        feedSupport = feedSupport,
        format = format,
        segments = segments.sortedBy { it.position }.map(BackupSegment::of),
        engineVersion = engineVersion,
        inputs = embed(inputsJson),
        params = embed(paramsJson),
        calcDetails = embed(calcDetailsJson),
        targetCarbsGph = targetCarbsGph,
        targetCarbsTotalG = targetCarbsTotalG,
        targetWaterMlph = targetWaterMlph,
        targetSodiumMgph = targetSodiumMgph,
        items = items.sortedBy { it.id }.map {
            BackupSessionItem(it.id, it.productId, embed(it.productSnapshotJson), it.quantity, it.segmentPosition)
        },
        intakes = intakes.sortedBy { it.id }.map { it.toBackup() },
        feedback = feedback?.let {
            BackupFeedback(
                effort = it.effort,
                form = it.form,
                digestion = it.digestion,
                digestiveComfortLegacy = it.digestiveComfortLegacy,
                symptoms = it.symptoms.sortedBy { symptom -> symptom.ordinal },
                comment = it.comment,
                createdAt = it.createdAt
            )
        }
    )

    private fun BackupSession.toEntity(): SessionEntity? = SessionEntity(
        id = id,
        sport = sport,
        plannedStartAt = plannedStartAt,
        durationMin = durationMin,
        distanceKm = distanceKm,
        elevationGainM = elevationGainM,
        intensityMode = intensityMode,
        intensityValue1 = intensityValue1,
        intensityValue2 = intensityValue2,
        intensityLevel = intensityLevel,
        tempC = tempC,
        humidityPct = humidityPct,
        weatherSource = weatherSource,
        status = status,
        startedAt = startedAt,
        pausedAt = pausedAt,
        endedAt = endedAt,
        pausedTotalMs = pausedTotalMs,
        origin = origin,
        originExternalId = originExternalId,
        originName = originName,
        inputsJson = inputs.toColumn() ?: return null,
        engineVersion = engineVersion,
        paramsJson = params.toColumn() ?: return null,
        targetCarbsGph = targetCarbsGph,
        targetCarbsTotalG = targetCarbsTotalG,
        targetWaterMlph = targetWaterMlph,
        targetSodiumMgph = targetSodiumMgph,
        calcDetailsJson = calcDetails.toColumn() ?: return null,
        intakeIntervalMin = intakeIntervalMin,
        hydrationRhythmMin = hydrationRhythmMin,
        sipRemindersEnabled = sipRemindersEnabled,
        waterVenue = waterVenueOf(waterVenue),
        waterTempC = waterTempC,
        wetsuit = wetsuit,
        feedSupport = feedSupport,
        format = format
    )

    private fun ScheduledIntakeEntity.toBackup() = BackupIntake(
        id = id,
        sessionItemId = sessionItemId,
        plannedOffsetSec = plannedOffsetSec,
        kind = kind,
        label = label,
        carbsG = carbsG,
        waterMl = waterMl,
        sodiumMg = sodiumMg,
        status = status,
        firedAtElapsed = firedAtElapsed,
        firedAtWall = firedAtWall,
        actedAt = actedAt,
        portions = Stock.decode(portionsJson),
        segmentPosition = segmentPosition
    )

    private fun BackupIntake.toEntity(sessionId: Long) = ScheduledIntakeEntity(
        id = id,
        sessionId = sessionId,
        sessionItemId = sessionItemId,
        plannedOffsetSec = plannedOffsetSec,
        kind = kind,
        label = label,
        carbsG = carbsG,
        waterMl = waterMl,
        sodiumMg = sodiumMg,
        status = status,
        firedAtElapsed = firedAtElapsed,
        firedAtWall = firedAtWall,
        actedAt = actedAt,
        // Seule une prise « Pris » a quelque chose de retiré du stock (fichier modifié à la main sinon).
        portionsJson = Stock.encode(
            if (status == IntakeStatus.TAKEN) portions else portions.map { it.copy(deducted = null) }
        ),
        segmentPosition = segmentPosition
    )

    private fun BackupFeedback.toEntity(sessionId: Long) = FeedbackEntity(
        sessionId = sessionId,
        effort = effort,
        form = form,
        digestion = digestion,
        digestiveComfortLegacy = digestiveComfortLegacy,
        symptoms = symptoms.toSet(),
        comment = comment,
        createdAt = createdAt
    )

    /**
     * Colonne JSON → élément imbriqué (lisible). Seuls objets et tableaux sont imbriqués ; toute autre valeur (texte
     * non JSON, très improbable) est gardée telle quelle comme chaîne, pour être réécrite à l'identique.
     */
    fun embed(column: String): JsonElement {
        val parsed = runCatching { BackupJson.parseToJsonElement(column) }.getOrNull()
        return if (parsed is JsonObject || parsed is JsonArray) parsed else JsonPrimitive(column)
    }

    /** Inverse de [embed] : JSON compact identique à celui écrit par `PersistenceJson` ; `null` si inattendu. */
    fun JsonElement.toColumn(): String? = when (this) {
        is JsonObject, is JsonArray -> toString()
        is JsonPrimitive -> if (isString) content else null
    }
}
