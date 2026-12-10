package app.fuel.feature.products

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.ProductType
import app.fuel.data.repository.ProductRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Modèle (produit générique) du type [type] dans [products], `null` s'il n'y en a pas (« Autre », ou base créée
 * avant l'ajout du modèle). Ticket 029, CA3 : il pré-remplit la création d'un produit de ce type.
 */
fun modelFor(type: ProductType, products: List<ProductEntity>): ProductEntity? =
    products.firstOrNull { it.isBuiltIn && it.deletedAt == null && it.type == type }

/**
 * Bibliothèque groupée pour l'affichage : favoris de l'utilisateur, puis ses autres produits, puis les **modèles**
 * (produits génériques, ticket 029 : jamais favoris, même si une ancienne donnée le dit). Chaque groupe est trié par
 * nom (ordre du dépôt).
 *
 * @property loaded `false` tant que la base n'a pas répondu.
 * @property hasOwnProducts l'utilisateur a au moins un produit à lui (favori ou non).
 */
data class ProductListUiState(
    val loaded: Boolean = false,
    val favorites: List<ProductEntity> = emptyList(),
    val own: List<ProductEntity> = emptyList(),
    val builtIn: List<ProductEntity> = emptyList(),
    val hasOwnProducts: Boolean = false
) {
    companion object {
        fun of(products: List<ProductEntity>): ProductListUiState {
            val (builtIn, mine) = products.partition { it.isBuiltIn }
            val (favorites, own) = mine.partition { it.isFavorite }
            return ProductListUiState(
                loaded = true,
                favorites = favorites,
                own = own,
                builtIn = builtIn,
                hasOwnProducts = products.any { !it.isBuiltIn }
            )
        }
    }
}

/** Onglet « Produits » (RAV-1) : liste et favoris. */
class ProductListViewModel(private val repository: ProductRepository) : ViewModel() {
    val state: StateFlow<ProductListUiState> = repository.products
        .map(ProductListUiState::of)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ProductListUiState())

    /** Favori : utilisé par « Proposer un plan » (RAV-2 CA2). Sans effet sur un modèle (ticket 029, CA1). */
    fun setFavorite(id: Long, favorite: Boolean) {
        viewModelScope.launch { repository.setFavorite(id, favorite) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** Mode de l'éditeur. */
enum class EditorMode {
    /** Nouveau produit (éventuellement pré-rempli depuis un produit générique). */
    CREATE,

    /** Modification d'un produit de l'utilisateur. */
    EDIT
}

/**
 * @property form `null` pendant la lecture du produit.
 * @property copiedFromBuiltIn le formulaire est une copie d'un produit générique (qui, lui, ne se modifie pas).
 * @property sourceName nom du produit copié (générique ou « Dupliquer »), `null` hors copie (ticket 027, CA4).
 * @property notFound le produit demandé n'existe pas ou a été supprimé.
 * @property showErrors une tentative d'enregistrement a échoué : les champs obligatoires vides sont signalés
 * (BUG-017). Avant, un champ vide n'est pas mis en rouge.
 * @property writeFailed la dernière écriture en base a échoué (message affiché, l'utilisateur peut réessayer).
 * @property finished enregistrement ou suppression faits : l'écran se ferme.
 * @property deleted la fermeture fait suite à une suppression.
 * @property libraryNames noms des produits non supprimés par identifiant (avertissement de doublon, ticket 027, CA3).
 * @property editedId produit modifié (mode `EDIT`), exclu de la recherche de doublon.
 * @property plannedSessionsUsing séances prévues dont le plan contient le produit modifié (ticket 027, CA4).
 * @property stockReminder ticket 052 : dialogue « Stock non renseigné » affiché (création d'un produit au stock vide).
 * @property focusStock ticket 052 : « Annuler » du dialogue ; l'écran met le focus sur le champ Stock puis le signale.
 */
data class ProductEditorUiState(
    val mode: EditorMode = EditorMode.CREATE,
    val form: ProductForm? = null,
    val savedForm: ProductForm? = null,
    val copiedFromBuiltIn: Boolean = false,
    val sourceName: String? = null,
    val notFound: Boolean = false,
    val showErrors: Boolean = false,
    val saving: Boolean = false,
    val writeFailed: Boolean = false,
    val finished: Boolean = false,
    val deleted: Boolean = false,
    val libraryNames: Map<Long, String> = emptyMap(),
    val editedId: Long? = null,
    val plannedSessionsUsing: Int = 0,
    val stockReminder: Boolean = false,
    val focusStock: Boolean = false
) {
    val hasUnsavedChanges: Boolean get() = form != null && form != savedForm && !finished

    /** Seuls les produits de l'utilisateur se suppriment (les génériques restent toujours disponibles). */
    val canDelete: Boolean get() = mode == EditorMode.EDIT

    /** Un autre produit porte déjà ce nom (casse et espaces ignorés) : avertissement non bloquant (CA3). */
    val nameTaken: Boolean
        get() {
            val name = form?.name?.trim().orEmpty()
            return name.isNotEmpty() &&
                libraryNames.any { (id, other) -> id != editedId && other.trim().equals(name, ignoreCase = true) }
        }
}

/**
 * Création / modification / suppression d'un produit (RAV-1 CA1, CA3).
 *
 * - [productId] renseigné : modification. Un produit **générique** n'est jamais modifié : l'éditeur passe en
 *   création d'une copie pré-remplie (même chose avec [copyFromId]).
 * - Création sans source : formulaire vide du type [initialType] (choisi avant l'éditeur, ticket 029, CA3).
 * - Suppression logique : les séances passées gardent l'instantané du produit (RAV-1 CA3).
 * - La saisie en cours (texte brut) et l'affichage des erreurs sont gardés dans [savedState] : rien n'est perdu
 *   si le système tue le processus (revue 012, point 1).
 */
class ProductEditorViewModel(
    private val repository: ProductRepository,
    private val productId: Long? = null,
    private val copyFromId: Long? = null,
    private val savedState: SavedStateHandle,
    private val initialType: ProductType? = null
) : ViewModel() {
    private val _state = MutableStateFlow(ProductEditorUiState())
    val state: StateFlow<ProductEditorUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            var loaded = load()
            // « Dupliquer » fait avant la mort du processus : on revient sur la copie.
            if (savedState.get<Boolean>(KEY_DUPLICATED) == true) loaded = loaded.duplicated()
            val restored = savedState.get<String>(KEY_FORM)?.let {
                runCatching { PersistenceJson.decodeFromString(ProductForm.serializer(), it) }.getOrNull()
            }
            val ready = if (restored != null && loaded.form != null) {
                // BUG-078 : stock recalé sur la base (relue), pour ne pas réécrire un stock lu avant un décompte.
                loaded.copy(
                    form = restored.rebasedOn(loaded.form),
                    showErrors = savedState.get<Boolean>(KEY_SHOW_ERRORS) == true,
                    stockReminder = savedState.get<Boolean>(KEY_STOCK_REMINDER) == true
                )
            } else {
                loaded
            }
            _state.update { ready.copy(libraryNames = it.libraryNames) }
        }
        // Noms de la bibliothèque, suivis pour l'avertissement de doublon (CA3).
        viewModelScope.launch {
            repository.products.collect { list ->
                _state.update { state -> state.copy(libraryNames = list.associate { it.id to it.name }) }
            }
        }
    }

    private suspend fun load(): ProductEditorUiState {
        val sourceId = productId ?: copyFromId ?: return ProductForm(type = initialType ?: ProductType.GEL).let {
            ProductEditorUiState(form = it, savedForm = it)
        }
        val source = repository.get(sourceId)?.takeIf { it.deletedAt == null }
            ?: return ProductEditorUiState(notFound = true)
        val form = ProductForm.from(source)
        return if (productId != null && !source.isBuiltIn) {
            ProductEditorUiState(
                mode = EditorMode.EDIT,
                form = form,
                savedForm = form,
                editedId = source.id,
                plannedSessionsUsing = repository.plannedSessionsUsing(source.id)
            )
        } else {
            // Copie : nouveau produit de l'utilisateur, hors favoris tant qu'il ne le choisit pas, au nom distinct
            // (CA2). Quitter sans rien changer (simple consultation d'un générique) ne demande pas de confirmation.
            val copy = form.copy(name = ProductForm.copyName(source.name), isFavorite = false, stockText = "")
            ProductEditorUiState(
                mode = EditorMode.CREATE,
                form = copy,
                savedForm = copy,
                copiedFromBuiltIn = source.isBuiltIn,
                sourceName = source.name
            )
        }
    }

    /**
     * Copie d'un produit personnel (CA4) : nouveau produit « Nom (copie) » à partir des valeurs saisies ; les
     * modifications non enregistrées de l'original passent dans la copie (et restent signalées comme telles). Le stock
     * reste celui de l'original : la copie part sans stock, seuil gardé (ticket 049).
     */
    private fun ProductEditorUiState.duplicated(): ProductEditorUiState {
        val saved = savedForm ?: return this
        val current = form ?: return this
        if (mode != EditorMode.EDIT) return this
        val name = ProductForm.copyName(saved.name)
        return copy(
            mode = EditorMode.CREATE,
            form = current.copy(
                name = name,
                isFavorite = false,
                stockText = "",
                stockTyped = false,
                stockDelta = 0.0
            ),
            savedForm = saved.copy(name = name, isFavorite = false, stockText = ""),
            sourceName = saved.name,
            editedId = null,
            plannedSessionsUsing = 0,
            showErrors = false,
            writeFailed = false
        )
    }

    /** « Dupliquer » (CA4) : l'éditeur passe en création d'une copie du produit personnel. */
    fun duplicate() {
        if (_state.value.mode != EditorMode.EDIT || _state.value.saving) return
        _state.update { it.duplicated() }
        savedState[KEY_DUPLICATED] = true
        persist()
    }

    fun edit(transform: (ProductForm) -> ProductForm) {
        _state.update { state -> state.form?.let { state.copy(form = transform(it), writeFailed = false) } ?: state }
        persist()
    }

    private fun persist() {
        val state = _state.value
        state.form?.let { savedState[KEY_FORM] = PersistenceJson.encodeToString(ProductForm.serializer(), it) }
        savedState[KEY_SHOW_ERRORS] = state.showErrors
        savedState[KEY_STOCK_REMINDER] = state.stockReminder
    }

    /**
     * Enregistre si le formulaire est valide ; une valeur hors bornes n'est jamais enregistrée. Sinon, les champs
     * en cause sont signalés. Une erreur d'écriture est affichée et le bouton redevient utilisable.
     *
     * Ticket 052 : à la création (copie comprise) d'un produit dont le stock est laissé vide (jamais une boisson), le
     * dialogue « Stock non renseigné » est d'abord affiché ; « Continuer » ([saveWithoutStock]) enregistre, « Annuler »
     * ([cancelStockReminder]) revient au champ Stock. Pas de rappel à la modification.
     */
    fun save() = save(remindStock = true)

    /** « Continuer » du rappel de stock (ticket 052) : enregistre le produit sans stock (proposé sans limite). */
    fun saveWithoutStock() {
        if (!_state.value.stockReminder) return
        _state.update { it.copy(stockReminder = false) }
        persist()
        save(remindStock = false)
    }

    /** « Annuler » du rappel de stock (ticket 052) : ferme le dialogue et demande le focus sur le champ Stock. */
    fun cancelStockReminder() {
        _state.update { it.copy(stockReminder = false, focusStock = true) }
        persist()
    }

    /** L'écran a mis le focus sur le champ Stock. */
    fun stockFocused() = _state.update { it.copy(focusStock = false) }

    private fun save(remindStock: Boolean) {
        val current = _state.value
        val form = current.form ?: return
        if (current.saving || current.finished) return
        if (!form.isValid) {
            _state.update { it.copy(showErrors = true) }
            persist()
            return
        }
        if (remindStock && current.mode == EditorMode.CREATE && form.stockLeftEmpty) {
            _state.update { it.copy(stockReminder = true) }
            persist()
            return
        }
        _state.update { it.copy(saving = true, writeFailed = false) }
        viewModelScope.launch {
            var done = false
            try {
                when (current.mode) {
                    EditorMode.CREATE -> repository.add(form.toEntity())

                    EditorMode.EDIT -> {
                        // Ticket 049, BUG-078 : produit et stock dans une seule transaction ; le stock n'est écrit que
                        // s'il a été touché, et les boutons ajoutent leur variation à la valeur en base (un décompte
                        // fait pendant que la fiche était ouverte est gardé).
                        val product = form.toEntity(id = productId!!)
                        check(repository.update(product, form.stockChange(current.savedForm))) { "Not updated" }
                    }
                }
                done = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Base indisponible ou produit supprimé entre-temps : message, la saisie est conservée.
            } finally {
                _state.update {
                    if (done) {
                        it.copy(saving = false, savedForm = form, finished = true)
                    } else {
                        it.copy(saving = false, writeFailed = true)
                    }
                }
            }
        }
    }

    /** Suppression logique d'un produit de l'utilisateur (après confirmation par l'écran). */
    fun delete() {
        val current = _state.value
        if (!current.canDelete || current.finished || current.saving) return
        _state.update { it.copy(saving = true, writeFailed = false) }
        viewModelScope.launch {
            var done = false
            try {
                val product = repository.get(productId!!)
                if (product != null && !product.isBuiltIn) repository.delete(product.id)
                done = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Message affiché par l'écran.
            } finally {
                _state.update {
                    if (done) {
                        it.copy(saving = false, finished = true, deleted = true)
                    } else {
                        it.copy(saving = false, writeFailed = true)
                    }
                }
            }
        }
    }

    private companion object {
        const val KEY_FORM = "product_form"
        const val KEY_SHOW_ERRORS = "product_show_errors"
        const val KEY_DUPLICATED = "product_duplicated"
        const val KEY_STOCK_REMINDER = "product_stock_reminder"
    }
}
