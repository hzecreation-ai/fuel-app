package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.EDITABLE_SESSION_STATUSES
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.HomemadeGelCalculator
import app.fuel.engine.composition.HomemadeGelInput
import app.fuel.engine.composition.HomemadeGelResult
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.PlanEvaluation
import app.fuel.engine.composition.ProposalIssue
import app.fuel.feature.products.ProductForm
import app.fuel.feature.products.ProductLimits
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** Saisie de l'outil « gels maison » (RAV-3), texte brut. */
@Serializable
data class HomemadeGelForm(
    val countText: String = "4",
    val carbsPerGelText: String = "25",
    val sodiumPerGelText: String = ""
)

/**
 * Message ponctuel affiché par l'écran (snackbar), puis consommé ; ses nombres sont dans
 * [FuelingUiState.messageCount] / [FuelingUiState.messageSkipped].
 */
enum class FuelingMessage {
    PLAN_SAVED,
    TEMPLATE_SAVED,

    /** Modèle appliqué ; `messageSkipped` produits ignorés (supprimés), `messageCount` gels maison retirés (M3). */
    TEMPLATE_APPLIED,
    WRITE_FAILED,
    NO_FAVORITE,

    /** `messageCount` gels maison ajoutés au plan (I3). */
    GELS_ADDED,

    /** La proposition n'a pas repris `messageCount` gels maison du plan (M3). */
    PROPOSAL_REMOVED_HOMEMADE
}

/** D'où viennent les cibles affichées (revue 013, M1). */
enum class TargetsSource {
    /** Recalculées depuis l'instantané de la séance, identiques aux cibles enregistrées. */
    RECALCULATED,

    /** Cibles enregistrées : paramètres illisibles ou calcul actuel différent (évolution du moteur). */
    SAVED,

    /** Instantané illisible : cible glucides enregistrée seule (pas d'eau ni de sodium). */
    SAVED_CARBS_ONLY
}

/**
 * @property targets cibles de la séance ; `null` pendant le chargement. Voir [targetsSource].
 * @property evaluation jauges et avertissements du plan ; `null` si le moteur refuse le plan ([planErrors]).
 * @property issues raisons pour lesquelles la dernière proposition n'atteint pas une cible (RAV-2 CA2).
 * @property gelRatio ratio 1:x du profil (PRO-2) : la recette se met à jour dès qu'il change (PRO-2 CA2).
 * @property savedLines dernier plan enregistré, pour signaler les modifications non enregistrées.
 */
data class FuelingUiState(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val session: SessionEntity? = null,
    val targets: CompositionTargets? = null,
    val targetsSource: TargetsSource = TargetsSource.RECALCULATED,
    val lines: List<PlanItem> = emptyList(),
    val savedLines: List<PlanItem> = emptyList(),
    val evaluation: PlanEvaluation? = null,
    val planErrors: List<InputError> = emptyList(),
    val issues: List<ProposalIssue> = emptyList(),
    val library: List<ProductEntity> = emptyList(),
    val templates: List<PlanTemplateWithItems> = emptyList(),
    val gelForm: HomemadeGelForm = HomemadeGelForm(),
    val gelRatio: Double = UserProfile.DEFAULT_GEL_RATIO_FRUCTOSE,
    val gel: HomemadeGelResult? = null,
    val gelErrors: List<InputError> = emptyList(),
    val gelFormatError: Boolean = false,
    val saving: Boolean = false,
    val message: FuelingMessage? = null,
    val messageCount: Int = 0,
    val messageSkipped: Int = 0,
    val parameters: EngineParameters = EngineParameters.DEFAULT,
    /** La séance a des horaires enregistrés (prises `PENDING`) : réenregistrer le plan les recalcule (revue 014). */
    val hasPendingSchedule: Boolean = false
) {
    val hasUnsavedChanges: Boolean get() = !loading && lines != savedLines
    val homemadeCount: Int? get() = gelForm.countText.trim().toIntOrNull()

    /**
     * BUG-031 : le plan **enregistré** d'une séance prévue utilise d'anciennes valeurs de produits (modifiés depuis) :
     * l'écran propose « Mettre à jour le plan avec les nouvelles valeurs ».
     */
    val savedPlanOutdated: Boolean
        get() = !loading && session?.status in EDITABLE_SESSION_STATUSES &&
            FuelingPlanOps.withCurrentProducts(savedLines, library) !== savedLines

    /** Le plan peut être enregistré : séance chargée, plan évaluable par le moteur (revue 013, I2). */
    val canSave: Boolean
        get() = session != null && !saving && planErrors.isEmpty() && (lines.isNotEmpty() || savedLines.isNotEmpty())

    /** Avertissements de dépassement (`PLANNED_*_ABOVE_*`) : l'enregistrement demande confirmation (R5). */
    val excessWarnings: List<WarningCode>
        get() = evaluation?.warnings.orEmpty().filter { it.name.startsWith("PLANNED_") && "_ABOVE_" in it.name }
}

