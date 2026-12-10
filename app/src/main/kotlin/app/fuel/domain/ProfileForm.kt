package app.fuel.domain

import app.fuel.data.model.UserProfile
import app.fuel.engine.EngineParameters
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Bornes de saisie du profil (PRO-1 CA2). FTP et poids reprennent les garde-fous du moteur
 * (`EngineParameters.DEFAULT`) : une valeur acceptée ici est toujours acceptée par le calcul.
 */
object ProfileLimits {
    val FTP_W: IntRange = EngineParameters.DEFAULT.cycling.let {
        ceil(it.minFtpWatts).toInt()..floor(it.maxFtpWatts).toInt()
    }
    val WEIGHT_KG: ClosedFloatingPointRange<Double> =
        EngineParameters.DEFAULT.hydration.let { it.minBodyMassKg..it.maxBodyMassKg }
}

/**
 * Valeurs citées par l'aide du réglage « intestin entraîné » (ticket 097), lues dans le moteur plutôt qu'écrites
 * dans le texte : plafond habituel et plafond « intestin entraîné » des sorties longues, et durée à partir de
 * laquelle ce dernier est atteint (dernier palier de sa table ; 2 h 30 par défaut).
 *
 * Ticket 084-j (relecture PO du 084-f, Q1) : « intestin entraîné » relève aussi le plafond de la natation en eau libre ;
 * [swimmingTrainedCapGramsPerHour] et [swimmingTrainedCapAfterMinutes] sont lus dans les règles de la natation
 * (`rulesFor`), `null` si elles n'ont pas ce plafond.
 */
data class TrainedGutFacts(
    val usualCapGramsPerHour: Double,
    val trainedCapGramsPerHour: Double,
    val fromMinutes: Int,
    val swimmingTrainedCapGramsPerHour: Double? = null,
    val swimmingTrainedCapAfterMinutes: Double? = null,
    // Ticket 119 (relecture PO) : plafond par arrêt de la natation, cité par l'aide.
    val swimmingMaxCarbsPerIntakeGrams: Double? = null
) {
    companion object {
        fun from(parameters: EngineParameters = EngineParameters.DEFAULT): TrainedGutFacts = with(parameters.cycling) {
            val table = trainedGutSoftCapByDurationHours ?: softCapByDurationHours
            val fromHours = table?.points?.last()?.x ?: 0.0
            val swimming = parameters.rulesFor(Sport.SWIMMING)
            val swimmingCap = swimming.trainedGutCarbSoftCapGramsPerHour
            TrainedGutFacts(
                usualCapGramsPerHour = softCapAt(fromHours, trainedGut = false),
                trainedCapGramsPerHour = softCapAt(fromHours, trainedGut = true),
                fromMinutes = Math.round(fromHours * MINUTES_PER_HOUR).toInt(),
                swimmingTrainedCapGramsPerHour = swimmingCap,
                swimmingTrainedCapAfterMinutes = swimming.trainedGutCarbSoftCapAfterMinutes,
                swimmingMaxCarbsPerIntakeGrams = swimming.maxCarbsPerIntakeGrams
            )
        }

        private const val MINUTES_PER_HOUR = 60.0
    }
}

/** Erreur d'un champ numérique ; le texte est choisi par l'écran (ENF-6). */
enum class FieldError {
    /** Ce n'est pas un nombre valide (pour la FTP : pas un nombre entier). */
    NOT_A_NUMBER,

    /** Nombre hors des bornes autorisées. */
    OUT_OF_RANGE
}

/**
 * Saisie du profil, telle que tapée (texte brut pour la FTP et le poids). Partagée par l'accueil et l'écran
 * Profil des Réglages. Les champs vides sont facultatifs.
 */
