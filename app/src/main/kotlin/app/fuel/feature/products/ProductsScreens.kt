package app.fuel.feature.products

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.unit.max
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.Stock
import app.fuel.feature.profile.CheckRow
import app.fuel.ui.components.ActionPair
import app.fuel.ui.components.ActionPairSecondary
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceGroupVariant
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.ErrorBanner
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.FuelNumberField
import app.fuel.ui.components.FuelTextField
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.components.NutrientShape
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.StatusPill
import app.fuel.ui.components.StatusPillState
import app.fuel.ui.components.SubScreen
import app.fuel.ui.components.labelRes
import app.fuel.ui.components.rememberDismissKeyboard
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette

/** Étiquette de test de la liste (défilement jusqu'à un produit dans les tests Compose). */
const val PRODUCT_LIST_TAG: String = "product_list"

/** Champ « En stock » de l'éditeur (ticket 052 : focus après « Annuler » du rappel de stock). */
const val PRODUCT_STOCK_FIELD_TAG: String = "product_stock_field"

/** Forme du nutriment devant une valeur par unité, à 100 % de police (fleur 40 g, arche 500 mL, gemme 350,5 mg). */
private val UnitValueShapeSize = FuelDimens.gridUnit * 3

/** Tirets du contour de la ligne « Crée ton premier produit » (grille de 4 dp). */
private val DashLength = FuelDimens.gridUnit * 2
private val DashGap = FuelDimens.gridUnit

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
 * reçoit le type et le modèle (générique) de ce type pris dans [products], `null` s'il n'y en a pas. Ticket 073 :
 * options en groupe connecté du kit, chacune avec la pastille à la forme du nutriment du type.
 */
