package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.EDITABLE_SESSION_STATUSES
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SessionFormat as StoredSessionFormat
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.FuelingPlanOps
import app.fuel.domain.PlanItem
import app.fuel.domain.storedParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.PlanEvaluation
import app.fuel.engine.composition.ProposalIssue
import app.fuel.engine.multisport.MultisportLeg
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer

/**
 * Message ponctuel affiché par l'écran (snackbar), puis consommé ; ses nombres sont dans
 * [FuelingUiState.messageCount] / [FuelingUiState.messageSkipped].
 */
enum class FuelingMessage {
    PLAN_SAVED,
    TEMPLATE_SAVED,

    /** Modèle appliqué ; `messageSkipped` produits ignorés (supprimés). */
    TEMPLATE_APPLIED,
    WRITE_FAILED,
    NO_FAVORITE
}

/**
 * État du plan d'un segment de triathlon, montré sous son nom dans le sélecteur (ticket 085-d2, maquette 085 § 3) :
 * toujours couleur + icône + mot.
 */
enum class SegmentStatus {
    /** Plan composé, toutes les jauges dans la cible (ou « selon ta soif ») : « Dans la cible », vert. */
    IN_TARGET,

    /** Plan vide : « À composer », ambre. */
    TO_COMPOSE,

    /**
     * BUG-217 : plan composé mais une jauge hors de la cible (ou plan que le moteur refuse) : « Hors de la cible ».
     * « À composer » invite à composer un ravito qui manque (design 024) : il ne qualifie plus un plan existant.
     */
    OFF_TARGET,

    /** Pas de glucides, mais de l'eau ou du sodium (revue PO des points du 085-d1, point 1) : « Pas de glucides ». */
    NO_CARBS,

    /** Ni glucides, ni eau, ni sodium : « Rien à prendre », neutre. */
    NOTHING
}

/**
 * Un segment de triathlon dans « Composer le ravito » (ticket 085-d2, architecte du 085-d § 5) : ses cibles
 * ([SegmentTargets]), son plan en cours et enregistré, l'évaluation de son plan par `PlanComposer`.
 */
data class SegmentFueling(
    val leg: MultisportLeg,
    val targets: CompositionTargets,
    val targetsSource: TargetsSource = TargetsSource.RECALCULATED,
    val lines: List<PlanItem> = emptyList(),
    val savedLines: List<PlanItem> = emptyList(),
    val evaluation: PlanEvaluation? = null,
    val planErrors: List<InputError> = emptyList(),
    val issues: List<ProposalIssue> = emptyList()
) {
    val sport: Sport get() = requireNotNull(leg.sport) { "segment sans sport : $leg" }

    val durationMinutes: Double get() = targets.durationHours * MINUTES_PER_HOUR

    /** Aucun glucide à emporter sur ce segment (course d'un triathlon court…) : rien à composer. */
    val nothingToCompose: Boolean get() = targets.carbsGramsPerHour <= EPSILON

    /** Eau du segment (repère « environ N mL ») ; 0 sans estimation de l'hydratation. */
    val waterTotalMl: Double get() = targets.hydration?.values?.waterTotalMl ?: 0.0

    val sodiumTotalMg: Double get() = targets.hydration?.values?.sodiumTotalMg ?: 0.0

    val status: SegmentStatus
        get() = when {
            nothingToCompose && (waterTotalMl > EPSILON || sodiumTotalMg > EPSILON) -> SegmentStatus.NO_CARBS

            nothingToCompose -> SegmentStatus.NOTHING

            lines.isEmpty() -> SegmentStatus.TO_COMPOSE

            planErrors.isEmpty() &&
                evaluation?.gauges?.all { it.status == GaugeStatus.IN_RANGE || it.status == GaugeStatus.BY_THIRST } ==
                true -> SegmentStatus.IN_TARGET

            else -> SegmentStatus.OFF_TARGET
        }

    private companion object {
        const val EPSILON = 1e-6
        const val MINUTES_PER_HOUR = 60.0
    }
}

