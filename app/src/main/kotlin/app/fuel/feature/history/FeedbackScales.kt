package app.fuel.feature.history

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette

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

/** Étiquettes de test du ressenti (repères de structure, ADR 009 J5). */
object FeelingScaleTags {
    /** Contour du choix sélectionné (repère sans la couleur, CA2 du ticket 072). */
    const val SELECTED_OUTLINE: String = "feeling_selected_outline"

    /** Choix disposés en colonne (police agrandie, CA4 du ticket 072). */
    const val STACKED: String = "feeling_stacked"
}

/** Disposition des choix d'une question (BUG-050, ticket 072), pure et testée en JVM. Largeurs en dp. */
internal object TileLayout {
    /** Écart entre deux choix (§1.5 : 8 dp minimum entre deux cibles). */
    const val SPACING_DP: Float = 8f

    /** Marge intérieure horizontale d'un choix, de chaque côté. */
    const val PADDING_DP: Float = 2f

    /** Marge de sécurité (arrondis de mesure). */
    private const val MARGIN_DP: Float = 1f

    /** Au-delà de cette échelle de police, les choix s'empilent en colonne (§2 `FeelingScale`, comme les badges). */
    const val STACK_FONT_SCALE: Float = 1.3f

    /** Marge des comparaisons d'échelle de police (1,3 peut être lu 1,3000001). */
    private const val SCALE_EPSILON: Float = 0.001f

    /** Largeur de texte utile d'un choix quand [columns] choix se partagent [availableDp]. */
    fun textWidth(availableDp: Float, columns: Int): Float =
        (availableDp - SPACING_DP * (columns - 1)) / columns - 2 * PADDING_DP

    /**
     * Nombre de choix par rangée pour que le mot le plus large ([widestWordDp]) tienne dans un choix ; `null` ⇒
     * colonne (un choix pleine largeur par niveau).
     */
    fun columnsFor(availableDp: Float, widestWordDp: Float, levelCount: Int): Int? =
        // Tous les choix sur une rangée, puis deux rangées équilibrées (5 ⇒ 3 + 2, 4 ⇒ 2 + 2).
        listOf(levelCount, (levelCount + 1) / 2)
            .filter { it in 1..levelCount }
            .distinct()
            .firstOrNull { textWidth(availableDp, it) >= widestWordDp + MARGIN_DP }

    /** Police agrandie au-delà de 130 % : colonne d'office (CA4 du ticket 072), quelle que soit la place. */
    fun stacks(fontScale: Float): Boolean = fontScale > STACK_FONT_SCALE + SCALE_EPSILON

    /** Disposition retenue à l'échelle de police [fontScale] : `null` ⇒ colonne. */
    fun columnsFor(availableDp: Float, widestWordDp: Float, levelCount: Int, fontScale: Float): Int? =
        if (stacks(fontScale)) null else columnsFor(availableDp, widestWordDp, levelCount)
}

/** Hauteur minimale d'un choix (§2 `FeelingScale`, CA2 du ticket 072 : cible ≥ 56 dp). */
private val CHOICE_MIN_HEIGHT: Dp = FuelDimens.buttonLarge

/** Contour du choix sélectionné : 2 dp de la couleur d'action (citron en sombre, encre en clair). */
private val SELECTED_OUTLINE: Dp = FuelDimens.iconStroke

/**
 * Une question du ressenti (§2 `FeelingScale`, ticket 072), dans son bloc : titre, consigne facultative, 3 à 5 choix
 * (pictogramme **et** mot, choix unique de rôle « bouton radio », lu « Effort : Difficile »), repère du niveau choisi
 * sous les choix, puis [footer] (ancienne échelle). Choisi : conteneur tonal **et** contour de 2 dp, mot en gras ;
 * aucun choix n'est présélectionné ; toucher le choix déjà fait le retire (action « Retirer la réponse », ticket 104).
 * Les choix restent sur une rangée tant que leur plus long mot y tient, sinon deux
 * rangées, sinon une colonne ; au-delà de 130 % de police, une colonne d'office (aucun mot coupé, BUG-050).
 */