@Composable
fun ProductTypeDialog(
    products: List<ProductEntity>,
    onPick: (ProductType, ProductEntity?) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalFuelPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.product_type_choice_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    stringResource(R.string.product_type_choice_help),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
                SegmentedGroup {
                    PRODUCT_TYPES.forEachIndexed { index, type ->
                        val model = modelFor(type, products)
                        SegmentedItem(
                            title = stringResource(type.labelRes()),
                            subtitle = model?.let { stringResource(R.string.product_type_choice_model, it.name) },
                            position = SegmentPosition.of(index, PRODUCT_TYPES.size),
                            leading = {
                                ProductIconBadge(
                                    icon = ProductIcon.defaultFor(type),
                                    accent = null,
                                    contentDescription = null,
                                    size = FuelDimens.nutrientBadgeXSmall,
                                    nutrient = NutrientKit.mainNutrient(type, model?.carbsG ?: 0.0, model?.sodiumMg)
                                )
                            },
                            onClick = { onPick(type, model) }
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            FuelButton(
                text = stringResource(R.string.product_cancel),
                onClick = onDismiss,
                variant = FuelButtonVariant.Text,
                size = FuelButtonSize.Medium
            )
        }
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

/**
 * Liste J (ticket 073, `024-j-specs.md` §3.13) : titre d'onglet et phrase d'aide, puis « Favoris », « Mes produits »
 * et « Modèles » en groupes connectés. On ajoute un produit par le « + » de la barre (ticket 062) ou, tant qu'on n'en
 * a aucun, par la ligne en pointillé « Crée ton premier produit ».
 */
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
    // Ticket 062 : demande de la coque (« + » de la barre) ⇒ choix du type.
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
    val palette = LocalFuelPalette.current
    // Ticket 062 (CA4 du 073) : la dernière ligne n'est pas cachée par la barre flottante.
    LazyColumn(
        contentPadding = PaddingValues(
            start = FuelDimens.screenMargin,
            end = FuelDimens.screenMargin,
            top = FuelDimens.screenMargin,
            bottom = max(FuelDimens.screenMargin, LocalBottomBarClearance.current)
        ),
        modifier = Modifier.fillMaxSize().testTag(PRODUCT_LIST_TAG)
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
                Text(
                    text = stringResource(R.string.products_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = stringResource(R.string.products_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
            }
        }
        if (!state.loaded) return@LazyColumn
        if (state.favorites.isNotEmpty()) {
            sectionHeader(R.string.products_section_favorites)
            productRows(state.favorites, onOpen, onFavoriteChange)
        }
        // « Mes produits » : masqué quand tous les produits de l'utilisateur sont déjà dans les favoris (revue 012, 8).
        if (!state.hasOwnProducts) {
            sectionHeader(R.string.products_section_own)
            item(key = "own_empty") { CreateFirstProductRow(onClick = { choosingType = true }) }
        } else if (state.own.isNotEmpty()) {
            sectionHeader(R.string.products_section_own)
            productRows(state.own, onOpen, onFavoriteChange)
        }
        if (state.builtIn.isNotEmpty()) {
            sectionHeader(R.string.products_section_builtin, help = R.string.products_builtin_help)
            // Ticket 029, CA1 : un modèle ne se met pas en favori (pas d'étoile) ; un appui crée une copie.
            productRows(state.builtIn, onOpen, onFavoriteChange)
        }
    }
}

private fun LazyListScope.sectionHeader(@StringRes title: Int, @StringRes help: Int? = null) {
    item(key = "section_$title") {
        Column(Modifier.padding(bottom = FuelDimens.gridUnit * 2)) {
            SectionHeader(title)
            if (help != null) {
                Text(
                    stringResource(help),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalFuelPalette.current.onSurfaceVariant
                )
            }
        }
    }
}

/** Produits d'une section en groupe connecté (écart de 4 dp, coins selon la place de la ligne). */
private fun LazyListScope.productRows(
    products: List<ProductEntity>,
    onOpen: (ProductEntity) -> Unit,
    onFavoriteChange: (Long, Boolean) -> Unit
) {
    itemsIndexed(products, key = { _, product -> product.id }) { index, product ->
        ProductRow(
            product = product,
            position = SegmentPosition.of(index, products.size),
            onOpen = onOpen,
            onFavoriteChange = onFavoriteChange,
            modifier = if (index > 0) Modifier.padding(top = FuelShapes.gapConnected) else Modifier
        )
    }
}

/**
 * Une ligne : pastille à la forme du nutriment principal, nom (jamais tronqué, CA2), type et précision, valeurs par
 * unité précédées de la forme de leur nutriment, stock si suivi (ticket 049) ; étoile de favori à droite (cible
 * 48 dp, CA1), absente d'un modèle (ticket 029, CA1). Toute la ligne ouvre l'éditeur (une copie pour un modèle).
 */
@Composable
private fun ProductRow(
    product: ProductEntity,
    position: SegmentPosition,
    onOpen: (ProductEntity) -> Unit,
    onFavoriteChange: (Long, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFuelPalette.current
    SegmentedItem(
        position = position,
        modifier = modifier,
        leading = { ProductIconBadge(product, size = FuelDimens.nutrientBadgeSmall) },
        trailing = if (product.isBuiltIn) {
            null
        } else {
            { FavoriteStar(product, onFavoriteChange) }
        },
        onClick = { onOpen(product) }
    ) {
        Text(product.name, style = MaterialTheme.typography.titleSmall)
        Text(
            productDetails(product),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant
        )
        UnitValues(
            ProductListValues.unitValues(product.type, product.carbsG, product.volumeMl, product.sodiumMg)
        )
        // Ticket 049, CA3 : stock sous le produit, « Stock bas » / « Épuisé » en toutes lettres.
        if (!product.isBuiltIn && Stock.tracks(product.type)) {
            StockLine(product.stock, product.stockAlertThreshold)
        }
    }
}

/** « Boisson · glucose:fructose 1:0,8 », « Gel · Modèle », « Gel · 75 mg de caféine ». */
@Composable
private fun productDetails(product: ProductEntity): String {
    val parts = buildList {
        add(stringResource(product.type.labelRes()))
        if (product.isBuiltIn) add(stringResource(R.string.products_builtin_badge))
        product.caffeineMg?.let {
            add(stringResource(R.string.products_detail_caffeine, ProductListValues.format(it)))
        }
        product.fructoseRatio?.let {
            add(stringResource(R.string.products_detail_ratio, ProductForm.formatNumber(it)))
        }
    }
    return parts.joinToString(stringResource(R.string.products_summary_separator))
}

/**
 * Valeurs par unité, chacune précédée de la petite forme de son nutriment (nommée pour l'accessibilité : « Glucides,
 * 40 g »). Elles passent à la ligne entières (espace insécable avant l'unité) : jamais d'ellipse (CA3).
 */
@Composable
private fun UnitValues(values: List<UnitValue>) {
    if (values.isEmpty()) return
    val palette = LocalFuelPalette.current
    // La forme suit la police (12 dp à 100 %, 24 dp à 200 %) : elle reste reconnaissable à côté du chiffre.
    val shapeSize = UnitValueShapeSize * LocalDensity.current.fontScale
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = FuelDimens.gridUnit)
    ) {
        values.forEach { value ->
            val nutrientName = stringResource(value.nutrient.labelRes())
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit + FuelDimens.gridUnit / 2)
            ) {
                Box(
                    Modifier
                        .size(shapeSize)
                        .background(palette.onSurface, NutrientShape.of(value.nutrient))
                        .semantics { contentDescription = nutrientName }
                )
                Text(
                    stringResource(value.unit.labelRes(), value.amount),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@StringRes
private fun UnitValueUnit.labelRes(): Int = when (this) {
    UnitValueUnit.GRAM -> R.string.products_value_g
    UnitValueUnit.MILLILITER -> R.string.products_value_ml
    UnitValueUnit.MILLIGRAM -> R.string.products_value_mg
}

/**
 * Étoile de favori (CA1) : pleine pour un favori, avec la description de l'action (« Retirer des favoris : X » ou
 * « Ajouter aux favoris : X ») ; bascule de 48 dp, l'état coché reste lisible par les tests.
 */
@Composable
private fun FavoriteStar(product: ProductEntity, onFavoriteChange: (Long, Boolean) -> Unit) {
    val palette = LocalFuelPalette.current
    val description = stringResource(
        if (product.isFavorite) R.string.products_favorite_remove else R.string.products_favorite_add,
        product.name
    )
    IconToggleButton(
        checked = product.isFavorite,
        onCheckedChange = { onFavoriteChange(product.id, it) },
        modifier = Modifier
            .size(FuelDimens.minTouchTarget)
            .semantics { contentDescription = description }
    ) {
        Icon(
            painterResource(if (product.isFavorite) R.drawable.ic_star else R.drawable.ic_star_border),
            contentDescription = null,
            tint = if (product.isFavorite) palette.accentText else palette.onSurfaceVariant,
            modifier = Modifier.size(FuelDimens.icon)
        )
    }
}

/** « Mes produits » vide : ligne en pointillé « + Crée ton premier produit », qui ouvre le choix du type. */
@Composable
private fun CreateFirstProductRow(onClick: () -> Unit) {
    val palette = LocalFuelPalette.current
    val shape = FuelShapes.outer
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit * 2),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = FuelDimens.listItemMin)
            .dashedBorder(palette.outline, shape)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = FuelDimens.blockPadding, vertical = FuelDimens.gridUnit * 3)
    ) {
        Icon(
            painterResource(R.drawable.ic_add),
            contentDescription = null,
            tint = palette.accentText,
            modifier = Modifier.size(FuelDimens.icon)
        )
        Text(
            stringResource(R.string.products_empty_own),
            style = MaterialTheme.typography.titleSmall,
            color = palette.accentText
        )
    }
}

/** Contour en tirets de 8 dp séparés de 4, épaisseur d'un trait d'icône (2 dp). */
private fun Modifier.dashedBorder(color: Color, shape: Shape): Modifier = drawBehind {
    val stroke = Stroke(
        width = FuelDimens.iconStroke.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(DashLength.toPx(), DashGap.toPx()))
    )
    val inset = stroke.width / 2
    val outline = shape.createOutline(
        size.copy(width = size.width - stroke.width, height = size.height - stroke.width),
        layoutDirection,
        this
    )
    translate(inset, inset) { drawOutline(outline, color, style = stroke) }
}

