package app.fuel.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue

/**
 * Séance (architecture §5.2). Dates en epoch ms (UTC).
 *
 * Intensité selon [intensityMode] : `IF` → [intensityValue1] = IF, [intensityValue2] = VI facultatif ;
 * `POWER_VI` → puissance moyenne (W) et VI ; `RPE` → [intensityValue1] = RPE ; `LEVEL` → [intensityLevel]
 * (stocké par son nom), [intensityValue1] nul.
 *
 * Reproductibilité (PRO-3 CA2, ENF-13) : [inputsJson] (entrée moteur complète), [engineVersion], [paramsJson]
 * (`EngineParameters`), cibles et [calcDetailsJson] (étapes) sont figés à l'enregistrement, pour que la séance
 * soit **recalculable à l'identique** quelle que soit l'évolution du moteur. Sérialiser avec `PersistenceJson`.
 *
 * Pause : [pausedAt] = début de la pause en cours (`null` hors pause) ; [pausedTotalMs] = cumul des pauses
 * terminées.
 *
 * Séance créée depuis Intervals.icu (INT-1) : [origin] = `INTERVALS`, [originExternalId] = id de l'événement,
 * [originName] = son nom. Les séances planifiées Intervals.icu elles-mêmes ne sont pas stockées.
 *
 * [intakeIntervalMin] : intervalle (min) qui a servi aux horaires des prises (ticket 014) ; `null` pour une séance
 * dont les horaires n'ont jamais été calculés (ou antérieure à la v3 de la base).
 *
 * [hydrationRhythmMin] : rythme (10, 15 ou 20 min) pour boire en continu (ticket 028) ; `null` = celui du profil.
 *
 * Rappels figés au démarrage (ticket 015, I1) : « Démarrer la séance » renseigne [intakeIntervalMin] et
 * [hydrationRhythmMin] avec les valeurs effectives (profil si `null`) et [sipRemindersEnabled] avec l'option du
 * profil ; les rappels sont ensuite toujours recalculés à partir de ces valeurs, jamais du profil courant.
 *
 * Natation (ticket 084-d, décision D7) : [waterVenue] (lieu de nage, stocké par son nom, convertisseur tolérant),
 * [waterTempC] (température de l'eau saisie), [wetsuit] et [feedSupport] (ravitaillement déclaré) recopient la saisie
 * (`SessionRequest`) pour que l'historique et la modification n'aient pas à décoder [inputsJson] ; tous `null` pour une
 * séance à terre (et pour toute séance antérieure à la v9 de la base). [inputsJson] reste la référence du calcul.
 *
 * Triathlon (ticket 085-b, ADR 014 § 1) : [format] = `MULTISPORT`, segments dans `session_segment`
 * ([SessionSegmentEntity]) ; [sport] = sport du segment vélo, [durationMin] et cibles = totaux de la séance ; colonnes
 * d'eau `null`. Une séance `SINGLE` (défaut) n'a aucune ligne de segment.
 */
@Entity(
    tableName = "session",
    indices = [Index("plannedStartAt"), Index("sport")]
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
    val inputsJson: String,
    val engineVersion: Int,
    val paramsJson: String,
    val targetCarbsGph: Double,
    val targetCarbsTotalG: Double,
    val targetWaterMlph: Double,
    val targetSodiumMgph: Double,
    val calcDetailsJson: String,
    // v3 (ticket 014, BUG-027) : intervalle des horaires des prises choisi pour la séance ; `null` = jamais choisi.
    val intakeIntervalMin: Int? = null,
    // v4 (ticket 028) : rythme (min) de la piste hydratation choisi pour la séance ; `null` = réglage du profil.
    val hydrationRhythmMin: Int? = null,
    // v6 (ticket 015) : option « gorgées » figée au démarrage de la séance ; `null` = séance non démarrée.
    val sipRemindersEnabled: Boolean? = null,
    // v9 (ticket 084-d) : variante et conditions d'eau de la saisie ; `null` pour une séance à terre.
    val waterVenue: WaterVenue? = null,
    val waterTempC: Double? = null,
    val wetsuit: Boolean? = null,
    val feedSupport: Boolean? = null,
    // v10 (ticket 085-b, ADR 014) : `SINGLE` pour toute séance simple (et toute séance antérieure à la v10, valeur par
    // défaut de la colonne posée par la migration) ; `MULTISPORT` pour un triathlon, dont les segments sont dans
    // `session_segment`.
    @ColumnInfo(defaultValue = "'SINGLE'")
    val format: SessionFormat = SessionFormat.SINGLE
)
