package app.fuel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette

/** Valeurs propres aux champs de saisie (`024-j-specs.md` §2 `FuelTextField`). */
object FuelTextFieldDefaults {
    /** Contour du champ actif (citron en sombre, encre en clair) ou en erreur (corail). */
    val activeBorder: Dp = 2.dp

    /** Marges intérieures du champ : 16 dp sur les côtés, 6 dp en haut et en bas (56 dp avec libellé et valeur). */
    val verticalPadding: Dp = 6.dp

    /** Opacité d'un champ désactivé (§2 : 38 %). */
    const val DISABLED_ALPHA: Float = 0.38f

    /** Étiquette de test de l'icône d'avertissement sous le champ (repère de structure, ADR 009 J5). */
    const val WARNING_ICON_TAG: String = "field_warning_icon"
}

/**
 * Champ de saisie de J (ticket 060, ADR 009 J3) : libellé au-dessus de la valeur, unité à droite, aide ou erreur
 * dessous. Fond `surfaceContainerHigh`, coins 16 dp, hauteur ≥ 56 dp. Actif : contour 2 dp de la couleur d'action.
 * Erreur : contour corail, icône **et** phrase (jamais la couleur seule), et état d'erreur pour l'accessibilité.
 * Avertissement non bloquant ([warning], BUG-135) : phrase jaune « sous la cible » + icône d'avertissement, à la place
 * de l'aide, sans contour ni état d'erreur ; une erreur passe devant. [visualTransformation] (ticket 078) : masque
 * d'affichage (clé API en points, identifiant athlète en partie masqué), la valeur saisie restant intacte.
 * [errorOutline] (ticket 075) : contour corail sans phrase, pour le second champ d'une même donnée dont la phrase est
 * déjà sous le premier (durée en heures + minutes).
 *
 * Construit sur `BasicTextField`, le moteur des `TextField` Material 3, avec un habillage maison : Material 3 1.4
 * ne place le libellé au-dessus (`TextFieldLabelPosition.Above`) que dans sa variante `TextFieldState`, alors que les
 * écrans travaillent avec des `String`. Libellé, unité, aide et erreur sont **dans** le champ (`decorationBox`) : le
 * champ est trouvé par son libellé (`onNodeWithText(libellé)`), comme un `OutlinedTextField`, et un appui n'importe
 * où sur le bloc le rend actif.
 */
@Composable
fun FuelTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    supportingText: String? = null,
    error: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    warning: String? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    errorOutline: Boolean = false
) {
    val palette = LocalFuelPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val borderColor = when {
        error != null || errorOutline -> palette.error
        focused && enabled -> palette.primary
        else -> null
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .alpha(if (enabled) 1f else FuelTextFieldDefaults.DISABLED_ALPHA)
            .semantics { if (error != null) error(error) },
        enabled = enabled,
        textStyle = textStyle.copy(color = palette.onSurface),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        interactionSource = interaction,
        cursorBrush = SolidColor(palette.primary),
        decorationBox = { innerTextField ->
            Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = FuelDimens.buttonLarge)
                        .background(palette.surfaceContainerHigh, FuelShapes.badge)
                        .then(
                            if (borderColor != null) {
                                Modifier.border(FuelTextFieldDefaults.activeBorder, borderColor, FuelShapes.badge)
                            } else {
                                Modifier
                            }
                        )
                        .padding(
                            horizontal = FuelDimens.blockPadding,
                            vertical = FuelTextFieldDefaults.verticalPadding
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
                        Box {
                            if (value.isEmpty() && placeholder != null) {
                                Text(placeholder, style = textStyle, color = palette.onSurfaceVariant)
                            }
                            innerTextField()
                        }
                    }
                    if (unit != null) {
                        Text(
                            unit,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.onSurfaceVariant
                        )
                    }
                }
                when {
                    error != null -> FieldMessage(error, isError = true)
                    warning != null -> FieldMessage(warning, isError = false, isWarning = true)
                    supportingText != null -> FieldMessage(supportingText, isError = false)
                }
            }
        }
    )
}

/**
 * Champ numérique : même champ, valeur en chiffres de J (`figureSmall`, chiffres tabulaires) et clavier décimal par
 * défaut (l'écran peut passer le sien : entier, action « Suivant »…).
 */
@Composable
fun FuelNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    supportingText: String? = null,
    error: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    errorOutline: Boolean = false
) {
    FuelTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        unit = unit,
        supportingText = supportingText,
        error = error,
        placeholder = placeholder,
        enabled = enabled,
        singleLine = true,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        textStyle = FuelTheme.textStyles.figureSmall,
        errorOutline = errorOutline
    )
}

/** Ligne d'aide ou d'erreur sous un élément de saisie : en erreur, icône + phrase en corail (pas la couleur seule). */
@Composable
internal fun FieldMessage(text: String, isError: Boolean, modifier: Modifier = Modifier, isWarning: Boolean = false) {
    val palette = LocalFuelPalette.current
    val color = when {
        isError -> palette.error
        isWarning -> palette.belowTarget
        else -> palette.onSurfaceVariant
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        verticalAlignment = Alignment.Top
    ) {
        if (isError) {
            Icon(
                painterResource(R.drawable.ic_field_error),
                contentDescription = null,
                tint = color,
                modifier = Modifier
                    .padding(top = FuelDimens.gridUnit / 2)
                    .size(FuelDimens.iconInPill)
            )
        }
        if (isWarning && !isError) {
            Icon(
                painterResource(R.drawable.ic_kit_warning),
                contentDescription = stringResource(R.string.kit_field_warning),
                tint = color,
                modifier = Modifier
                    .padding(top = FuelDimens.gridUnit / 2)
                    .size(FuelDimens.iconInPill)
                    .testTag(FuelTextFieldDefaults.WARNING_ICON_TAG)
            )
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}