/**
 * Ticket 085-d2 (maquette 085 § 3) : segment montré à l'ouverture de « Composer le ravito » d'un triathlon, le premier
 * « À composer » ou « Hors de la cible » (BUG-217 : ouverture inchangée), sinon le vélo (le premier segment).
 * [segments] non vide.
 */
internal fun openingLeg(segments: List<SegmentFueling>): MultisportLeg =
    segments.firstOrNull { it.status == SegmentStatus.TO_COMPOSE || it.status == SegmentStatus.OFF_TARGET }?.leg
        ?: segments.first().leg

/** Avertissement de dépassement d'un plan, avec l'évaluation qui l'a produit et son segment (`null` : séance simple). */
data class ExcessWarning(val leg: MultisportLeg?, val code: WarningCode, val evaluation: PlanEvaluation)

/**
 * @property targets cibles de la séance (triathlon : du segment affiché) ; `null` pendant le chargement. Voir
 * [targetsSource].
 * @property evaluation jauges et avertissements du plan ; `null` si le moteur refuse le plan ([planErrors]).
 * @property issues raisons pour lesquelles la dernière proposition n'atteint pas une cible (RAV-2 CA2).
 * @property savedLines dernier plan enregistré, pour signaler les modifications non enregistrées.
 * @property selectedLeg triathlon (ticket 085-d2) : segment affiché ; `null` pour une séance simple. Les champs du plan
 * ([targets], [lines], [savedLines], [evaluation], [planErrors], [issues]) sont ceux de ce segment.
 * @property segments triathlon : vélo et course, dans l'ordre, chacun avec son plan (celui du segment affiché est tenu à
 * jour avec les champs du plan) ; vide pour une séance simple.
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
    val saving: Boolean = false,
    val message: FuelingMessage? = null,
    val messageCount: Int = 0,
    val messageSkipped: Int = 0,
    val parameters: EngineParameters = EngineParameters.DEFAULT,
    /** La séance a des horaires enregistrés (prises `PENDING`) : réenregistrer le plan les recalcule (revue 014). */
    val hasPendingSchedule: Boolean = false,
    val selectedLeg: MultisportLeg? = null,
    val segments: List<SegmentFueling> = emptyList()
) {
    /** Segment affiché d'un triathlon, à jour ; `null` pour une séance simple. */
    val selectedSegment: SegmentFueling?
        get() = selectedLeg?.let { leg -> synced().segments.firstOrNull { it.leg == leg } }

    /** Segments d'un triathlon autres que celui affiché. */
    private val otherSegments: List<SegmentFueling> get() = segments.filter { it.leg != selectedLeg }

    val hasUnsavedChanges: Boolean
        get() = !loading && (lines != savedLines || otherSegments.any { it.lines != it.savedLines })

    /** Un plan est enregistré (triathlon : pour l'un ou l'autre segment) : « Horaires des prises » (ticket 085-d3). */
    val hasSavedPlan: Boolean
        get() = savedLines.isNotEmpty() || otherSegments.any { it.savedLines.isNotEmpty() }

    /**
     * Ticket 046 : « Réinitialiser » remplace « Proposer un plan » dès que le plan contient un produit, qu'il vienne
     * d'une proposition, d'un ajout à la main, d'un modèle ou d'un plan déjà enregistré (décision du porteur, 30/11).
     */
    val showReset: Boolean get() = lines.isNotEmpty()

    /** Produits qu'on peut ajouter au plan : ceux de l'utilisateur, jamais les modèles (ticket 029, CA1). */
    val ownProducts: List<ProductEntity> get() = library.filterNot { it.isBuiltIn }

    /**
     * Lignes qui utilisent malgré tout un modèle (ancien plan, modèle de plan) : affichées avec un avertissement,
     * sans bloquer (ticket 029, CA4).
     */
    val modelLineKeys: Set<String> get() = FuelingPlanOps.modelLineKeys(lines, library)

    /**
     * BUG-031 : le plan **enregistré** d'une séance prévue utilise d'anciennes valeurs de produits (modifiés depuis) :
     * l'écran propose « Mettre à jour le plan avec les nouvelles valeurs ». Triathlon : l'un ou l'autre segment.
     */
    val savedPlanOutdated: Boolean
        get() = !loading && session?.status in EDITABLE_SESSION_STATUSES &&
            (listOf(savedLines) + otherSegments.map { it.savedLines }).any { saved ->
                FuelingPlanOps.withCurrentProducts(saved, library) !== saved
            }

    /**
     * Le plan peut être enregistré : séance chargée **et encore prévue** (`DRAFT`/`PLANNED`), plan évaluable par le
     * moteur (revue 013, I2). Séance en cours ou terminée : lecture seule (note M8 du 013, ticket 015) ; recomposer
     * pendant la séance doublerait les quantités au rechargement (`replacePlan` garde les éléments déjà consommés).
     * Triathlon (ticket 085-d2) : les deux segments évaluables, actif dès qu'un seul est composé.
     */
    val canSave: Boolean
        get() = session?.status in EDITABLE_SESSION_STATUSES && !saving && planErrors.isEmpty() &&
            otherSegments.all { it.planErrors.isEmpty() } &&
            (
                lines.isNotEmpty() || savedLines.isNotEmpty() ||
                    otherSegments.any { it.lines.isNotEmpty() || it.savedLines.isNotEmpty() }
                )

    /**
     * Avertissements de dépassement (`PLANNED_*_ABOVE_*`) : l'enregistrement demande confirmation (R5). Triathlon : ceux
     * des deux segments, dans l'ordre de la course, chacun avec son segment.
     */
    val excessDetails: List<ExcessWarning>
        get() {
            val displayed = evaluation?.let { listOf(selectedLeg to it) }.orEmpty()
            val others = otherSegments.mapNotNull { segment -> segment.evaluation?.let { segment.leg to it } }
            return (displayed + others)
                .sortedBy { (leg, _) -> leg?.position ?: -1 }
                .flatMap { (leg, evaluation) ->
                    evaluation.warnings.filter(::isExcess).map { ExcessWarning(leg, it, evaluation) }
                }
        }

    /**
     * BUG-218 : plafond des glucides cité par la raison `CARB_TARGET_NOT_REACHED`. Triathlon : celui du segment affiché,
     * min(plafond doux de la composition, plafond du segment) (course : 60 g/h, 90 g/h avec l'intestin entraîné ;
     * même règle que `PlanEvaluation.carbsSoftCapGramsPerHour`) ; `null` pour une séance simple (texte inchangé).
     */
    val issueCarbsCapGramsPerHour: Double?
        get() {
            if (selectedLeg == null) return null
            val composition = parameters.composition.carbsSoftCapGramsPerHour
            return targets?.sessionCarbsSoftCapGramsPerHour?.let { minOf(composition, it) } ?: composition
        }

    /** Codes de [excessDetails]. */
    val excessWarnings: List<WarningCode> get() = excessDetails.map { it.code }

    /** Segment affiché recopié dans [segments] (triathlon) ; inchangé pour une séance simple. */
    internal fun synced(): FuelingUiState {
        val leg = selectedLeg ?: return this
        return copy(
            segments = segments.map {
                if (it.leg != leg) {
                    it
                } else {
                    it.copy(
                        lines = lines,
                        savedLines = savedLines,
                        evaluation = evaluation,
                        planErrors = planErrors,
                        issues = issues
                    )
                }
            }
        )
    }

    /** Affiche le segment [leg] (ses cibles et son plan), après avoir recopié celui affiché. */
    internal fun showing(leg: MultisportLeg): FuelingUiState {
        val current = synced()
        val segment = current.segments.firstOrNull { it.leg == leg } ?: return current
        return current.copy(
            selectedLeg = leg,
            targets = segment.targets,
            targetsSource = segment.targetsSource,
            lines = segment.lines,
            savedLines = segment.savedLines,
            evaluation = segment.evaluation,
            planErrors = segment.planErrors,
            issues = segment.issues
        )
    }

    private companion object {
        fun isExcess(code: WarningCode): Boolean = code.name.startsWith("PLANNED_") && "_ABOVE_" in code.name
    }
}