/**
 * Composer le ravito d'une séance enregistrée (RAV-2, RAV-3, PRO-2 CA2) : jauges en direct (`PlanComposer.evaluate`),
 * « Proposer un plan » à partir des favoris (`proposePlan`), outil gels maison (`HomemadeGelCalculator`, ratio du
 * profil), modèles (RAV-2 CA3) et enregistrement dans la séance (`SessionRepository.replacePlan`).
 *
 * [initialTemplateId] : séance créée « à partir d'un modèle » ; le modèle remplit le plan si la séance n'en a pas.
 * Le plan en cours et la saisie des gels maison sont gardés dans [savedState] (mort du processus).
 */
class FuelingViewModel(
    private val sessionId: Long,
    private val sessionRepository: SessionRepository,
    private val productRepository: ProductRepository,
    private val profileRepository: ProfileRepository,
    private val templateRepository: PlanTemplateRepository,
    private val savedState: SavedStateHandle,
    private val initialTemplateId: Long? = null
) : ViewModel() {
    private val _state = MutableStateFlow(FuelingUiState())
    val state: StateFlow<FuelingUiState> = _state.asStateFlow()

    private var composer = PlanComposer()
    private var gelCalculator = HomemadeGelCalculator()

    init {
        viewModelScope.launch { load() }
        viewModelScope.launch {
            productRepository.products.collect { list ->
                _state.update { it.copy(library = list) }
                refreshProducts()
            }
        }
        viewModelScope.launch {
            templateRepository.templates.collect { list -> _state.update { it.copy(templates = list) } }
        }
        viewModelScope.launch {
            profileRepository.profile.collect { profile ->
                _state.update { it.copy(gelRatio = profile.gelRatioFructose) }
                recomputeGel()
            }
        }
    }

    private suspend fun load() {
        val details = sessionRepository.details(sessionId).first()
        if (details == null) {
            _state.update { it.copy(loading = false, notFound = true) }
            return
        }
        val session = details.session
        val storedParameters = runCatching {
            PersistenceJson.decodeFromString(EngineParameters.serializer(), session.paramsJson)
        }.getOrNull()
        val parameters = storedParameters ?: EngineParameters.DEFAULT
        composer = PlanComposer(parameters.composition)
        gelCalculator = HomemadeGelCalculator(parameters.homemadeGel)
        val (targets, source) = targetsOf(session, parameters, parametersReadable = storedParameters != null)
        val savedLines = FuelingPlanOps.fromSession(details.items)
        val restored = restoredLines()
        val gelForm = savedState.get<String>(KEY_GEL)?.let {
            runCatching { PersistenceJson.decodeFromString(HomemadeGelForm.serializer(), it) }.getOrNull()
        } ?: HomemadeGelForm()
        _state.update {
            it.copy(
                loading = false,
                session = session,
                targets = targets,
                targetsSource = source,
                savedLines = savedLines,
                hasPendingSchedule = details.intakes.any { intake -> intake.status == IntakeStatus.PENDING },
                lines = restored ?: savedLines,
                gelForm = gelForm,
                parameters = parameters
            )
        }
        evaluate()
        // BUG-031 : produits modifiés depuis (bibliothèque déjà lue).
        refreshProducts()
        recomputeGel()
        // Séance créée depuis un modèle : le plan vide est rempli par le modèle (une seule fois, non restauré).
        if (restored == null && savedLines.isEmpty() && initialTemplateId != null) {
            val template = templateRepository.template(initialTemplateId).first()
            if (template != null) {
                // La bibliothèque peut ne pas être encore lue : on l'attend pour retrouver les produits du modèle.
                _state.update { it.copy(library = productRepository.products.first()) }
                applyTemplate(template)
            }
        }
    }

    /**
     * Cibles de la séance (R5, revue 013 M1). Le calcul est refait depuis l'entrée et les paramètres enregistrés
     * (ticket 010), ce qui redonne l'estimation eau + sodium nécessaire aux jauges. Il doit retrouver les cibles
     * enregistrées (écart ≤ 0,5 g/h, 1 mL/h, 1 mg/h) ; sinon, ou si les paramètres sont illisibles, ce sont les
     * cibles **enregistrées** qui comptent (l'estimation recalculée ne sert plus qu'aux plafonds). Instantané
     * illisible : cible glucides enregistrée seule.
     */
    private fun targetsOf(
        session: SessionEntity,
        parameters: EngineParameters,
        parametersReadable: Boolean
    ): Pair<CompositionTargets, TargetsSource> {
        val request = runCatching {
            PersistenceJson.decodeFromString(SessionRequest.serializer(), session.inputsJson)
        }.getOrNull()
        val outcome = request?.let { runCatching { SessionCalculator(parameters).calculate(it) }.getOrNull() }
        if (outcome !is SessionOutcome.Success) {
            return CompositionTargets(session.durationMin / MINUTES_PER_HOUR, session.targetCarbsGph) to
                TargetsSource.SAVED_CARBS_ONLY
        }
        val calculation = outcome.calculation
        val hours = calculation.durationMinutes / MINUTES_PER_HOUR
        val values = calculation.hydration.values
        val same = abs(calculation.carbs.values.targetGramsPerHour - session.targetCarbsGph) <= CARBS_TOLERANCE &&
            abs(values.waterMlPerHour - session.targetWaterMlph) <= WATER_TOLERANCE &&
            abs(values.sodiumMgPerHour - session.targetSodiumMgph) <= SODIUM_TOLERANCE
        if (parametersReadable && same) {
            return CompositionTargets(hours, calculation.carbs.values.targetGramsPerHour, calculation.hydration) to
                TargetsSource.RECALCULATED
        }
        val savedHydration = calculation.hydration.copy(
            values = values.copy(
                waterMlPerHour = session.targetWaterMlph,
                waterTotalMl = session.targetWaterMlph * hours,
                sodiumMgPerHour = session.targetSodiumMgph,
                sodiumTotalMg = session.targetSodiumMgph * hours
            )
        )
        return CompositionTargets(hours, session.targetCarbsGph, savedHydration) to TargetsSource.SAVED
    }

    /**
     * BUG-031 : séance prévue (brouillon ou planifiée) ⇒ le plan en cours suit la version à jour des produits ; jauges
     * et avertissements sont recalculés. Séance démarrée ou terminée : instantané figé (historique exact).
     */
    private fun refreshProducts() {
        val state = _state.value
        if (state.loading || state.session?.status !in EDITABLE_SESSION_STATUSES) return
        val lines = FuelingPlanOps.withCurrentProducts(state.lines, state.library)
        if (lines !== state.lines) setLines(lines, state.issues)
    }

    private fun restoredLines(): List<PlanItem>? = savedState.get<String>(KEY_LINES)?.let {
        runCatching { PersistenceJson.decodeFromString(ListSerializer(PlanItem.serializer()), it) }.getOrNull()
    }

    private fun setLines(lines: List<PlanItem>, issues: List<ProposalIssue> = emptyList()) {
        _state.update { it.copy(lines = lines, issues = issues) }
        savedState[KEY_LINES] = PersistenceJson.encodeToString(ListSerializer(PlanItem.serializer()), lines)
        evaluate()
    }

    private fun notify(message: FuelingMessage, count: Int = 0, skipped: Int = 0) =
        _state.update { it.copy(message = message, messageCount = count, messageSkipped = skipped) }

    private fun evaluate() {
        val state = _state.value
        val targets = state.targets ?: return
        when (val result = composer.evaluate(state.lines.map { it.line }, targets)) {
            is EngineResult.Success -> _state.update { it.copy(evaluation = result.value, planErrors = emptyList()) }
            is EngineResult.Invalid -> _state.update { it.copy(evaluation = null, planErrors = result.errors) }
        }
    }

    /** + / − sur une ligne existante (pas de ½ pour une boisson, 1 sinon). */
    fun adjust(key: String, increase: Boolean) {
        val line = _state.value.lines.firstOrNull { it.key == key } ?: return
        setLines(FuelingPlanOps.adjust(_state.value.lines, key, if (increase) line.step else -line.step))
    }

    fun remove(key: String) = setLines(_state.value.lines.filterNot { it.key == key })

    /** Ajoute une unité d'un produit de la bibliothèque (ou ½ bidon). */
    fun addProduct(product: ProductEntity) {
        val template = PlanItem.of(product, 0.0)
        setLines(FuelingPlanOps.adjust(_state.value.lines, template.key, template.step, template))
    }

    /**
     * « Proposer un plan » (RAV-2 CA2) : composition gloutonne du moteur à partir des favoris **et** des gels maison
     * déjà dans le plan. Remplace le plan en cours ; les gels maison non repris sont signalés (M3).
     */
    fun propose() {
        val state = _state.value
        val targets = state.targets ?: return
        val homemade = state.lines.filter { it.productId == null }
        val candidates = state.library.filter { it.isFavorite }.map { PlanItem.of(it, 0.0) } +
            homemade.map { it.copy(quantity = 0.0) }
        if (candidates.isEmpty()) {
            // Aucun favori du tout : message seul (le texte NO_CARB_FAVORITE parle de favoris existants, M7).
            _state.update { it.copy(issues = emptyList()) }
            notify(FuelingMessage.NO_FAVORITE)
            return
        }
        val byKey = candidates.associateBy { it.key }
        when (val result = composer.proposePlan(candidates.map { it.fuelItem }, targets)) {
            is EngineResult.Success -> {
                val lines = result.value.lines.mapNotNull { line ->
                    byKey[line.item.id]?.copy(quantity = FuelingPlanOps.round(line.quantity))
                }
                setLines(lines, result.value.issues)
                val dropped = homemade.count { old -> lines.none { it.key == old.key } }
                if (dropped > 0) notify(FuelingMessage.PROPOSAL_REMOVED_HOMEMADE, count = dropped)
            }

            is EngineResult.Invalid -> _state.update { it.copy(planErrors = result.errors) }
        }
    }

    fun editGel(transform: (HomemadeGelForm) -> HomemadeGelForm) {
        _state.update { it.copy(gelForm = transform(it.gelForm)) }
        savedState[KEY_GEL] = PersistenceJson.encodeToString(HomemadeGelForm.serializer(), _state.value.gelForm)
        recomputeGel()
    }

    /** Recette avec le ratio du **profil** (PRO-2) ; refaite à chaque changement de saisie ou de ratio. */
    private fun recomputeGel() {
        val state = _state.value
        val count = state.gelForm.countText.trim().toIntOrNull()
        val carbs = ProductForm.parse(state.gelForm.carbsPerGelText, ProductLimits.CARBS_G)
        val sodium = ProductForm.parse(state.gelForm.sodiumPerGelText, ProductLimits.SODIUM_MG)
        if (count == null || carbs.value == null || carbs.error != null || sodium.error != null) {
            _state.update { it.copy(gel = null, gelErrors = emptyList(), gelFormatError = true) }
            return
        }
        val input = HomemadeGelInput(
            gelCount = count,
            carbsPerGelGrams = carbs.value,
            fructoseRatio = state.gelRatio,
            sodiumPerGelMg = sodium.value ?: 0.0
        )
        when (val result = gelCalculator.calculate(input)) {
            is EngineResult.Success ->
                _state.update { it.copy(gel = result.value, gelErrors = emptyList(), gelFormatError = false) }

            is EngineResult.Invalid ->
                _state.update { it.copy(gel = null, gelErrors = result.errors, gelFormatError = false) }
        }
    }

    /**
     * Ajoute au plan les gels de la recette affichée (RAV-3 CA1). Une recette identique (même instantané) déjà
     * dans le plan est complétée plutôt que dupliquée (revue 013, I3) ; sinon nouvelle ligne avec un identifiant
     * propre (note M5 du 006). L'ajout est confirmé par un message.
     */
    fun addHomemadeGels(name: String) {
        val state = _state.value
        val gel = state.gel ?: return
        val count = state.homemadeCount ?: return
        val item = PlanItem.homemade(gel.recipe, count, name, FuelingPlanOps.nextHomemadeIndex(state.lines))
        val same = state.lines.firstOrNull { it.productId == null && it.snapshot == item.snapshot }
        setLines(
            if (same == null) state.lines + item else FuelingPlanOps.adjust(state.lines, same.key, count.toDouble())
        )
        notify(FuelingMessage.GELS_ADDED, count = count)
    }

    /**
     * Enregistre le plan dans la séance (`replacePlan`) ; l'échéancier viendra du ticket 014. Refusé si le moteur
     * ne peut pas évaluer le plan (I2). La confirmation des dépassements ([FuelingUiState.excessWarnings]) est
     * demandée par l'écran avant l'appel.
     */
    fun savePlan() {
        val state = _state.value
        if (!state.canSave) return
        val lines = state.lines
        write(FuelingMessage.PLAN_SAVED, onSuccess = { it.copy(savedLines = lines, hasPendingSchedule = false) }) {
            sessionRepository.replacePlan(sessionId, lines.map { it.toPlannedItem() }, emptyList())
        }
    }

    /**
     * Enregistre le plan comme modèle nommé (RAV-2 CA3). Seuls les produits de la bibliothèque y figurent (un modèle
     * référence des produits) : les gels maison n'y sont pas repris (l'écran le dit).
     */
    fun saveTemplate(name: String) {
        val state = _state.value
        val session = state.session ?: return
        val quantities = state.lines.mapNotNull { line -> line.productId?.let { it to line.quantity } }.toMap()
        if (name.isBlank() || quantities.isEmpty()) return
        write(FuelingMessage.TEMPLATE_SAVED) {
            templateRepository.save(name.trim(), session.sport, session.durationMin, quantities)
        }
    }

    /**
     * Remplace le plan par le contenu d'un modèle. Les produits supprimés depuis sont ignorés et les gels maison du
     * plan retirés : le message les compte (M3). Pas de mise à l'échelle de la durée (hypothèse D1).
     */
    fun applyTemplate(template: PlanTemplateWithItems) {
        val state = _state.value
        val library = state.library.associateBy { it.id }
        val lines = template.items.mapNotNull { item ->
            library[item.productId]?.let { PlanItem.of(it, item.quantity) }
        }
        val skipped = template.items.size - lines.size
        val removedHomemade = state.lines.count { it.productId == null }
        setLines(lines)
        notify(FuelingMessage.TEMPLATE_APPLIED, count = removedHomemade, skipped = skipped)
    }

    fun onMessageShown() = _state.update { it.copy(message = null, messageCount = 0, messageSkipped = 0) }

    private fun write(
        success: FuelingMessage,
        onSuccess: (FuelingUiState) -> FuelingUiState = { it },
        block: suspend () -> Unit
    ) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            var done = false
            try {
                block()
                done = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Message d'échec ; le plan en cours est conservé.
            } finally {
                _state.update {
                    val base = it.copy(saving = false, message = if (done) success else FuelingMessage.WRITE_FAILED)
                    if (done) onSuccess(base) else base
                }
            }
        }
    }

    private companion object {
        const val KEY_LINES = "fueling_lines"
        const val KEY_GEL = "fueling_gel"
        const val MINUTES_PER_HOUR = 60.0

        /** Écarts tolérés entre cibles recalculées et enregistrées (arrondis d'affichage). */
        const val CARBS_TOLERANCE = 0.5
        const val WATER_TOLERANCE = 1.0
        const val SODIUM_TOLERANCE = 1.0
    }
}