data class ProfileForm(
    val mainSport: Sport? = null,
    val otherSports: Set<Sport> = emptySet(),
    val ftpText: String = "",
    val weightText: String = "",
    val sweatProfile: SweatProfile = SweatProfile.MEDIUM,
    // Ticket 028 : rythme pour boire (10, 15, 20 min) et option « gorgées » des rappels (désactivée par défaut).
    val hydrationRhythmMin: Int = UserProfile.DEFAULT_HYDRATION_RHYTHM_MIN,
    val sipRemindersEnabled: Boolean = false,
    // Ticket 097 : intestin entraîné (plafond des glucides vélo plus haut sur sortie longue), désactivé par défaut.
    val trainedGut: Boolean = false
) {
    /** Tous les sports pratiqués (sport principal compris). */
    val sports: Set<Sport> get() = otherSports + listOfNotNull(mainSport)

    val ftpError: FieldError? get() = parseFtp(ftpText).exceptionOrNull()?.let { (it as FieldException).error }
    val weightError: FieldError? get() = parseWeight(weightText).exceptionOrNull()?.let { (it as FieldException).error }

    /** Le formulaire peut être enregistré : sport principal choisi, FTP et poids vides ou valides. */
    val isValid: Boolean get() = mainSport != null && ftpError == null && weightError == null

    /** Change le sport principal ; l'ancien reste pratiqué (il passe dans les autres sports). */
    fun withMainSport(sport: Sport): ProfileForm =
        copy(mainSport = sport, otherSports = otherSports - sport + listOfNotNull(mainSport?.takeIf { it != sport }))

    /** Coche / décoche un sport secondaire ; le sport principal reste toujours pratiqué. */
    fun toggleSport(sport: Sport): ProfileForm = when {
        sport == mainSport -> this
        sport in otherSports -> copy(otherSports = otherSports - sport)
        else -> copy(otherSports = otherSports + sport)
    }

    /**
     * Applique le formulaire au [profile] existant (les autres champs, dont l'avertissement accepté, sont
     * conservés). Lève [IllegalStateException] si le formulaire n'est pas valide : une valeur hors bornes n'est
     * jamais enregistrée (PRO-1 CA2).
     */
    fun applyTo(profile: UserProfile): UserProfile {
        check(isValid) { "Invalid profile form" }
        return profile.copy(
            mainSport = mainSport,
            sports = sports,
            ftpW = parseFtp(ftpText).getOrThrow(),
            weightKg = parseWeight(weightText).getOrThrow(),
            sweatProfile = sweatProfile,
            hydrationRhythmMin = hydrationRhythmMin,
            sipRemindersEnabled = sipRemindersEnabled,
            trainedGut = trainedGut
        )
    }

    companion object {
        /** Formulaire pré-rempli depuis un profil enregistré. */
        fun from(profile: UserProfile): ProfileForm = ProfileForm(
            mainSport = profile.mainSport,
            otherSports = profile.sports - setOfNotNull(profile.mainSport),
            ftpText = profile.ftpW?.toString().orEmpty(),
            weightText = profile.weightKg?.let(::formatWeight).orEmpty(),
            sweatProfile = profile.sweatProfile,
            hydrationRhythmMin = profile.hydrationRhythmMin,
            sipRemindersEnabled = profile.sipRemindersEnabled,
            trainedGut = profile.trainedGut
        )

        /** Entier, signe moins toléré (un nombre négatif est « hors bornes », pas « pas un nombre »). */
        private val INTEGER = Regex("""^-?\d+$""")

        /** Décimal simple : chiffres, éventuellement une virgule ou un point puis des chiffres (pas de « 1e2 »). */
        private val DECIMAL = Regex("""^-?\d+([.,]\d+)?$""")

        /** FTP en W, nombre entier ; vide = non renseignée. */
        fun parseFtp(text: String): Result<Int?> {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return Result.success(null)
            if (!INTEGER.matches(trimmed)) return failure(FieldError.NOT_A_NUMBER)
            // Trop de chiffres pour un Int : traité comme une saisie invalide (cas QA P-U01).
            val value = trimmed.toIntOrNull() ?: return failure(FieldError.NOT_A_NUMBER)
            return if (value in ProfileLimits.FTP_W) Result.success(value) else failure(FieldError.OUT_OF_RANGE)
        }

        /**
         * Poids en kg, virgule ou point décimal ; vide = non renseigné. Les bornes sont vérifiées sur la valeur
         * **saisie** (29,96 est refusé), puis la valeur est arrondie à 0,1 kg pour l'enregistrement.
         */
        fun parseWeight(text: String): Result<Double?> {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return Result.success(null)
            if (!DECIMAL.matches(trimmed)) return failure(FieldError.NOT_A_NUMBER)
            val raw = BigDecimal(trimmed.replace(',', '.'))
            val min = BigDecimal.valueOf(ProfileLimits.WEIGHT_KG.start)
            val max = BigDecimal.valueOf(ProfileLimits.WEIGHT_KG.endInclusive)
            if (raw < min || raw > max) return failure(FieldError.OUT_OF_RANGE)
            return Result.success(raw.setScale(1, RoundingMode.HALF_UP).toDouble())
        }

        /** 70.0 → « 70 », 61.5 → « 61,5 » (séparateur décimal français). */
        fun formatWeight(value: Double): String =
            BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
                .replace('.', ',')

        private fun failure(error: FieldError): Result<Nothing> = Result.failure(FieldException(error))
    }
}

private class FieldException(val error: FieldError) : IllegalArgumentException(error.name)
