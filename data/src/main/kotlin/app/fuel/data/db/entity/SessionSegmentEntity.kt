package app.fuel.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SegmentKind
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport

/**
 * Segment d'une séance multisport (ADR 014 § 1, ticket 085-b, base v10) : natation, T1, vélo, T2, course, dans cet
 * ordre ([position] 0 à 4, unique par séance). Une séance simple (`SessionFormat.SINGLE`) n'a **aucune** ligne ici.
 *
 * [kind] et [sport] sont stockés par leur nom. Durée, distance, dénivelé et intensité suivent les conventions de
 * [SessionEntity] (`IF`, `POWER_VI`, `RPE` ou `LEVEL`). Invariant (architecte, 09/12/2026, ADR 014 § 1), vérifié par
 * [isConsistent] à l'écriture : une transition n'a **ni** sport **ni** intensité (`null` = sans objet) ; un segment
 * sportif a un [sport] et un [intensityMode]. [startedAt] = début du segment (epoch ms), posé par le bouton de la séance
 * en cours ; `null` tant qu'il n'est pas confirmé. Convention des heures prévues des prises (ticket 085-e) :
 * `session.startedAt + pausedTotalMs + temps de séance du début` ; c'est l'heure réelle tant qu'aucune pause ne suit,
 * sinon elle est décalée des pauses suivantes (à la reprise et à l'arrêt en pause).
 *
 * [intakeIntervalMin] / [hydrationRhythmMin] (base v11, ticket 085-d3) : intervalle des prises et rythme de la piste
 * « boire en continu » choisis pour ce segment dans l'écran Horaires (`null` = défaut du sport ou du profil) ; jamais
 * renseignés pour une transition ni pour la natation (aucune prise). Pour un triathlon, `session.intakeIntervalMin` et
 * `session.hydrationRhythmMin` restent `null` : chaque segment porte les siens.
 *
 * Aucune colonne d'eau : la natation du triathlon est en eau libre imposée, sans saisie de la température ni de la
 * combinaison (décision du porteur du 09/12/2026, ADR 014 § 3).
 *
 * La suppression de la séance supprime ses segments (clé étrangère `ON DELETE CASCADE`). L'index unique
 * (`sessionId`, `position`) sert aussi d'index à la clé étrangère.
 */
@Entity(
    tableName = "session_segment",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId", "position"], unique = true)]
)
data class SessionSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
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
    /**
     * Invariant de l'ADR 014 § 1 : `TRANSITION` ⇔ [sport], [intensityMode], [intensityValue1], [intensityValue2] et
     * [intensityLevel] tous `null` ; `SPORT` ⇒ [sport] et [intensityMode] renseignés.
     */
    fun isConsistent(): Boolean = when (kind) {
        SegmentKind.TRANSITION ->
            sport == null && intensityMode == null && intensityValue1 == null && intensityValue2 == null &&
                intensityLevel == null

        SegmentKind.SPORT -> sport != null && intensityMode != null
    }

    companion object {
        /** Positions admises : natation (0), T1 (1), vélo (2), T2 (3), course (4) (ADR 014, ordre fixe). */
        val POSITIONS: IntRange = 0..4
    }
}

/**
 * Réglages des horaires d'un segment de triathlon (ticket 085-d3) : intervalle des prises et rythme de la piste
 * « boire en continu », en minutes ; `null` = défaut du sport ou du profil.
 */
data class SegmentSchedule(val intakeIntervalMin: Int?, val hydrationRhythmMin: Int?)
