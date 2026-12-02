package app.fuel.feature.products

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.Stock
import app.fuel.feature.profile.CheckRow
import app.fuel.feature.profile.ChoiceRow
import app.fuel.feature.profile.SectionTitle
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.SubScreen
import app.fuel.ui.components.rememberDismissKeyboard
import app.fuel.ui.theme.LocalFuelPalette

/** Étiquette de test de la liste (défilement jusqu'à un produit dans les tests Compose). */
const val PRODUCT_LIST_TAG: String = "product_list"

/** Champ « En stock » de l'éditeur (ticket 052 : focus après « Annuler » du rappel de stock). */
const val PRODUCT_STOCK_FIELD_TAG: String = "product_stock_field"

@StringRes
fun ProductType.labelRes(): Int = when (this) {
    ProductType.GEL -> R.string.product_type_gel
    ProductType.BAR -> R.string.product_type_bar
    ProductType.DRINK -> R.string.product_type_drink
    ProductType.FOOD -> R.string.product_type_food
    ProductType.HOMEMADE_GEL -> R.string.product_type_homemade_gel
    ProductType.OTHER -> R.string.product_type_other
    ProductType.SALT_TABLET -> R.string.product_type_salt_tablet
}

/**
 * Choix du type d'un nouveau produit (ticket 029, CA3) : Gel, Barre, Boisson, Pastille de sel, Autre. [onPick]
 * reçoit le type et le modèle (générique) de ce type pris dans [products], `null` s'il n'y en a pas.
 */
@Composable
fun ProductTypeDialog(
    products: List<ProductEntity>,
    onPick: (ProductType, ProductEntity?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.product_type_choice_title)) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.product_type_choice_help), style = MaterialTheme.typography.bodyMedium)
                PRODUCT_TYPES.forEach { type ->
                    val model = modelFor(type, products)
                    ChoiceRow(
                        label = stringResource(type.labelRes()),
                        supporting = model?.let { stringResource(R.string.product_type_choice_model, it.name) },
                        selected = false,
                        onClick = { onPick(type, model) }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.product_cancel)) } }
    )
}

// ---------------------------------------------------------------------------------------------------------------
// Liste (racine de l'onglet « Produits »)
// ---------------------------------------------------------------------------------------------------------------

/**
 * Onglet « Produits » relié à son ViewModel. [onOpen] reçoit le produit touché ; [onAdd] crée un produit du type
 * choisi, à partir du modèle de ce type s'il existe (ticket 029, CA3). [typeChoiceRequested] : la coque demande le
 * choix du type (« + » de la barre, ticket 062), acquitté par [onTypeChoiceHandled].
 */
@Composable
fun ProductListRoute(
    viewModel: ProductListViewModel,
    onAdd: (ProductType, ProductEntity?) -> Unit,
    onOpen: (ProductEntity) -> Unit,
    typeChoiceRequested: Boolean = false,
    onTypeChoiceHandled: () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ProductListContent(
        state = state,
        onAdd = onAdd,
        onOpen = onOpen,
        onFavoriteChange = viewModel::setFavorite,
        typeChoiceRequested = typeChoiceRequested,
        onTypeChoiceHandled = onTypeChoiceHandled
    )
}