@Composable
fun FeelingScale(
    scale: FeedbackScale,
    selected: Int?,
    onSelect: (FeedbackScale, Int) -> Unit,
    modifier: Modifier = Modifier,
    @StringRes instruction: Int? = null,
    footer: (@Composable () -> Unit)? = null
) {
    val palette = LocalFuelPalette.current
    Surface(
        shape = FuelShapes.outer,
        color = palette.surfaceContainer,
        contentColor = palette.onSurface,
        modifier = modifier
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
            modifier = Modifier
                .fillMaxWidth()
                .padding(FuelDimens.blockPadding)
        ) {
            Text(
                stringResource(scale.titleRes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            if (instruction != null) {
                Text(
                    stringResource(instruction),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
            }
            FeelingChoices(scale, selected, onSelect)
            scale.hintRes(selected)?.let { hint ->
                Text(
                    stringResource(hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
            }
            footer?.invoke()
        }
    }
}

/** Choix d'une question, disposés selon [TileLayout] (plus long mot mesuré en gras, à la police du téléphone). */
@Composable
private fun FeelingChoices(scale: FeedbackScale, selected: Int?, onSelect: (FeedbackScale, Int) -> Unit) {
    val style = choiceLabelStyle(isSelected = true, stacked = false)
    val labels = scale.levels.map { stringResource(scale.labelRes(it) ?: R.string.feeling_not_rated) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val widestWordDp = remember(labels, style, density) {
        val px = labels.flatMap { it.split(' ') }.maxOf { word ->
            measurer.measure(word, style, softWrap = false, maxLines = 1).size.width
        }
        with(density) { px.toDp().value }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = TileLayout.columnsFor(maxWidth.value, widestWordDp, scale.levels.size, density.fontScale)
        val spacing = Arrangement.spacedBy(TileLayout.SPACING_DP.dp)
        Column(
            verticalArrangement = spacing,
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .then(if (columns == null) Modifier.testTag(FeelingScaleTags.STACKED) else Modifier)
        ) {
            if (columns == null) {
                scale.levels.forEach { value ->
                    FeelingChoice(scale, value, value == selected, onSelect, Modifier.fillMaxWidth(), stacked = true)
                }
            } else {
                scale.levels.chunked(columns).forEach { row ->
                    Row(
                        horizontalArrangement = spacing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        row.forEach { value ->
                            FeelingChoice(
                                scale,
                                value,
                                value == selected,
                                onSelect,
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                stacked = false
                            )
                        }
                        // Dernière rangée incomplète : choix de même largeur que les autres.
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Style du mot d'un choix : gras s'il est choisi ; plus grand en colonne, où la place ne manque pas. */
@Composable
private fun choiceLabelStyle(isSelected: Boolean, stacked: Boolean): TextStyle =
    (if (stacked) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium).copy(
        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
        lineBreak = LineBreak.Heading
    )

/**
 * Un choix : pictogramme au-dessus du mot, ou à sa gauche en colonne ([stacked]). Le mot passe à la ligne entre les
 * mots seulement (la disposition garantit que chacun tient).
 */
@Composable
private fun FeelingChoice(
    scale: FeedbackScale,
    value: Int,
    isSelected: Boolean,
    onSelect: (FeedbackScale, Int) -> Unit,
    modifier: Modifier,
    stacked: Boolean
) {
    val palette = LocalFuelPalette.current
    val label = stringResource(scale.labelRes(value) ?: return)
    val iconRes = scale.iconRes(value) ?: return
    val description = stringResource(R.string.feedback_choice, stringResource(scale.shortNameRes), label)
    val clearLabel = stringResource(R.string.feedback_choice_clear)
    val content = if (isSelected) palette.onContainerAccent else palette.onSurface
    val style = choiceLabelStyle(isSelected, stacked)
    Surface(
        shape = FuelShapes.badge,
        color = if (isSelected) palette.primaryContainer else palette.surfaceContainerHigh,
        contentColor = content,
        modifier = modifier
            .heightIn(min = CHOICE_MIN_HEIGHT)
            .then(
                if (isSelected) {
                    Modifier
                        .border(SELECTED_OUTLINE, palette.primary, FuelShapes.badge)
                        .testTag(FeelingScaleTags.SELECTED_OUTLINE)
                } else {
                    Modifier
                }
            )
            // Ticket 104 : la réponse choisie se retire en la touchant de nouveau ; son action le dit (« Retirer la
            // réponse ») et l'état « sélectionné » reste annoncé. `selectable` n'accepte pas de libellé d'action.
            .clickable(
                role = Role.RadioButton,
                onClickLabel = if (isSelected) clearLabel else null,
                onClick = { onSelect(scale, value) }
            )
            .semantics {
                selected = isSelected
                contentDescription = description
            }
    ) {
        if (stacked) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                modifier = Modifier.padding(horizontal = FuelDimens.blockGap, vertical = FuelDimens.targetGap)
            ) {
                FeelingIcon(iconRes, tint = content)
                Text(label, style = style, color = content)
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
                modifier = Modifier.padding(horizontal = TileLayout.PADDING_DP.dp, vertical = FuelDimens.targetGap)
            ) {
                FeelingIcon(iconRes, tint = content)
                Text(label, style = style, color = content, textAlign = TextAlign.Center)
            }
        }
    }
}
