package app.fuel.feature.history

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity

/**
 * Les trois questions du ressenti (ticket 034, décision du porteur du 30/11/2026) : chaque niveau a une émoticône
 * originale (`res/drawable/ic_feeling_*.xml`) **et** un libellé, jamais une note chiffrée à l'écran.
 *
 * - [EFFORT] : effort perçu de la séance, 5 niveaux simples (très facile → très difficile).
 * - [FORM] : forme à la fin, 5 niveaux (très faible → très forte, « normale » au milieu).
 * - [DIGESTION] : 4 niveaux sans milieu neutre, le plus haut défini par l'impact sur l'effort. Mêmes visages que
 *   la forme, de serein à mal en point (ticket 042, demande du porteur du 30/11/2026 : page homogène).
 */
enum class FeedbackScale(
    val range: IntRange,
    @StringRes val titleRes: Int,
    @StringRes val shortNameRes: Int,
    private val labels: List<Int>,
    private val hints: List<Int>?,
    private val icons: List<Int>
) {
    EFFORT(
        range = FeedbackEntity.EFFORT_RANGE,
        titleRes = R.string.feedback_effort_question,
        shortNameRes = R.string.feeling_effort,
        labels = listOf(
            R.string.effort_1,
            R.string.effort_2,
            R.string.effort_3,
            R.string.effort_4,
            R.string.effort_5
        ),
        hints = listOf(
            R.string.effort_hint_1,
            R.string.effort_hint_2,
            R.string.effort_hint_3,
            R.string.effort_hint_4,
            R.string.effort_hint_5
        ),
        icons = listOf(
            R.drawable.ic_feeling_effort_1,
            R.drawable.ic_feeling_effort_2,
            R.drawable.ic_feeling_effort_3,
            R.drawable.ic_feeling_effort_4,
            R.drawable.ic_feeling_effort_5
        )
    ),
    FORM(
        range = FeedbackEntity.FORM_RANGE,
        titleRes = R.string.feedback_form_question,
        shortNameRes = R.string.feeling_form,
        labels = listOf(R.string.form_1, R.string.form_2, R.string.form_3, R.string.form_4, R.string.form_5),
        hints = listOf(
            R.string.form_hint_1,
            R.string.form_hint_2,
            R.string.form_hint_3,
            R.string.form_hint_4,
            R.string.form_hint_5
        ),
        icons = listOf(
            R.drawable.ic_feeling_form_1,
            R.drawable.ic_feeling_form_2,
            R.drawable.ic_feeling_form_3,
            R.drawable.ic_feeling_form_4,
            R.drawable.ic_feeling_form_5
        )
    ),
    DIGESTION(
        range = FeedbackEntity.DIGESTION_RANGE,
        titleRes = R.string.feedback_digestion_question,
        shortNameRes = R.string.feeling_digestion,
        labels = listOf(R.string.digestion_1, R.string.digestion_2, R.string.digestion_3, R.string.digestion_4),
        hints = null,
        // Visages de la forme réutilisés (ticket 042) : sourire, neutre, coins de la bouche vers le bas, tête penchée
        // à la bouche ondulée. Ni rouge ni visage alarmant : la teinte reste celle de FeelingIcon.
        icons = listOf(
            R.drawable.ic_feeling_form_4,
            R.drawable.ic_feeling_form_3,
            R.drawable.ic_feeling_form_2,
            R.drawable.ic_feeling_form_1
        )
    );

    /** Niveaux proposés, du plus bas au plus haut. */
    val levels: List<Int> get() = range.toList()

    /** Le niveau existe sur cette échelle. */
    fun accepts(value: Int?): Boolean = value != null && value in range

    /** Libellé d'un niveau ; `null` hors échelle (valeur abîmée : rien n'est inventé). */
    @StringRes
    fun labelRes(value: Int?): Int? = value?.takeIf { it in range }?.let { labels[it - range.first] }

    /** Repère affiché sous la question quand le niveau est choisi ; `null` sans repère (digestion). */
    @StringRes
    fun hintRes(value: Int?): Int? = value?.takeIf { it in range }?.let { hints?.get(it - range.first) }

    /** Émoticône d'un niveau ; `null` hors échelle. */
    @DrawableRes
    fun iconRes(value: Int?): Int? = value?.takeIf { it in range }?.let { icons[it - range.first] }

    /** Note enregistrée pour cette échelle dans [feedback]. */
    fun valueOf(feedback: FeedbackEntity): Int? = when (this) {
        EFFORT -> feedback.effort
        FORM -> feedback.form
        DIGESTION -> feedback.digestion
    }
}

/** Libellés de l'ancien confort digestif 1–5 (ticket 016), affiché « ancienne échelle » en lecture seule. */
private val LEGACY_COMFORT_LABELS = listOf(
    R.string.comfort_1,
    R.string.comfort_2,
    R.string.comfort_3,
    R.string.comfort_4,
    R.string.comfort_5
)

/** Libellé de l'ancien confort digestif ; `null` hors 1–5. */
@StringRes
internal fun legacyComfortLabelRes(value: Int?): Int? = value
    ?.takeIf { it in FeedbackEntity.LEGACY_COMFORT_RANGE }
    ?.let { LEGACY_COMFORT_LABELS[it - FeedbackEntity.LEGACY_COMFORT_RANGE.first] }

/**
 * Ce que montre l'historique pour une question d'un ressenti enregistré (fiche et liste, ticket 034) : niveau connu
 * (émoticône + libellé), ancien confort digestif (libellé « ancienne échelle », sans émoticône) ou non noté.
 */
sealed interface FeelingDisplay {
    val scale: FeedbackScale

    data class Level(override val scale: FeedbackScale, val value: Int) : FeelingDisplay

    /** Ancien confort digestif 1–5 (ressentis saisis avant le ticket 034) : jamais converti. */
    data class LegacyComfort(val value: Int) : FeelingDisplay {
        override val scale: FeedbackScale get() = FeedbackScale.DIGESTION
    }

    data class NotRated(override val scale: FeedbackScale) : FeelingDisplay

    companion object {
        /** Les trois questions, dans l'ordre du formulaire. */
        fun of(feedback: FeedbackEntity): List<FeelingDisplay> = FeedbackScale.entries.map { scale ->
            val value = scale.valueOf(feedback)
            val legacy = feedback.digestiveComfortLegacy
            when {
                scale.accepts(value) -> Level(scale, value!!)
                scale == FeedbackScale.DIGESTION && legacyComfortLabelRes(legacy) != null -> LegacyComfort(legacy!!)
                else -> NotRated(scale)
            }
        }
    }
}