@Composable
fun ProductListContent(
    state: ProductListUiState,
    onAdd: (ProductType, ProductEntity?) -> Unit,
    onOpen: (ProductEntity) -> Unit,
    onFavoriteChange: (Long, Boolean) -> Unit,
    typeChoiceRequested: Boolean = false,
    onTypeChoiceHandled: () -> Unit = {}
) {
    var choosingType by rememberSaveable { mutableStateOf(false) }
    // Ticket 062 : demande de la coque (« + » de la barre) ⇒ même choix du type que « Ajouter un produit ».
    LaunchedEffect(typeChoiceRequested) {
        if (typeChoiceRequested) {
            choosingType = true
            onTypeChoiceHandled()
        }
    }
    if (choosingType) {
        ProductTypeDialog(
            products = state.builtIn,
            onPick = { type, model ->
                choosingType = false
                onAdd(type, model)
            },
            onDismiss = { choosingType = false }
        )
    }
    // Ticket 062 : la fin de la liste n'est pas cachée par la barre flottante.
    LazyColumn(
        contentPadding = PaddingValues(bottom = LocalBottomBarClearance.current),
        modifier = Modifier.fillMaxSize().testTag(PRODUCT_LIST_TAG)
    ) {
        item {
            Text(
                text = stringResource(R.string.products_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp)
                    .semantics { heading() }
            )
            Text(
                text = stringResource(R.string.products_intro),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Button(
                onClick = { choosingType = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.products_add))
            }
        }
        if (!state.loaded) return@LazyColumn
        if (state.favorites.isNotEmpty()) {
            item { ListSection(R.string.products_section_favorites) }
            items(state.favorites, key = { it.id }) { ProductRow(it, onOpen, onFavoriteChange) }
        }
        // « Mes produits » : masqué quand tous les produits de l'utilisateur sont déjà dans les favoris (revue 012, 8).
        if (!state.hasOwnProducts) {
            item {
                ListSection(R.string.products_section_own)
                Text(
                    stringResource(R.string.products_empty_own),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        } else if (state.own.isNotEmpty()) {
            item { ListSection(R.string.products_section_own) }
            items(state.own, key = { it.id }) { ProductRow(it, onOpen, onFavoriteChange) }
        }
        if (state.builtIn.isNotEmpty()) {
            item {
                ListSection(R.string.products_section_builtin)
                Text(
                    stringResource(R.string.products_builtin_help),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            // Ticket 029, CA1 : un modèle ne se met pas en favori (pas d'étoile).
            items(state.builtIn, key = { it.id }) { ProductRow(it, onOpen, onFavoriteChange) }
        }
    }
}

@Composable
private fun ListSection(@StringRes title: Int) {
    Text(
        text = stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)
            .semantics { heading() }
    )
}

/**
 * Une ligne : nom, type (et « Modèle »), résumé des valeurs. Toute la ligne ouvre l'éditeur (≥ 56 dp) ;
 * l'étoile est une cible séparée de 48 dp, au libellé fixe « Favori : X » ; TalkBack ajoute l'état coché / non
 * coché de la bascule (une seule annonce de l'état, revue 012 point 7). Un modèle (générique) n'a pas d'étoile
 * (ticket 029, CA1).
 */
@Composable
private fun ProductRow(
    product: ProductEntity,
    onOpen: (ProductEntity) -> Unit,
    onFavoriteChange: (Long, Boolean) -> Unit
) {
    val typeLabel = stringResource(product.type.labelRes())
    val badge = stringResource(R.string.products_builtin_badge)
    val overline = if (product.isBuiltIn) "$typeLabel · $badge" else typeLabel
    val favoriteDescription = stringResource(R.string.products_favorite_label, product.name)
    ListItem(
        leadingContent = { ProductIconBadge(product) },
        overlineContent = { Text(overline) },
        headlineContent = { Text(product.name) },
        supportingContent = {
            Column {
                Text(productSummary(product))
                // Ticket 049, CA3 : stock sous le produit, « Stock bas » / « Épuisé » en toutes lettres.
                if (!product.isBuiltIn && Stock.tracks(product.type)) {
                    StockLine(product.stock, product.stockAlertThreshold)
                }
            }
        },
        trailingContent = {
            if (!product.isBuiltIn) {
                IconToggleButton(
                    checked = product.isFavorite,
                    onCheckedChange = { onFavoriteChange(product.id, it) },
                    modifier = Modifier.semantics { contentDescription = favoriteDescription }
                ) {
                    Icon(
                        painterResource(if (product.isFavorite) R.drawable.ic_star else R.drawable.ic_star_border),
                        contentDescription = null,
                        tint = if (product.isFavorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        },
        modifier = Modifier
            .heightIn(min = 56.dp)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(
                    if (product.isBuiltIn) R.string.products_open_copy else R.string.products_open_edit
                ),
                onClick = { onOpen(product) }
            )
    )
    HorizontalDivider()
}

/**
 * « 12 en stock », suivi du badge « Stock bas » (stock ≤ seuil) ou « Épuisé » (stock à 0, plancher du décompte) :
 * la couleur n'est jamais seule, le mot est toujours écrit (ticket 049, CA3–CA4). Rien si le stock n'est pas suivi.
 */
@Composable
fun StockLine(stock: Double?, threshold: Double?) {
    if (stock == null) return
    val badge = when {
        Stock.isEmpty(stock) -> R.string.products_stock_empty
        Stock.isLow(stock, threshold) -> R.string.products_stock_low
        else -> null
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 4.dp)
    ) {
        Text(
            stringResource(R.string.products_stock_count, ProductForm.formatNumber(stock)),
            style = MaterialTheme.typography.bodyMedium
        )
        if (badge != null) {
            val palette = LocalFuelPalette.current
            Text(
                stringResource(badge),
                style = MaterialTheme.typography.labelLarge,
                color = palette.belowTarget,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.belowTargetContainer)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

/** « 25 g de glucides · 500 mL · 200 mg de sodium · 50 mg de caféine · glucose:fructose 1:0,8 ». */
@Composable
fun productSummary(product: ProductEntity): String = productSummary(ProductSnapshot.of(product))

/** Même résumé pour un élément de plan (instantané du produit), dans la composition du ravito (ticket 027, CA1). */
@Composable
fun productSummary(product: ProductSnapshot): String {
    val parts = buildList {
        add(stringResource(R.string.products_summary_carbs, ProductForm.formatNumber(product.carbsG)))
        product.volumeMl?.let { add(stringResource(R.string.products_summary_volume, ProductForm.formatNumber(it))) }
        product.sodiumMg?.let { add(stringResource(R.string.products_summary_sodium, ProductForm.formatNumber(it))) }
        product.caffeineMg?.let {
            add(stringResource(R.string.products_summary_caffeine, ProductForm.formatNumber(it)))
        }
        product.fructoseRatio?.let {
            add(stringResource(R.string.products_summary_ratio, ProductForm.formatNumber(it)))
        }
    }
    return parts.joinToString(stringResource(R.string.products_summary_separator))
}

// ---------------------------------------------------------------------------------------------------------------
// Éditeur (sous-écran de l'onglet)
// ---------------------------------------------------------------------------------------------------------------

/**
 * Éditeur relié à son ViewModel ; [onExit] ferme l'écran (après enregistrement, suppression ou retour).
 * Pas de barre d'onglets sur l'éditeur (ticket 062) : on n'en sort que par le retour, protégé ci-dessous.
 */
@Composable
fun ProductEditorRoute(viewModel: ProductEditorViewModel, onExit: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val savedMessage = stringResource(
        if (state.mode == EditorMode.EDIT) R.string.product_updated else R.string.product_created
    )
    LaunchedEffect(state.finished) {
        if (!state.finished) return@LaunchedEffect
        // Ticket 027, CA4 : ce qui a été fait (produit modifié ou nouveau produit).
        if (!state.deleted) Toast.makeText(context, savedMessage, Toast.LENGTH_SHORT).show()
        onExit()
    }
    ProductEditorContent(
        state = state,
        onEdit = viewModel::edit,
        onSave = viewModel::save,
        onDuplicate = viewModel::duplicate,
        onDelete = viewModel::delete,
        onBack = onExit,
        onSaveWithoutStock = viewModel::saveWithoutStock,
        onCancelStockReminder = viewModel::cancelStockReminder,
        onStockFocused = viewModel::stockFocused
    )
}

/**
 * Éditeur sans état. Quitter avec des modifications non enregistrées demande confirmation ; supprimer aussi
 * (RAV-1 CA3). Ticket 052 : rappel « Stock non renseigné » à la création ([ProductEditorUiState.stockReminder]).
 */
@Composable
fun ProductEditorContent(
    state: ProductEditorUiState,
    onEdit: ((ProductForm) -> ProductForm) -> Unit,
    onSave: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
    onSaveWithoutStock: () -> Unit = {},
    onCancelStockReminder: () -> Unit = {},
    onStockFocused: () -> Unit = {}
) {
    val dismissKeyboard = rememberDismissKeyboard()
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val requestBack = { if (state.hasUnsavedChanges) confirmLeave = true else onBack() }
    BackHandler(enabled = state.hasUnsavedChanges) { confirmLeave = true }

    if (confirmLeave && state.hasUnsavedChanges) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.product_unsaved_title)) },
            text = { Text(stringResource(R.string.product_unsaved_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onBack()
                }) { Text(stringResource(R.string.product_unsaved_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.product_cancel)) }
            }
        )
    }
    val form = state.form
    if (confirmDelete && form != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.product_delete_title, state.savedForm?.name ?: form.name)) },
            text = { Text(stringResource(R.string.product_delete_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.product_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.product_cancel)) }
            }
        )
    }

    if (state.stockReminder) StockReminderDialog(onContinue = onSaveWithoutStock, onCancel = onCancelStockReminder)

    // Ticket 027, CA4 : le titre dit ce que fera l'enregistrement (modifier ce produit ou en créer un nouveau).
    val title = if (state.mode == EditorMode.EDIT) R.string.product_edit_title else R.string.product_new_title
    val copyTitle = state.sourceName?.let { stringResource(R.string.product_copy_title, it) }
    // « Dupliquer » : retour en haut, sur le nom à changer (CA2).
    val scroll = rememberScrollState()
    LaunchedEffect(state.sourceName) { if (state.sourceName != null) scroll.animateScrollTo(0) }
    SubScreen(titleRes = title, onBack = requestBack, scrollState = scroll, title = copyTitle) {
        if (state.notFound) {
            Text(stringResource(R.string.product_not_found), modifier = Modifier.padding(vertical = 16.dp))
            return@SubScreen
        }
        if (form == null) return@SubScreen
        if (state.copiedFromBuiltIn) {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(stringResource(R.string.product_copy_info), modifier = Modifier.padding(16.dp))
            }
        }
        if (state.mode == EditorMode.EDIT && state.plannedSessionsUsing > 0) {
            Text(
                pluralStringResource(
                    R.plurals.product_used_in_planned,
                    state.plannedSessionsUsing,
                    state.plannedSessionsUsing
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        ProductFields(
            form,
            showErrors = state.showErrors,
            onEdit = onEdit,
            nameHelp = if (state.sourceName != null) R.string.product_name_help_copy else R.string.product_name_help,
            nameTaken = state.nameTaken,
            focusStock = state.focusStock,
            onStockFocused = onStockFocused
        )
        // Message seulement après une tentative d'enregistrement : les champs en cause sont alors en rouge (BUG-017).
        if (state.showErrors && !form.isValid) {
            Text(
                stringResource(R.string.product_fix_errors),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
        if (state.writeFailed) {
            Text(
                stringResource(R.string.product_write_failed),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
        Button(
            // BUG-055 : clavier fermé à l'enregistrement (il masque la barre d'onglets et les erreurs).
            onClick = {
                dismissKeyboard()
                onSave()
            },
            enabled = !state.saving,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
                .heightIn(min = 48.dp)
        ) {
            Text(stringResource(if (state.sourceName != null) R.string.product_create else R.string.product_save))
        }
        if (state.mode == EditorMode.EDIT) {
            OutlinedButton(
                onClick = onDuplicate,
                enabled = !state.saving,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.product_duplicate))
            }
        }
        if (state.canDelete) {
            OutlinedButton(
                onClick = { confirmDelete = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.product_delete))
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ProductFields(
    form: ProductForm,
    showErrors: Boolean,
    onEdit: ((ProductForm) -> ProductForm) -> Unit,
    @StringRes nameHelp: Int = R.string.product_name_help,
    nameTaken: Boolean = false,
    focusStock: Boolean = false,
    onStockFocused: () -> Unit = {}
) {
    val isDrink = form.type == ProductType.DRINK
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = form.name,
        onValueChange = { text -> onEdit { it.copy(name = text) } },
        label = { Text(stringResource(R.string.product_name)) },
        supportingText = {
            // Ticket 027, CA3 : nom déjà pris ⇒ avertissement non bloquant (le champ n'est pas en erreur).
            val warning = nameTaken && form.nameError == null
            Text(
                stringResource(
                    when (form.nameError) {
                        ProductFieldError.REQUIRED -> if (showErrors) R.string.product_error_required else nameHelp
                        ProductFieldError.TOO_LONG -> R.string.product_error_too_long
                        else -> if (warning) R.string.product_name_taken else nameHelp
                    }
                ),
                color = if (warning) MaterialTheme.colorScheme.error else Color.Unspecified
            )
        },
        // Nom vide en rouge seulement après une tentative d'enregistrement (BUG-017).
        isError = form.nameError == ProductFieldError.TOO_LONG || (showErrors && form.nameError != null),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Next
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    )

    SectionTitle(R.string.product_type)
    Column(Modifier.selectableGroup()) {
        PRODUCT_TYPES.forEach { type ->
            ChoiceRow(
                label = stringResource(type.labelRes()),
                selected = form.type == type,
                onClick = { onEdit { it.withType(type) } }
            )
        }
    }

    // Ticket 029, CA3 : seuls les champs utiles au type sont affichés (ProductTypeFields).
    val fields = form.fields
    SectionTitle(R.string.product_values)
    Text(
        stringResource(if (isDrink) R.string.product_values_drink else R.string.product_values_per_unit),
        style = MaterialTheme.typography.bodyMedium
    )
    // Boisson : volume du contenant d'abord (obligatoire, libellé sans « facultatif », BUG-017), puis la base.
    val volumeField: @Composable () -> Unit = {
        DecimalField(
            value = form.volumeText,
            onValueChange = { text -> onEdit { it.copy(volumeText = text) } },
            labelRes = if (isDrink) R.string.product_volume_drink else R.string.product_volume,
            helpRes = if (isDrink) R.string.product_volume_help_drink else R.string.product_volume_help,
            error = form.volumeError,
            rangeErrorRes = R.string.product_error_volume_range,
            showRequired = showErrors || form.volumeText.isNotBlank()
        )
    }
    if (isDrink) {
        volumeField()
        Column(Modifier.selectableGroup()) {
            DrinkBasis.entries.forEach { basis ->
                ChoiceRow(
                    label = stringResource(
                        if (basis == DrinkBasis.PER_LITER) {
                            R.string.product_basis_per_liter
                        } else {
                            R.string.product_basis_per_container
                        }
                    ),
                    selected = form.drinkBasis == basis,
                    onClick = { onEdit { it.withDrinkBasis(basis) } }
                )
            }
        }
    }
    if (fields.carbsRequired) {
        DecimalField(
            value = form.carbsText,
            onValueChange = { text -> onEdit { it.copy(carbsText = text) } },
            labelRes = when {
                form.perLiter -> R.string.product_carbs_per_liter
                isDrink -> R.string.product_carbs_per_container
                else -> R.string.product_carbs
            },
            helpRes = if (form.perLiter) R.string.product_per_liter_help else R.string.product_carbs_help,
            error = form.carbsError,
            rangeErrorRes = if (form.perLiter) {
                R.string.product_error_carbs_range_container
            } else {
                R.string.product_error_carbs_range
            },
            // Glucides vides : aide « Obligatoire » en gris, en rouge après une tentative d'enregistrement.
            showRequired = showErrors
        )
    }
    if (fields.volume && !isDrink) volumeField()
    DecimalField(
        value = form.sodiumText,
        onValueChange = { text -> onEdit { it.copy(sodiumText = text) } },
        labelRes = when {
            fields.sodiumRequired -> R.string.product_sodium_required
            form.perLiter -> R.string.product_sodium_per_liter
            isDrink -> R.string.product_sodium_per_container
            else -> R.string.product_sodium
        },
        helpRes = if (form.perLiter) R.string.product_per_liter_help else R.string.product_sodium_help,
        error = form.sodiumError,
        rangeErrorRes = if (form.perLiter) {
            R.string.product_error_sodium_range_container
        } else {
            R.string.product_error_sodium_range
        },
        showRequired = showErrors,
        imeAction = if (fields.caffeine || fields.fructoseRatio) ImeAction.Next else ImeAction.Done,
        onDone = { focusManager.clearFocus() }
    )
    // Par litre : aperçu de ce qui sera enregistré pour le contenant.
    val carbsPerContainer = form.carbsPerContainer
    if (form.perLiter && carbsPerContainer != null) {
        Text(
            stringResource(
                R.string.product_per_container_preview,
                ProductForm.formatNumber(carbsPerContainer),
                ProductForm.formatNumber(form.sodiumPerContainer ?: 0.0)
            ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
    if (fields.caffeine) {
        DecimalField(
            value = form.caffeineText,
            onValueChange = { text -> onEdit { it.copy(caffeineText = text) } },
            labelRes = R.string.product_caffeine,
            helpRes = R.string.product_caffeine_help,
            error = form.caffeineError,
            rangeErrorRes = R.string.product_error_caffeine_range,
            imeAction = if (fields.fructoseRatio) ImeAction.Next else ImeAction.Done,
            onDone = { focusManager.clearFocus() }
        )
    }
    if (fields.fructoseRatio) {
        DecimalField(
            value = form.fructoseRatioText,
            onValueChange = { text -> onEdit { it.copy(fructoseRatioText = text) } },
            labelRes = R.string.product_ratio,
            helpRes = R.string.product_ratio_help,
            error = form.fructoseRatioError,
            rangeErrorRes = R.string.product_error_ratio_range,
            imeAction = ImeAction.Done,
            onDone = { focusManager.clearFocus() }
        )
    }
    // Ticket 032 : icône et couleur, pour reconnaître le produit d'un coup d'œil.
    ProductIconFields(form, onEdit)
    CheckRow(
        label = stringResource(R.string.product_favorite),
        supporting = stringResource(R.string.product_favorite_help),
        checked = form.isFavorite,
        onCheckedChange = { checked -> onEdit { it.copy(isFavorite = checked) } }
    )
    // Décision du porteur (ticket 049) : pas de stock pour une boisson.
    if (form.tracksStock) StockFields(form, onEdit, focusStock, onStockFocused)
}

/**
 * Ticket 052 : rappel à la création d'un produit dont le stock est laissé vide. « Continuer » enregistre sans stock,
 * « Annuler » (ou retour) revient au champ Stock. Boutons d'au moins 48 dp.
 */
@Composable
private fun StockReminderDialog(onContinue: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        text = { Text(stringResource(R.string.product_stock_reminder_text)) },
        confirmButton = {
            TextButton(onClick = onContinue, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.product_stock_reminder_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.product_cancel))
            }
        }
    )
}

/**
 * Stock et seuil d'alerte (ticket 049, CA1–CA2), avec les boutons rapides −1, +1 et « + N » (réception d'un achat) ;
 * ils modifient la saisie, enregistrée avec le reste du produit.
 */
@Composable
private fun StockFields(
    form: ProductForm,
    onEdit: ((ProductForm) -> ProductForm) -> Unit,
    focusStock: Boolean,
    onStockFocused: () -> Unit
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    // Ticket 052 : « Annuler » du rappel de stock met le focus sur le champ (il défile alors jusqu'à lui).
    val stockFocus = remember { FocusRequester() }
    LaunchedEffect(focusStock) {
        if (!focusStock) return@LaunchedEffect
        stockFocus.requestFocus()
        onStockFocused()
    }
    if (adding) {
        StockAddDialog(
            room = form.stockRoom,
            onAdd = { quantity ->
                adding = false
                onEdit { it.withStockDelta(quantity) }
            },
            onDismiss = { adding = false }
        )
    }
    SectionTitle(R.string.product_stock_section)
    Text(stringResource(R.string.product_stock_intro), style = MaterialTheme.typography.bodyMedium)
    DecimalField(
        value = form.stockText,
        onValueChange = { text -> onEdit { it.withStockText(text) } },
        labelRes = R.string.product_stock,
        helpRes = R.string.product_stock_help,
        error = form.stockError,
        rangeErrorRes = R.string.product_error_stock_range,
        modifier = Modifier.focusRequester(stockFocus).testTag(PRODUCT_STOCK_FIELD_TAG)
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
    ) {
        // −1 inactif sur un produit non suivi ou à 0 ; +1 et « + N » inactifs au plafond (ticket 049).
        val canAdd = form.stockRoom > 0.0
        StockButton(
            R.string.product_stock_minus,
            R.string.product_stock_minus_label,
            enabled = form.canRemoveStock,
            modifier = Modifier.weight(1f)
        ) {
            onEdit { it.withStockDelta(-1.0) }
        }
        StockButton(R.string.product_stock_plus, R.string.product_stock_plus_label, canAdd, Modifier.weight(1f)) {
            onEdit { it.withStockDelta(1.0) }
        }
        StockButton(R.string.product_stock_add, R.string.product_stock_add_label, canAdd, Modifier.weight(1f)) {
            adding = true
        }
    }
    DecimalField(
        value = form.stockThresholdText,
        onValueChange = { text -> onEdit { it.copy(stockThresholdText = text) } },
        labelRes = R.string.product_stock_threshold,
        helpRes = R.string.product_stock_threshold_help,
        error = form.stockThresholdError,
        rangeErrorRes = R.string.product_error_stock_range,
        imeAction = ImeAction.Done
    )
}

/** Bouton rapide du stock : ≥ 48 dp, libellé d'accessibilité explicite (« Ajouter une unité au stock »). */
@Composable
private fun StockButton(
    @StringRes text: Int,
    @StringRes label: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val description = stringResource(label)
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description }
    ) {
        Text(stringResource(text))
    }
}

/**
 * « + N » : quantité reçue (> 0), ajoutée au stock. Au-delà de la place restante [room] (plafond de 10 000), un message
 * le dit et « Ajouter » reste inactif : la quantité n'est jamais ramenée au plafond en silence.
 */
@Composable
private fun StockAddDialog(room: Double, onAdd: (Double) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val parsed = ProductForm.parse(text, 0.0..Double.MAX_VALUE).value?.takeIf { it > 0.0 }
    val tooMuch = parsed != null && parsed > room
    val quantity = parsed?.takeIf { !tooMuch }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.product_stock_add_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.product_stock_add_field)) },
                supportingText = {
                    Text(
                        if (tooMuch) {
                            stringResource(R.string.product_stock_add_too_much, ProductForm.formatNumber(room))
                        } else {
                            stringResource(R.string.product_stock_add_help)
                        }
                    )
                },
                isError = tooMuch,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { quantity?.let(onAdd) }),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { quantity?.let(onAdd) }, enabled = quantity != null) {
                Text(stringResource(R.string.product_stock_add_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.product_cancel)) } }
    )
}

/**
 * Champ décimal (clavier numérique, virgule acceptée). [showRequired] : afficher en erreur un champ obligatoire
 * vide ou une boisson sans volume.
 */
@Composable
private fun DecimalField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes labelRes: Int,
    @StringRes helpRes: Int,
    error: ProductFieldError?,
    @StringRes rangeErrorRes: Int,
    showRequired: Boolean = true,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val visibleError = when (error) {
        ProductFieldError.REQUIRED, ProductFieldError.DRINK_VOLUME_REQUIRED -> error.takeIf { showRequired }
        else -> error
    }
    val supporting = when (visibleError) {
        null -> helpRes
        ProductFieldError.NOT_A_NUMBER -> R.string.product_error_number
        ProductFieldError.OUT_OF_RANGE -> rangeErrorRes
        ProductFieldError.REQUIRED -> R.string.product_error_required
        ProductFieldError.DRINK_VOLUME_REQUIRED -> R.string.product_error_volume_drink
        ProductFieldError.TOO_LONG -> R.string.product_error_too_long
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(labelRes)) },
        supportingText = { Text(stringResource(supporting)) },
        isError = visibleError != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    )
}