/**
 * « 12 en stock », suivi de la pastille « Stock bas » (stock ≤ seuil) ou « Épuisé » (stock à 0, plancher du décompte) :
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
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = FuelDimens.gridUnit)
    ) {
        Text(
            stringResource(R.string.products_stock_count, ProductListValues.format(stock)),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalFuelPalette.current.onSurfaceVariant
        )
        if (badge != null) StatusPill(StatusPillState.Below, stringResource(badge))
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

/** Aperçu de la pastille en tête de l'éditeur (ticket 074, CA3). */
const val PRODUCT_PREVIEW_TAG: String = "product_preview"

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
 * Éditeur J (ticket 074, `024-j-specs.md` §3.13) : aperçu de la pastille en tête, type en choix groupé, champs
 * habillés du kit, paire « Supprimer » (`Danger`, produit existant) + « Enregistrer » flottante au-dessus du clavier.
 * Quitter avec des modifications non enregistrées demande confirmation ; supprimer aussi (RAV-1 CA3). Ticket 052 :
 * rappel « Stock non renseigné » à la création ([ProductEditorUiState.stockReminder]).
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
        ConfirmDialog(
            title = stringResource(R.string.product_unsaved_title),
            text = stringResource(R.string.product_unsaved_text),
            confirmLabel = stringResource(R.string.product_unsaved_discard),
            destructive = false,
            onConfirm = {
                confirmLeave = false
                onBack()
            },
            onDismiss = { confirmLeave = false }
        )
    }
    val form = state.form
    if (confirmDelete && form != null) {
        ConfirmDialog(
            title = stringResource(R.string.product_delete_title, state.savedForm?.name ?: form.name),
            text = stringResource(R.string.product_delete_text),
            confirmLabel = stringResource(R.string.product_delete_confirm),
            destructive = true,
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false }
        )
    }

    if (state.stockReminder) StockReminderDialog(onContinue = onSaveWithoutStock, onCancel = onCancelStockReminder)

    // Ticket 027, CA4 : le titre dit ce que fera l'enregistrement (modifier ce produit ou en créer un nouveau).
    val title = if (state.mode == EditorMode.EDIT) R.string.product_edit_title else R.string.product_new_title
    val copyTitle = state.sourceName?.let { stringResource(R.string.product_copy_title, it) }
    // « Dupliquer » : retour en haut, sur le nom à changer (CA2).
    val scroll = rememberScrollState()
    LaunchedEffect(state.sourceName) { if (state.sourceName != null) scroll.animateScrollTo(0) }
    // BUG-055 : clavier fermé à l'enregistrement (il masque les erreurs).
    val save = {
        dismissKeyboard()
        onSave()
    }
    SubScreen(
        titleRes = title,
        onBack = requestBack,
        scrollState = scroll,
        title = copyTitle,
        // Action flottante seulement une fois le produit chargé (rien à enregistrer avant, ni s'il n'existe plus).
        floatingAction = if (form != null && !state.notFound) {
            { EditorActions(state, onSave = save, onDelete = { confirmDelete = true }) }
        } else {
            null
        }
    ) {
        if (state.notFound) {
            Text(
                stringResource(R.string.product_not_found),
                modifier = Modifier.padding(vertical = FuelDimens.blockPadding)
            )
            return@SubScreen
        }
        if (form == null) return@SubScreen
        ProductPreview(form)
        if (state.copiedFromBuiltIn) {
            InfoBlock(
                variant = InfoBlockVariant.Info,
                text = stringResource(R.string.product_copy_info),
                modifier = Modifier.padding(top = FuelDimens.blockGap)
            )
        }
        if (state.mode == EditorMode.EDIT && state.plannedSessionsUsing > 0) {
            InfoBlock(
                variant = InfoBlockVariant.Info,
                text = pluralStringResource(
                    R.plurals.product_used_in_planned,
                    state.plannedSessionsUsing,
                    state.plannedSessionsUsing
                ),
                modifier = Modifier.padding(top = FuelDimens.blockGap)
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
        // Message seulement après une tentative d'enregistrement : les champs en cause sont alors signalés (BUG-017).
        if (state.showErrors && !form.isValid) {
            ErrorBanner(
                stringResource(R.string.product_fix_errors),
                modifier = Modifier.padding(top = FuelDimens.sectionGap)
            )
        }
        if (state.writeFailed) {
            ErrorBanner(
                stringResource(R.string.product_write_failed),
                modifier = Modifier.padding(top = FuelDimens.sectionGap),
                onRetry = save
            )
        }
        if (state.mode == EditorMode.EDIT) {
            FuelButton(
                text = stringResource(R.string.product_duplicate),
                onClick = onDuplicate,
                variant = FuelButtonVariant.Tonal,
                enabled = !state.saving,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = FuelDimens.sectionGap)
            )
        }
        Spacer(Modifier.height(FuelDimens.blockPadding))
    }
}