/**
 * Composer le ravito d'une séance enregistrée (RAV-2) : jauges en direct (`PlanComposer.evaluate`), « Proposer un
 * plan » à partir des favoris (`proposePlan`), modèles (RAV-2 CA3) et enregistrement dans la séance
 * (`SessionRepository.replacePlan`). Un gel maison se déclare comme un produit ordinaire (ticket 029, CA6).
 *
 * Triathlon (ticket 085-d2, architecte du 085-d § 5) : un segment affiché ([FuelingUiState.selectedLeg], vélo ou
 * course), ses cibles ([SegmentTargets]) et son plan ; `PlanComposer` inchangé, appelé avec les cibles du segment
 * affiché ; changer de segment ne perd rien ; « Enregistrer » écrit les deux segments en un seul `replacePlan`, chaque
 * produit avec son `segmentPosition`.
 *
 * [initialTemplateId] : séance créée « à partir d'un modèle » ; le modèle remplit le plan si la séance n'en a pas.
 * Le plan en cours est gardé dans [savedState] (mort du processus).
 */
class FuelingViewModel(
    private val sessionId: Long,
    private val sessionRepository: SessionRepository,
    private val productRepository: ProductRepository,
    private val templateRepository: PlanTemplateRepository,
    private val savedState: SavedStateHandle,
    private val initialTemplateId: Long? = null
) : ViewModel() {
    private val _state = MutableStateFlow(FuelingUiState())
    val state: StateFlow<FuelingUiState> = _state.asStateFlow()

    private var composer = PlanComposer()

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
    }

    private suspend fun load() {
        val details = sessionRepository.details(sessionId).first()
        when (details?.session?.format) {
            StoredSessionFormat.SINGLE -> loadSingle(details)
            StoredSessionFormat.MULTISPORT -> loadTriathlon(details)
            null -> _state.update { it.copy(loading = false, notFound = true) }
        }
    }

    private suspend fun loadSingle(details: SessionDetails) {
        val session = details.session
        val parameters = session.storedParameters()
        composer = PlanComposer(parameters.composition)
        val (targets, source) = SessionTargets.of(session)
        val savedLines = FuelingPlanOps.fromSession(details.items)
        val restored = restoredLines(KEY_LINES)
        _state.update {
            it.copy(
                loading = false,
                session = session,
                targets = targets,
                targetsSource = source,
                savedLines = savedLines,
                hasPendingSchedule = details.intakes.any { intake -> intake.status == IntakeStatus.PENDING },
                lines = restored ?: savedLines,
                parameters = parameters
            )
        }
        evaluate()
        // BUG-031 : produits modifiés depuis (bibliothèque déjà lue).
        refreshProducts()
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
     * Ticket 085-d2 : triathlon, cibles par segment ([SegmentTargets]) ; sans cible lisible (saisie illisible), refusé
     * comme introuvable (lecture seule, architecte du 085-d § 6). Ouverture sur le premier segment « À composer »,
     * sinon le vélo (maquette 085 § 3) ; le segment affiché et les plans en cours sont restaurés après la mort du
     * processus.
     */
    private suspend fun loadTriathlon(details: SessionDetails) {
        val session = details.session
        val targetsByLeg = SegmentTargets.of(session, sessionRepository.segments(sessionId))
        if (targetsByLeg.isEmpty()) {
            _state.update { it.copy(loading = false, notFound = true) }
            return
        }
        val parameters = session.storedParameters()
        composer = PlanComposer(parameters.composition)
        val saved = FuelingPlanOps.fromSessionByLeg(details.items, SegmentTargets.LEGS, MultisportLeg.BIKE)
        val segments = SegmentTargets.LEGS.mapNotNull { leg ->
            targetsByLeg[leg]?.let { target ->
                val savedLines = saved[leg].orEmpty()
                evaluated(
                    SegmentFueling(
                        leg = leg,
                        targets = target.targets,
                        targetsSource = target.source,
                        lines = restoredLines(legKey(leg)) ?: savedLines,
                        savedLines = savedLines
                    )
                )
            }
        }
        val restoredLeg = savedState.get<String>(KEY_LEG)?.let { name -> segments.firstOrNull { it.leg.name == name } }
        val opening = restoredLeg?.leg ?: openingLeg(segments)
        _state.update {
            it.copy(
                loading = false,
                session = session,
                hasPendingSchedule = details.intakes.any { intake -> intake.status == IntakeStatus.PENDING },
                parameters = parameters,
                segments = segments,
                // Aucun segment affiché avant `showing` : rien à recopier dans [segments].
                selectedLeg = null
            ).showing(opening)
        }
        savedState[KEY_LEG] = opening.name
        refreshProducts()
    }

    /** Triathlon : affiche le segment [leg] ; la saisie de l'autre est gardée (ticket 085-d2). */
    fun selectLeg(leg: MultisportLeg) {
        val state = _state.value
        if (state.selectedLeg == null || state.selectedLeg == leg || state.segments.none { it.leg == leg }) return
        _state.update { it.showing(leg) }
        savedState[KEY_LEG] = leg.name
    }

    /**
     * BUG-031 : séance prévue (brouillon ou planifiée) ⇒ le plan en cours suit la version à jour des produits ; jauges
     * et avertissements sont recalculés. Séance démarrée ou terminée : instantané figé (historique exact). Triathlon :
     * les deux segments.
     */
    private fun refreshProducts() {
        val state = _state.value
        if (state.loading || state.session?.status !in EDITABLE_SESSION_STATUSES) return
        state.segments.filter { it.leg != state.selectedLeg }.forEach { segment ->
            val lines = FuelingPlanOps.withCurrentProducts(segment.lines, state.library)
            if (lines !== segment.lines) updateSegment(segment.leg) { evaluated(it.copy(lines = lines)) }
        }
        val lines = FuelingPlanOps.withCurrentProducts(state.lines, state.library)
        if (lines !== state.lines) setLines(lines, state.issues)
    }

    /** Segment non affiché [leg] transformé (plan en cours gardé pour la mort du processus). */
    private fun updateSegment(leg: MultisportLeg, transform: (SegmentFueling) -> SegmentFueling) {
        _state.update { s -> s.copy(segments = s.segments.map { if (it.leg == leg) transform(it) else it }) }
        savedState[legKey(leg)] = encode(_state.value.segments.first { it.leg == leg }.lines)
    }

    private fun restoredLines(key: String): List<PlanItem>? = savedState.get<String>(key)?.let {
        runCatching { PersistenceJson.decodeFromString(ListSerializer(PlanItem.serializer()), it) }.getOrNull()
    }

    private fun encode(lines: List<PlanItem>): String =
        PersistenceJson.encodeToString(ListSerializer(PlanItem.serializer()), lines)

    private fun setLines(lines: List<PlanItem>, issues: List<ProposalIssue> = emptyList()) {
        _state.update { it.copy(lines = lines, issues = issues).synced() }
        savedState[_state.value.selectedLeg?.let(::legKey) ?: KEY_LINES] = encode(lines)
        evaluate()
    }

    private fun notify(message: FuelingMessage, count: Int = 0, skipped: Int = 0) =
        _state.update { it.copy(message = message, messageCount = count, messageSkipped = skipped) }

    private fun evaluate() {
        val state = _state.value
        val targets = state.targets ?: return
        when (val result = composer.evaluate(state.lines.map { it.line }, targets)) {
            is EngineResult.Success ->
                _state.update { it.copy(evaluation = result.value, planErrors = emptyList()).synced() }

            is EngineResult.Invalid ->
                _state.update { it.copy(evaluation = null, planErrors = result.errors).synced() }
        }
    }

    /** Évaluation du plan d'un segment sur ses propres cibles. */
    private fun evaluated(segment: SegmentFueling): SegmentFueling =
        when (val result = composer.evaluate(segment.lines.map { it.line }, segment.targets)) {
            is EngineResult.Success -> segment.copy(evaluation = result.value, planErrors = emptyList())
            is EngineResult.Invalid -> segment.copy(evaluation = null, planErrors = result.errors)
        }

    /** + / − sur une ligne existante (250 mL pour une boisson, 1 sinon ; ticket 028). */
    fun adjust(key: String, increase: Boolean) {
        val line = _state.value.lines.firstOrNull { it.key == key } ?: return
        setLines(FuelingPlanOps.adjust(_state.value.lines, key, if (increase) line.step else -line.step))
    }

    fun remove(key: String) = setLines(_state.value.lines.filterNot { it.key == key })

    /** Ajoute une unité d'un produit (250 mL pour une boisson) ; un modèle est refusé (ticket 029, CA1). */
    fun addProduct(product: ProductEntity) {
        if (product.isBuiltIn) return
        val template = PlanItem.of(product, 0.0)
        setLines(FuelingPlanOps.adjust(_state.value.lines, template.key, template.step, template))
    }

    /**
     * « Proposer un plan » (RAV-2 CA2) : composition gloutonne du moteur à partir des favoris de l'utilisateur, jamais
     * des modèles (ticket 029, CA1, même marqués favoris par une ancienne donnée) ; remplace le plan. Ticket 050 :
     * limitée au stock du moment des favoris suivis (boissons et produits non suivis sans limite). Ticket 052 : aucun
     * message quand le stock empêche d'atteindre une cible, les jauges suffisent.
     *
     * Triathlon (ticket 085-d2) : ne touche que le segment affiché, avec ses cibles ; le stock suivi est diminué des
     * quantités déjà prévues pour l'autre segment (le même gel n'est pas proposé deux fois).
     */
    fun propose() {
        val state = _state.value
        val targets = state.targets ?: return
        val favorites = state.ownProducts.filter { it.isFavorite }
        val candidates = favorites.map { PlanItem.of(it, 0.0) }
        if (candidates.isEmpty()) {
            // Aucun favori du tout : message seul (le texte NO_CARB_FAVORITE parle de favoris existants, M7).
            _state.update { it.copy(issues = emptyList()).synced() }
            notify(FuelingMessage.NO_FAVORITE)
            return
        }
        val byKey = candidates.associateBy { it.key }
        val reserved = state.segments.filter { it.leg != state.selectedLeg }.flatMap { it.lines }
        val limits = FuelingPlanOps.stockLimits(favorites, reserved)
        when (val result = composer.proposePlan(candidates.map { it.fuelItem }, targets, limits)) {
            is EngineResult.Success -> {
                val lines = result.value.lines.mapNotNull { line ->
                    byKey[line.item.id]?.let { it.copy(quantity = FuelingPlanOps.roundFor(it, line.quantity)) }
                }
                setLines(lines, result.value.issues)
            }

            is EngineResult.Invalid -> _state.update { it.copy(planErrors = result.errors).synced() }
        }
    }

    /**
     * « Réinitialiser » (ticket 046, CA2) : vide le plan en cours, immédiatement et sans confirmation (décision du
     * porteur) ; jauges à zéro, raisons de la proposition effacées. Rien n'est écrit en base avant « Enregistrer »
     * (CA4) ; le bouton redevient « Proposer un plan ». Triathlon : le segment affiché seulement.
     */
    fun reset() = setLines(emptyList())

    /**
     * Enregistre le plan dans la séance (`replacePlan`) ; l'échéancier viendra du ticket 014. Refusé si le moteur
     * ne peut pas évaluer le plan (I2). La confirmation des dépassements ([FuelingUiState.excessWarnings]) est
     * demandée par l'écran avant l'appel. Triathlon (ticket 085-d2) : les produits des deux segments, chacun avec son
     * `segmentPosition` (vélo puis course), en un seul enregistrement.
     */
    fun savePlan() {
        val state = _state.value.synced()
        if (!state.canSave) return
        if (state.selectedLeg == null) {
            val lines = state.lines
            write(FuelingMessage.PLAN_SAVED, onSuccess = { it.copy(savedLines = lines, hasPendingSchedule = false) }) {
                sessionRepository.replacePlan(sessionId, lines.map { it.toPlannedItem() }, emptyList())
            }
            return
        }
        val linesByLeg = state.segments.associate { it.leg to it.lines }
        val items: List<PlannedItem> = state.segments.flatMap { segment ->
            segment.lines.map { it.toPlannedItem().copy(segmentPosition = segment.leg.position) }
        }
        write(
            FuelingMessage.PLAN_SAVED,
            onSuccess = { s ->
                s.copy(
                    savedLines = linesByLeg[s.selectedLeg] ?: s.savedLines,
                    hasPendingSchedule = false,
                    segments = s.segments.map { it.copy(savedLines = linesByLeg[it.leg] ?: it.savedLines) }
                )
            }
        ) {
            sessionRepository.replacePlan(sessionId, items, emptyList())
        }
    }

    /**
     * Enregistre le plan comme modèle nommé (RAV-2 CA3). Seuls les produits de la bibliothèque y figurent (un modèle
     * référence des produits) : les éléments sans produit (produit supprimé) n'y sont pas repris (l'écran le dit),
     * ni un produit modèle resté dans le plan (ticket 029, CA1). Triathlon (ticket 085-d2) : le plan du segment
     * affiché, avec son sport et sa durée.
     */
    fun saveTemplate(name: String) {
        val state = _state.value
        val session = state.session ?: return
        val models = state.modelLineKeys
        val quantities = state.lines.filterNot { it.key in models }
            .mapNotNull { line -> line.productId?.let { it to line.quantity } }.toMap()
        if (name.isBlank() || quantities.isEmpty()) return
        val segment = state.selectedSegment
        val sport = segment?.sport ?: session.sport
        val durationMin = segment?.durationMinutes?.roundToInt() ?: session.durationMin
        write(FuelingMessage.TEMPLATE_SAVED) {
            templateRepository.save(name.trim(), sport, durationMin, quantities)
        }
    }

    /**
     * Remplace le plan par le contenu d'un modèle. Les produits supprimés depuis sont ignorés : le message les compte
     * (M3). Pas de mise à l'échelle de la durée (hypothèse D1). Triathlon : le segment affiché seulement.
     */
    fun applyTemplate(template: PlanTemplateWithItems) {
        val state = _state.value
        val library = state.library.associateBy { it.id }
        val lines = template.items.mapNotNull { item ->
            library[item.productId]?.let { PlanItem.of(it, item.quantity) }
        }
        val skipped = template.items.size - lines.size
        setLines(lines)
        notify(FuelingMessage.TEMPLATE_APPLIED, skipped = skipped)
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
                    (if (done) onSuccess(base) else base).synced()
                }
            }
        }
    }

    private companion object {
        const val KEY_LINES = "fueling_lines"

        /** Segment affiché d'un triathlon (ticket 085-d2). */
        const val KEY_LEG = "fueling_leg"

        /** Plan en cours d'un segment de triathlon (ticket 085-d2). */
        fun legKey(leg: MultisportLeg): String = "${KEY_LINES}_${leg.name}"
    }
}
