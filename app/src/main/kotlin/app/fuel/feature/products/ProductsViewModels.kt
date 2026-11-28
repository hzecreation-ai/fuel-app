package app.fuel.feature.products

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.PersistenceJson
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
 * Bibliothèque groupée pour l'affichage : favoris (tous types), puis produits de l'utilisateur, puis produits
 * génériques non favoris. Chaque groupe est trié par nom (ordre du dépôt).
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
            val (favorites, others) = products.partition { it.isFavorite }
            val (builtIn, own) = others.partition { it.isBuiltIn }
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

    /** Favori : utilisé par « Proposer un plan » (RAV-2 CA2). Permis aussi pour les produits génériques. */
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
 * @property notFound le produit demandé n'existe pas ou a été supprimé.
 * @property showErrors une tentative d'enregistrement a échoué : les champs obligatoires vides sont signalés
 * (BUG-017). Avant, un champ vide n'est pas mis en rouge.
 * @property writeFailed la dernière écriture en base a échoué (message affiché, l'utilisateur peut réessayer).
 * @property finished enregistrement ou suppression faits : l'écran se ferme.
 */
data class ProductEditorUiState(
    val mode: EditorMode = EditorMode.CREATE,
    val form: ProductForm? = null,
    val savedForm: ProductForm? = null,
    val copiedFromBuiltIn: Boolean = false,
    val notFound: Boolean = false,
    val showErrors: Boolean = false,
    val saving: Boolean = false,
    val writeFailed: Boolean = false,
    val finished: Boolean = false
) {
    val hasUnsavedChanges: Boolean get() = form != null && form != savedForm && !finished

    /** Seuls les produits de l'utilisateur se suppriment (les génériques restent toujours disponibles). */
    val canDelete: Boolean get() = mode == EditorMode.EDIT
}

/**
 * Création / modification / suppression d'un produit (RAV-1 CA1, CA3).
 *
 * - [productId] renseigné : modification. Un produit **générique** n'est jamais modifié : l'éditeur passe en
 *   création d'une copie pré-remplie (même chose avec [copyFromId]).
 * - Suppression logique : les séances passées gardent l'instantané du produit (RAV-1 CA3).
 * - La saisie en cours (texte brut) et l'affichage des erreurs sont gardés dans [savedState] : rien n'est perdu
 *   si le système tue le processus (revue 012, point 1).
 */
class ProductEditorViewModel(
    private val repository: ProductRepository,
    private val productId: Long? = null,
    private val copyFromId: Long? = null,
    private val savedState: SavedStateHandle
) : ViewModel() {
    private val _state = MutableStateFlow(ProductEditorUiState())
    val state: StateFlow<ProductEditorUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val loaded = load()
            val restored = savedState.get<String>(KEY_FORM)?.let {
                runCatching { PersistenceJson.decodeFromString(ProductForm.serializer(), it) }.getOrNull()
            }
            _state.value = if (restored != null && loaded.form != null) {
                loaded.copy(form = restored, showErrors = savedState.get<Boolean>(KEY_SHOW_ERRORS) == true)
            } else {
                loaded
            }
        }
    }

    private suspend fun load(): ProductEditorUiState {
        val sourceId =
            productId ?: copyFromId ?: return ProductEditorUiState(form = ProductForm(), savedForm = ProductForm())
        val source = repository.get(sourceId)?.takeIf { it.deletedAt == null }
            ?: return ProductEditorUiState(notFound = true)
        val form = ProductForm.from(source)
        return if (productId != null && !source.isBuiltIn) {
            ProductEditorUiState(mode = EditorMode.EDIT, form = form, savedForm = form)
        } else {
            // Copie : nouveau produit de l'utilisateur, hors favoris tant qu'il ne le choisit pas. Quitter sans
            // rien changer (simple consultation d'un générique) ne demande pas de confirmation.
            val copy = form.copy(isFavorite = false)
            ProductEditorUiState(
                mode = EditorMode.CREATE,
                form = copy,
                savedForm = copy,
                copiedFromBuiltIn = source.isBuiltIn
            )
        }
    }

    fun edit(transform: (ProductForm) -> ProductForm) {
        _state.update { state -> state.form?.let { state.copy(form = transform(it), writeFailed = false) } ?: state }
        persist()
    }

    private fun persist() {
        val state = _state.value
        state.form?.let { savedState[KEY_FORM] = PersistenceJson.encodeToString(ProductForm.serializer(), it) }
        savedState[KEY_SHOW_ERRORS] = state.showErrors
    }

    /**
     * Enregistre si le formulaire est valide ; une valeur hors bornes n'est jamais enregistrée. Sinon, les champs
     * en cause sont signalés. Une erreur d'écriture est affichée et le bouton redevient utilisable.
     */
    fun save() {
        val current = _state.value
        val form = current.form ?: return
        if (current.saving || current.finished) return
        if (!form.isValid) {
            _state.update { it.copy(showErrors = true) }
            persist()
            return
        }
        _state.update { it.copy(saving = true, writeFailed = false) }
        viewModelScope.launch {
            var done = false
            try {
                when (current.mode) {
                    EditorMode.CREATE -> repository.add(form.toEntity())
                    EditorMode.EDIT -> check(repository.update(form.toEntity(id = productId!!))) { "Not updated" }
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
                    if (done) it.copy(saving = false, finished = true) else it.copy(saving = false, writeFailed = true)
                }
            }
        }
    }

    private companion object {
        const val KEY_FORM = "product_form"
        const val KEY_SHOW_ERRORS = "product_show_errors"
    }
}
