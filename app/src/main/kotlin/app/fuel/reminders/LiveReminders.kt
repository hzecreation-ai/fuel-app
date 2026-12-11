package app.fuel.reminders

import android.content.res.Resources
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SegmentSchedule
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.SessionFormat as StoredSessionFormat
import app.fuel.data.model.UserProfile
import app.fuel.domain.FuelingPlanOps
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.storedMultisportRequestOrNull
import app.fuel.domain.storedParameters
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.ReminderPlanner
import app.fuel.engine.schedule.ScheduledIntake
import app.fuel.feature.session.SessionFormat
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
     *
     * Triathlon (ticket 085-e) : l'intervalle et le rythme de la séance restent `null` (chaque segment porte les siens,
     * ticket 085-d3, figés par [frozenSegments]) ; seule l'option « gorgées » est figée ici.
     */
    fun frozen(session: SessionEntity, profile: UserProfile): SessionEntity =
        if (session.format == StoredSessionFormat.MULTISPORT) {
            session.copy(sipRemindersEnabled = session.sipRemindersEnabled ?: profile.sipRemindersEnabled)
        } else {
            session.copy(
                intakeIntervalMin = intervalOf(session, profile),
                hydrationRhythmMin = rhythmOf(session, profile),
                sipRemindersEnabled = session.sipRemindersEnabled ?: profile.sipRemindersEnabled
            )
        }

    /**
     * Réglages des rappels d'un triathlon figés au démarrage (ticket 085-e, comme I1) : pour chaque segment sportif avec
     * rappels pendant l'effort (vélo, course), intervalle et rythme effectifs (ceux du segment, sinon le défaut du sport
     * ou du profil). Position du segment → réglages.
     */
    fun frozenSegments(
        session: SessionEntity,
        segments: List<SessionSegmentEntity>,
        profile: UserProfile
    ): Map<Int, SegmentSchedule> {
        val parameters = session.storedParameters()
        return segments.mapNotNull { segment ->
            val sport = segment.sport?.takeIf { it.remindersDuringEffort } ?: return@mapNotNull null
            segment.position to SegmentSchedule(
                intakeIntervalMin = segmentIntervalOf(segment, sport, parameters, profile),
                hydrationRhythmMin = segmentRhythmOf(segment, profile)
            )
        }.toMap()
    }

    private fun segmentIntervalOf(
        segment: SessionSegmentEntity,
        sport: Sport,
        parameters: EngineParameters,
        profile: UserProfile
    ): Int = segment.intakeIntervalMin
        ?: parameters.intervalFor(sport, profile.reminderIntervalMin.toDouble()).roundToInt()

    private fun segmentRhythmOf(segment: SessionSegmentEntity, profile: UserProfile): Int =
        segment.hydrationRhythmMin?.takeIf { it in UserProfile.HYDRATION_RHYTHM_CHOICES_MIN }
            ?: profile.hydrationRhythmMin

    /**
     * Intervalle des prises (min) : celui de la séance, sinon l'intervalle par défaut de son sport
     * (`EngineParameters.intervalFor`, ticket 084-g ; décision PO du 08/12/2026, Q1 : l'intervalle du sport, s'il en a
     * un, prime sur la préférence du profil), sinon celui du profil. Même source pour la tolérance (M3). Aucune
     * comparaison de sport : la règle se lit dans les paramètres enregistrés avec la séance.
     */
    fun intervalOf(session: SessionEntity, profile: UserProfile): Int = session.intakeIntervalMin
        ?: session.storedParameters().intervalFor(session.sport, profile.reminderIntervalMin.toDouble()).roundToInt()

    private fun rhythmOf(session: SessionEntity, profile: UserProfile): Int =
        session.hydrationRhythmMin?.takeIf { it in UserProfile.HYDRATION_RHYTHM_CHOICES_MIN }
            ?: profile.hydrationRhythmMin

    /**
     * Piste hydratation de la séance (ticket 028) : boissons du plan, rythme de la séance, sinon du profil. `null` pour
     * un sport sans piste « boire en continu » (`SportRules.continuousHydration` faux, natation, ticket 084-g) : ses
     * boissons sont des prises de l'échéancier, les compter ici les doublerait.
     */
    fun hydrationOf(details: SessionDetails, profile: UserProfile): HydrationTrack? {
        val session = details.session
        // Triathlon (ticket 085-e) : une piste par segment, dans [buildTriathlon] ; jamais celle du sport de la séance.
        if (session.format == StoredSessionFormat.MULTISPORT) return null
        if (!session.storedParameters().rulesFor(session.sport).continuousHydration) return null
        val rhythm = rhythmOf(session, profile)
        val lines = runCatching { FuelingPlanOps.fromSession(details.items) }.getOrDefault(emptyList())
        val result = HydrationRhythm(scheduleOf(details)).plan(
            lines.map { it.line },
            session.durationMin.toDouble(),
            rhythm.toDouble()
        )
        return (result as? EngineResult.Success)?.value
    }

    /**
     * Rappels de la séance. **Aucun** pour un sport sans rappel pendant l'effort (`Sport.remindersDuringEffort` faux,
     * natation : le téléphone n'est pas sur le nageur ; ticket 084-g, CA5, CA16 du 084) : ni alarme, ni notification de
     * prise ou de boisson. Premier lecteur de cette caractéristique du catalogue.
     */
    fun build(
        details: SessionDetails,
        profile: UserProfile,
        wording: ReminderWording,
        formats: ReminderFormats
    ): List<LiveReminder> = if (
        !details.session.sport.remindersDuringEffort || details.session.format == StoredSessionFormat.MULTISPORT
    ) {
        emptyList()
    } else {
        build(
            rows = details.orderedIntakes(),
            durationMinutes = details.session.durationMin.toDouble(),
            intervalMinutes = intervalOf(details.session, profile).toDouble(),
            hydration = hydrationOf(details, profile),
            sipsEnabled = details.session.sipRemindersEnabled ?: profile.sipRemindersEnabled,
            scheduleParameters = scheduleOf(details),
            wording = wording,
            formats = formats
        )
    }

    /**
     * Cœur du calcul, sans base de données ni ressources. [rows] : prises de la séance dans l'ordre ;
     * [scheduleParameters] : réglages effectifs de l'échéancier pour le sport de la séance
     * (`parameters.scheduleFor(sport)`, ticket 112). [firstIndex] / [totalCount] : numérotation « prise n/N » (un
     * segment de triathlon est numéroté dans toute la séance, ticket 085-e) ; par défaut, celle de [rows].
     */
    fun build(
        rows: List<ScheduledIntakeEntity>,
        durationMinutes: Double,
        intervalMinutes: Double,
        hydration: HydrationTrack?,
        sipsEnabled: Boolean,
        scheduleParameters: ScheduleParameters,
        wording: ReminderWording,
        formats: ReminderFormats,
        firstIndex: Int = 1,
        totalCount: Int? = null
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
            parameters = scheduleParameters
        )
        val total = totalCount ?: ordered.size
        var drinkNumber = 0
        return ReminderPlanner(scheduleParameters).plan(schedule, hydration, sipsEnabled).map { reminder ->
            val title = ReminderTexts.text(reminder, wording)
            val intake = reminder.intake
            if (intake != null) {
                val row = ordered[intake.index - 1]
                val carbs = row.carbsG.roundToLong()
                val number = firstIndex - 1 + intake.index
                val text = if (carbs > 0) {
                    formats.intakeText.format(SessionFormat.number(row.carbsG), number, total)
                } else {
                    formats.intakeTextNoCarbs.format(number, total)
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

    /**
     * Réglages effectifs de l'échéancier de la séance (ADR 013 § 2, ticket 112) : paramètres enregistrés avec la séance,
     * déclinés pour son sport. Même source à chaque appel : le recalcul après un redémarrage reste identique.
     */
    private fun scheduleOf(details: SessionDetails): ScheduleParameters =
        details.session.storedParameters().scheduleFor(details.session.sport)

    // --- Triathlon (ticket 085-e, ADR 014 § 4) ---

    /**
     * Réglages effectifs de l'échéancier de chaque segment sportif d'un triathlon (position → réglages), rendus par le
     * moteur pour ce segment (`MultisportResult.<segment>.schedule` : vélo 15 / 0, course 10 / 15), après recalcul depuis
     * `inputsJson` + `paramsJson` enregistrés (même chemin que l'écran Horaires, ticket 085-d3) ; **jamais**
     * `scheduleFor(session.sport)`. `null` pour une séance simple ou une saisie illisible.
     */
    fun triathlonSettings(session: SessionEntity): Map<Int, ScheduleParameters>? {
        if (session.format != StoredSessionFormat.MULTISPORT) return null
        val request = session.storedMultisportRequestOrNull() ?: return null
        val calculation = runCatching {
            (MultisportCalculator(session.storedParameters()).calculate(request) as? MultisportOutcome.Success)
                ?.calculation
        }.getOrNull() ?: return null
        return MultisportLeg.entries.mapNotNull { leg -> calculation.segment(leg)?.let { leg.position to it.schedule } }
            .toMap()
    }

    /**
     * Rappels d'un triathlon (ticket 085-e) : seulement pendant les segments dont le sport a des rappels pendant l'effort
     * (lu **par segment** : vélo, course ; ni natation, ni T1, ni T2) ; chaque segment avec ses propres réglages
     * ([triathlonSettings]), son intervalle et son rythme (`session_segment`, figés au démarrage), sa piste « boire en
     * continu » (produits du segment, contenant de son sport) ; heures sur l'axe global, décalées de l'écart réel / prévu
     * du début de leur segment ([SegmentTimeline]). Vide si la saisie est illisible.
     */
    fun buildTriathlon(
        details: SessionDetails,
        segments: List<SessionSegmentEntity>,
        profile: UserProfile,
        wordingOf: (Sport) -> ReminderWording,
        formats: ReminderFormats
    ): List<LiveReminder> {
        val session = details.session
        val timeline = SegmentTimeline.of(session, segments) ?: return emptyList()
        val settings = triathlonSettings(session) ?: return emptyList()
        val parameters = session.storedParameters()
        val hydrationByLeg = triathlonHydrationOf(details, segments, profile, settings)
        val legs = segments.mapNotNull { segment ->
            val sport = segment.sport?.takeIf { it.remindersDuringEffort } ?: return@mapNotNull null
            val schedule = settings[segment.position] ?: return@mapNotNull null
            if (MultisportLeg.entries.none { it.position == segment.position }) return@mapNotNull null
            TriathlonLegReminders(
                position = segment.position,
                sport = sport,
                scheduleParameters = schedule,
                intervalMinutes = segmentIntervalOf(segment, sport, parameters, profile).toDouble(),
                hydration = hydrationByLeg[segment.position]
            )
        }
        return buildTriathlon(
            rows = details.orderedIntakes(),
            timeline = timeline,
            legs = legs,
            sipsEnabled = session.sipRemindersEnabled ?: profile.sipRemindersEnabled,
            wordingOf = wordingOf,
            formats = formats
        )
    }

    /**
     * Pistes « boire en continu » d'un triathlon (position du segment → piste, ticket 085-e) : pour chaque segment
     * sportif avec rappels pendant l'effort (vélo, course) dont le sport boit en continu, boissons emportées sur ce
     * segment (`segmentPosition`, le vélo par défaut), durée et rythme du segment, réglages rendus par le moteur pour ce
     * segment ([settings]). Source unique des rappels ([buildTriathlon]) et du bilan de la fiche (BUG-216). Vide pour
     * une séance simple ou une saisie illisible ; une piste non prévue ([HydrationTrack.planned] faux : segment court
     * ou sans boisson) est rendue telle quelle, à son lecteur de l'écarter.
     */
    fun triathlonHydrationOf(
        details: SessionDetails,
        segments: List<SessionSegmentEntity>,
        profile: UserProfile,
        settings: Map<Int, ScheduleParameters>? = triathlonSettings(details.session)
    ): Map<Int, HydrationTrack> {
        if (settings == null || details.session.format != StoredSessionFormat.MULTISPORT) return emptyMap()
        val parameters = details.session.storedParameters()
        val linesByLeg = FuelingPlanOps.fromSessionByLeg(details.items, CARRIED_LEGS, MultisportLeg.BIKE)
        return segments.mapNotNull { segment ->
            val sport = segment.sport?.takeIf { it.remindersDuringEffort } ?: return@mapNotNull null
            if (!parameters.rulesFor(sport).continuousHydration) return@mapNotNull null
            val schedule = settings[segment.position] ?: return@mapNotNull null
            val leg = MultisportLeg.entries.firstOrNull { it.position == segment.position } ?: return@mapNotNull null
            val result = HydrationRhythm(schedule).plan(
                linesByLeg[leg].orEmpty().map { it.line },
                segment.durationMin.toDouble(),
                segmentRhythmOf(segment, profile).toDouble()
            )
            (result as? EngineResult.Success)?.value?.let { segment.position to it }
        }.toMap()
    }

    /**
     * Cœur de [buildTriathlon], sans base ni ressources : pour chaque segment de [timeline] avec rappels pendant l'effort
     * et réglages ([legs]), ses prises (en temps du segment) passent par [build] avec ses réglages, puis sont replacées
     * sur l'axe global au **début effectif** du segment. Clés : `i<id>` pour une prise, `h<position>.<n>` pour un rappel
     * de boisson seul (unique dans la séance). Numérotation « prise n/N » sur toute la séance.
     */
    fun buildTriathlon(
        rows: List<ScheduledIntakeEntity>,
        timeline: SegmentTimeline,
        legs: List<TriathlonLegReminders>,
        sipsEnabled: Boolean,
        wordingOf: (Sport) -> ReminderWording,
        formats: ReminderFormats
    ): List<LiveReminder> {
        val ordered = rows.sortedWith(compareBy({ it.plannedOffsetSec }, { it.id }))
        val active = timeline.segments.mapNotNull { segment ->
            legs.firstOrNull { it.position == segment.position }?.takeIf { segment.remindersDuringEffort }
                ?.let { segment to it }
        }
        val rowsBySegment = active.associate { (segment, _) ->
            segment.position to ordered.filter { timeline.segmentOf(it).position == segment.position }
        }
        val total = rowsBySegment.values.sumOf { it.size }
        var counted = 0
        return active.flatMap { (segment, leg) ->
            val plannedStartSec = (segment.plannedStartMs / MS_PER_SECOND).toInt()
            val startSec = (segment.startMs / MS_PER_SECOND).toInt()
            val local = rowsBySegment.getValue(segment.position)
                .map { it.copy(plannedOffsetSec = it.plannedOffsetSec - plannedStartSec) }
            val reminders = build(
                rows = local,
                durationMinutes = segment.durationMs / MS_PER_MINUTE,
                intervalMinutes = leg.intervalMinutes,
                hydration = leg.hydration,
                sipsEnabled = sipsEnabled,
                scheduleParameters = leg.scheduleParameters,
                wording = wordingOf(leg.sport),
                formats = formats,
                firstIndex = counted + 1,
                totalCount = total
            )
            counted += local.size
            // Décisions du porteur du 11/12/2026 : un sport terminé en avance par le bouton du suivant (« Je pars
            // courir ») n'a plus de rappel après sa fin effective ; démarré par l'athlète, il les garde jusqu'à la limite.
            val endSec = (segment.endMs / MS_PER_SECOND).toInt()
            reminders.map { reminder ->
                // Boisson seule : clé `h<n>` du segment rendue unique dans la séance (`h<position>.<n>`).
                val drinkKey = "h${segment.position}.${reminder.key.drop(1)}"
                val key = reminder.intakeId?.let { reminder.key } ?: drinkKey
                reminder.copy(key = key, offsetSec = reminder.offsetSec + startSec)
            }.filter { it.offsetSec <= endSec }
        }.sortedWith(compareBy({ it.offsetSec }, { if (it.intakeId != null) 0 else 1 }))
    }

    /** Segments où l'on emporte un ravito (produits `segmentPosition`), le vélo par défaut. */
    private val CARRIED_LEGS = listOf(MultisportLeg.BIKE, MultisportLeg.RUN)

    private const val MS_PER_SECOND = 1_000L
    private const val MS_PER_MINUTE = 60_000.0
}

/**
 * Réglages des rappels d'un segment de triathlon (ticket 085-e) : sport du segment, réglages d'échéancier rendus par le
 * moteur pour ce segment, intervalle et piste « boire en continu » (en temps du segment).
 */
data class TriathlonLegReminders(
    val position: Int,
    val sport: Sport,
    val scheduleParameters: ScheduleParameters,
    val intervalMinutes: Double,
    val hydration: HydrationTrack?
)