/**
 * Paire flottante : « Supprimer le produit » (`Danger`, produit existant seulement) + « Enregistrer » (« Créer le
 * produit » pour une copie). Enregistrer reste disponible avec une saisie invalide (règle du BUG-017) : l'appui signale
 * les champs en cause et n'enregistre rien.
 */
@Composable
private fun EditorActions(state: ProductEditorUiState, onSave: () -> Unit, onDelete: () -> Unit) {
    ActionPair(
        primaryText = stringResource(if (state.sourceName != null) R.string.product_create else R.string.product_save),
        onPrimary = onSave,
        primaryEnabled = !state.saving,
        secondaryText = if (state.canDelete) stringResource(R.string.product_delete) else null,
        onSecondary = onDelete,
        secondary = ActionPairSecondary.Danger
    )
}

/**
 * Aperçu de la pastille (CA3) : forme du nutriment principal ([ProductEditorModel.previewNutrient], qui suit le type et
 * les valeurs saisies), icône et accent choisis. Le nom du nutriment est écrit à côté (la forme n'est jamais seule).
 */
@Composable
private fun ProductPreview(form: ProductForm) {
    val palette = LocalFuelPalette.current
    val nutrient = ProductEditorModel.previewNutrient(form)
    val nutrientName = stringResource(nutrient.labelRes())
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockPadding),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.targetGap)
            .background(palette.surface, FuelShapes.outer)
            .padding(FuelDimens.blockPadding)
    ) {
        ProductIconBadge(
            icon = form.displayIcon,
            accent = form.accent,
            contentDescription = stringResource(R.string.product_preview_description, nutrientName),
            // Grande police : pastille réduite à 56 dp, la place va au texte (comme les badges du kit au-delà de 130 %).
            size = if (NutrientKit.usesInlineLayout(LocalDensity.current.fontScale)) {
                FuelDimens.nutrientBadgeMedium
            } else {
                FuelDimens.nutrientBadgeLarge
            },
            nutrient = nutrient,
            modifier = Modifier.testTag(PRODUCT_PREVIEW_TAG)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
            Text(nutrientName, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.product_preview_help),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
    }
}

