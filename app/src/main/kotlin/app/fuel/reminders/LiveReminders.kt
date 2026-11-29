package app.fuel.reminders

import android.content.res.Resources
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.UserProfile
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.ReminderPlanner
import app.fuel.engine.schedule.ScheduledIntake
import app.fuel.feature.fueling.FuelingPlanOps
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Gabarits des textes de notification (ressources), séparés pour tester en JVM.
 *
 * @property intakeText « %1$s g glucides · prise %2$d/%3$d ».
 * @property intakeTextNoCarbs « Prise %1$d/%2$d » (eau seule, pastille de sel).
 * @property drinkText rappel de boisson seul : « Hydratation · %1$s » (heure de séance).
 */
data class ReminderFormats(val intakeText: String, val intakeTextNoCarbs: String, val drinkText: String) {
    companion object {
        fun of(resources: Resources): ReminderFormats = ReminderFormats(
            intakeText = resources.getString(R.string.reminder_notification_text),
            intakeTextNoCarbs = resources.getString(R.string.reminder_notification_text_no_carbs),
            drinkText = resources.getString(R.string.reminder_notification_drink)
        )
    }
}

/**
 * Rappels d'une séance enregistrée (ticket 015) : une prise enregistrée = un rappel (note du ticket 014), plus les
 * rappels de boisson du ticket 028 (« Gel + boire », « Bidon 1 à finir », gorgées en option) calculés par le moteur
 * (`HydrationRhythm`, `ReminderPlanner`). Déterministe : recalculé à l'identique après un redémarrage.
 */
object LiveReminders {
    private const val SECONDS_PER_MINUTE = 60.0

    /**
     * Paramètres des rappels figés au démarrage (ticket 015, I1) : intervalle effectif, rythme d'hydratation et
     * option « gorgées » du profil à cet instant. Les rappels sont ensuite recalculés à partir de la séance seule :
     * modifier le profil pendant la séance ne déplace aucun rappel.
     */
    fun frozen(session: SessionEntity, profile: UserProfile): SessionEntity = session.copy(
        intakeIntervalMin = intervalOf(session, profile),
        hydrationRhythmMin = rhythmOf(session, profile),
        sipRemindersEnabled = session.sipRemindersEnabled ?: profile.sipRemindersEnabled
    )

    /** Intervalle des prises (min) : celui de la séance, sinon celui du profil. Même source pour la tolérance (M3). */
    fun intervalOf(session: SessionEntity, profile: UserProfile): Int =
        session.intakeIntervalMin ?: profile.reminderIntervalMin

    private fun rhythmOf(session: SessionEntity, profile: UserProfile): Int =
        session.hydrationRhythmMin?.takeIf { it in UserProfile.HYDRATION_RHYTHM_CHOICES_MIN }
            ?: profile.hydrationRhythmMin

    /** Piste hydratation de la séance (ticket 028) : boissons du plan, rythme de la séance, sinon du profil. */
    fun hydrationOf(details: SessionDetails, profile: UserProfile): HydrationTrack? {
        val session = details.session
        val parameters = parametersOf(details)
        val rhythm = rhythmOf(session, profile)
        val lines = runCatching { FuelingPlanOps.fromSession(details.items) }.getOrDefault(emptyList())
        val result = HydrationRhythm(parameters.schedule).plan(
            lines.map { it.line },
            session.durationMin.toDouble(),
            rhythm.toDouble()
        )
        return (result as? EngineResult.Success)?.value
    }

    fun build(
        details: SessionDetails,
        profile: UserProfile,
        wording: ReminderWording,
        formats: ReminderFormats
    ): List<LiveReminder> = build(
        rows = details.orderedIntakes(),
        durationMinutes = details.session.durationMin.toDouble(),
        intervalMinutes = intervalOf(details.session, profile).toDouble(),
        hydration = hydrationOf(details, profile),
        sipsEnabled = details.session.sipRemindersEnabled ?: profile.sipRemindersEnabled,
        parameters = parametersOf(details),
        wording = wording,
        formats = formats
    )

    /** Cœur du calcul, sans base de données ni ressources. [rows] : prises de la séance dans l'ordre. */
    fun build(
        rows: List<ScheduledIntakeEntity>,
        durationMinutes: Double,
        intervalMinutes: Double,
        hydration: HydrationTrack?,
        sipsEnabled: Boolean,
        parameters: EngineParameters,
        wording: ReminderWording,
        formats: ReminderFormats
    ): List<LiveReminder> {
        val ordered = rows.sortedWith(compareBy({ it.plannedOffsetSec }, { it.id }))
        val intakes = ordered.mapIndexed { i, row ->
            ScheduledIntake(
                index = i + 1,
                atMinutes = row.plannedOffsetSec / SECONDS_PER_MINUTE,
                portions = listOf(PlanLine(FuelItem("r${i + 1}", row.carbsG, row.sodiumMg, row.waterMl), 1.0)),
                label = row.label,
                carbsGrams = row.carbsG,
                waterMl = row.waterMl,
                sodiumMg = row.sodiumMg
            )
        }
        val schedule = IntakeSchedule(
            durationMinutes = durationMinutes,
            intervalMinutes = intervalMinutes,
            intakes = intakes,
            unplaced = emptyList(),
            carbsGrams = intakes.sumOf { it.carbsGrams },
            waterMl = intakes.sumOf { it.waterMl },
            sodiumMg = intakes.sumOf { it.sodiumMg },
            warnings = emptyList(),
            names = emptyMap(),
            engineVersion = ENGINE_VERSION,
            parameters = parameters.schedule
        )
        val total = ordered.size
        var drinkNumber = 0
        return ReminderPlanner(parameters.schedule).plan(schedule, hydration, sipsEnabled).map { reminder ->
            val title = ReminderTexts.text(reminder, wording)
            val intake = reminder.intake
            if (intake != null) {
                val row = ordered[intake.index - 1]
                val carbs = row.carbsG.roundToLong()
                val text = if (carbs > 0) {
                    formats.intakeText.format(carbs.toString(), intake.index, total)
                } else {
                    formats.intakeTextNoCarbs.format(intake.index, total)
                }
                LiveReminder("i${row.id}", row.id, row.plannedOffsetSec, title, ReminderPlan.fitNotificationText(text))
            } else {
                drinkNumber++
                val offsetSec = (reminder.atMinutes * SECONDS_PER_MINUTE).roundToInt()
                val text = formats.drinkText.format(ReminderPlan.formatSessionTime(offsetSec * 1_000L))
                LiveReminder("h$drinkNumber", null, offsetSec, title, ReminderPlan.fitNotificationText(text))
            }
        }
    }

    private fun parametersOf(details: SessionDetails): EngineParameters = runCatching {
        PersistenceJson.decodeFromString(EngineParameters.serializer(), details.session.paramsJson)
    }.getOrNull() ?: EngineParameters.DEFAULT
}