/** Boîte de confirmation : « Annuler » en texte ; l'action en `Danger` si elle détruit quelque chose. */
@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    destructive: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            FuelButton(
                text = confirmLabel,
                onClick = onConfirm,
                variant = if (destructive) FuelButtonVariant.Danger else FuelButtonVariant.Text,
                size = FuelButtonSize.Medium
            )
        },
        dismissButton = {
            FuelButton(
                text = stringResource(R.string.product_cancel),
                onClick = onDismiss,
                variant = FuelButtonVariant.Text,
                size = FuelButtonSize.Medium
            )
        }
    )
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
    // Nom vide signalé seulement après une tentative d'enregistrement (BUG-017).
    val nameError = when (form.nameError) {
        ProductFieldError.TOO_LONG -> R.string.product_error_too_long
        ProductFieldError.REQUIRED -> R.string.product_error_required.takeIf { showErrors }
        else -> null
    }
    // Ticket 027, CA3 et BUG-135 : nom déjà pris ⇒ avertissement non bloquant (jaune + icône, champ pas en erreur).
    val nameWarning = if (nameTaken && form.nameError == null) R.string.product_name_taken else null
    FuelTextField(
        value = form.name,
        onValueChange = { text -> onEdit { it.copy(name = text) } },
        label = stringResource(R.string.product_name),
        supportingText = stringResource(nameHelp),
        warning = nameWarning?.let { stringResource(it) },
        error = nameError?.let { stringResource(it) },
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Next
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.sectionGap)
    )

    SectionHeader(R.string.product_type)
    ChoiceGroup(
        options = PRODUCT_TYPES.map { ChoiceOption(it, stringResource(it.labelRes())) },
        selected = form.type,
        onSelect = { type -> if (type != form.type) onEdit { it.withType(type) } },
        variant = ChoiceGroupVariant.Prominent
    )

    // Ticket 029, CA3 : seuls les champs utiles au type sont affichés (ProductTypeFields).
    val fields = form.fields
    SectionHeader(R.string.product_values)
    Text(
        stringResource(if (isDrink) R.string.product_values_drink else R.string.product_values_per_unit),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant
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
        ChoiceGroup(
            options = DrinkBasis.entries.map { basis ->
                ChoiceOption(
                    basis,
                    stringResource(
                        if (basis == DrinkBasis.PER_LITER) {
                            R.string.product_basis_per_liter
                        } else {
                            R.string.product_basis_per_container
                        }
                    )
                )
            },
            selected = form.drinkBasis,
            onSelect = { basis -> if (basis != form.drinkBasis) onEdit { it.withDrinkBasis(basis) } },
            modifier = Modifier.padding(top = FuelDimens.blockGap)
        )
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
            // Glucides vides : aide « Obligatoire » en gris, en erreur après une tentative d'enregistrement.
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
            modifier = Modifier.padding(top = FuelDimens.targetGap)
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
    // Ticket 032 : icône et couleur, pour reconnaître le produit d'un coup d'œil (forme du nutriment de l'aperçu).
    ProductIconFields(form, onEdit, nutrient = ProductEditorModel.previewNutrient(form))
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
            FuelButton(
                text = stringResource(R.string.product_stock_reminder_continue),
                onClick = onContinue,
                variant = FuelButtonVariant.Text,
                size = FuelButtonSize.Medium
            )
        },
        dismissButton = {
            FuelButton(
                text = stringResource(R.string.product_cancel),
                onClick = onCancel,
                variant = FuelButtonVariant.Text,
                size = FuelButtonSize.Medium
            )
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
    SectionHeader(R.string.product_stock_section)
    Text(
        stringResource(R.string.product_stock_intro),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant
    )
    DecimalField(
        value = form.stockText,
        onValueChange = { text -> onEdit { it.withStockText(text) } },
        labelRes = R.string.product_stock,
        helpRes = R.string.product_stock_help,
        error = form.stockError,
        rangeErrorRes = R.string.product_error_stock_range,
        modifier = Modifier.focusRequester(stockFocus).testTag(PRODUCT_STOCK_FIELD_TAG)
    )
    // Groupe connecté (écart de 4 dp). −1 inactif sur un produit non suivi ou à 0 ; +1 et « + N » inactifs au
    // plafond (ticket 049). Trois boutons courts : ils tiennent côte à côte même à 200 %.
    Row(
        horizontalArrangement = Arrangement.spacedBy(FuelShapes.gapConnected),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.blockGap)
    ) {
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

/** Bouton rapide du stock : tonal, ≥ 48 dp, libellé d'accessibilité explicite (« Ajouter une unité au stock »). */
@Composable
private fun StockButton(
    @StringRes text: Int,
    @StringRes label: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val description = stringResource(label)
    FuelButton(
        text = stringResource(text),
        onClick = onClick,
        variant = FuelButtonVariant.Tonal,
        size = FuelButtonSize.Medium,
        enabled = enabled,
        modifier = modifier.semantics { contentDescription = description }
    )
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
            FuelNumberField(
                value = text,
                onValueChange = { text = it },
                label = stringResource(R.string.product_stock_add_field),
                supportingText = stringResource(R.string.product_stock_add_help),
                error = if (tooMuch) {
                    stringResource(R.string.product_stock_add_too_much, ProductForm.formatNumber(room))
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { quantity?.let(onAdd) }),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            FuelButton(
                text = stringResource(R.string.product_stock_add_confirm),
                onClick = { quantity?.let(onAdd) },
                enabled = quantity != null,
                variant = FuelButtonVariant.Text,
                size = FuelButtonSize.Medium
            )
        },
        dismissButton = {
            FuelButton(
                text = stringResource(R.string.product_cancel),
                onClick = onDismiss,
                variant = FuelButtonVariant.Text,
                size = FuelButtonSize.Medium
            )
        }
    )
}

/**
 * Champ décimal du kit (clavier numérique, virgule acceptée) : aide dessous, ou erreur (contour, icône et phrase,
 * CA1). [showRequired] : afficher en erreur un champ obligatoire vide ou une boisson sans volume.
 */
@Composable
private fun DecimalField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes labelRes: Int,
    @StringRes helpRes: Int,
    error: ProductFieldError?,
    @StringRes rangeErrorRes: Int,
    modifier: Modifier = Modifier,
    showRequired: Boolean = true,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {}
) {
    val errorRes = ProductEditorModel.errorRes(error, rangeErrorRes, showRequired)
    FuelNumberField(
        value = value,
        onValueChange = onValueChange,
        label = stringResource(labelRes),
        supportingText = stringResource(helpRes),
        error = errorRes?.let { stringResource(it) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.blockGap)
    )
}
