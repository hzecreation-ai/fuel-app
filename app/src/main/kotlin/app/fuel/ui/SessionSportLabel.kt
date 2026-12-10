package app.fuel.ui

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import app.fuel.R
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionFormat
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.storedMultisportRequestOrNull
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue

/**
 * Sport d'une séance avec sa variante d'eau (ticket 084-j, maquette 084-a § 5 : « Natation · Piscine ») ; le sport seul
 * pour un sport sans variante, ou si la variante enregistrée n'est pas une de celles du sport (catalogue). Pur.
 */
fun sportWithVenue(resources: Resources, sport: Sport, venue: WaterVenue?): String {
    val label = resources.getString(sport.labelRes())
    val shown = venue?.takeIf { it in sport.waterVenues } ?: return label
    return resources.getString(R.string.session_sport_venue, label, resources.getString(shown.labelRes()))
}

/** [sessionSportLabel] d'une séance enregistrée (accueil, historique, fiche). */
@Composable
fun SessionEntity.sportLabel(): String = sessionSportLabel(LocalResources.current, this)

/** Libellé affiché d'un format de triathlon (porteur, 10/12/2026) : S, M, L, XXL ; `null` = « Libre ». */
@StringRes
fun TriathlonPreset?.formatLabelRes(): Int = when (this) {
    TriathlonPreset.SPRINT -> R.string.session_tri_format_s
    TriathlonPreset.STANDARD -> R.string.session_tri_format_m
    TriathlonPreset.HALF -> R.string.session_tri_format_l
    TriathlonPreset.FULL -> R.string.session_tri_format_xxl
    null -> R.string.session_tri_format_free
}

/**
 * « Triathlon · M » (« Triathlon » en Libre) : ce qui remplace le sport d'un triathlon partout où une séance est
 * listée (ticket 085-d1, maquette § 5) ; suivi de la durée, il donne « Triathlon · M · 2 h 45 ». Pur.
 */
fun triathlonLabel(resources: Resources, preset: TriathlonPreset?): String {
    val word = resources.getString(R.string.sport_triathlon)
    return if (preset ==
        null
    ) {
        word
    } else {
        resources.getString(R.string.session_sport_venue, word, resources.getString(preset.formatLabelRes()))
    }
}

/** Nom par défaut d'un triathlon saisi à la main : « Triathlon M » (« Triathlon » en Libre). Pur. */
fun triathlonDefaultName(resources: Resources, preset: TriathlonPreset?): String = if (preset == null) {
    resources.getString(R.string.sport_triathlon)
} else {
    resources.getString(R.string.session_tri_default_name, resources.getString(preset.formatLabelRes()))
}

/** Sport d'une séance enregistrée, ou « Triathlon · M » pour un triathlon (jamais « Vélo », ticket 085-d1). Pur. */
fun sessionSportLabel(resources: Resources, session: SessionEntity): String =
    if (session.format == SessionFormat.MULTISPORT) {
        triathlonLabel(resources, session.storedMultisportRequestOrNull()?.preset)
    } else {
        sportWithVenue(resources, session.sport, session.waterVenue)
    }

/** Icône d'une séance enregistrée : celle du sport, celle du triathlon pour une séance `MULTISPORT` (ticket 085-d1). */
@DrawableRes
fun SessionEntity.iconRes(): Int =
    if (format == SessionFormat.MULTISPORT) R.drawable.ic_sport_triathlon else sport.iconRes()

/** Nom d'une séance : son nom s'il en a un, sinon son sport, ou « Triathlon M » pour un triathlon (ticket 085-d1). */
@Composable
fun SessionEntity.displayName(): String {
    originName?.takeIf { it.isNotBlank() }?.let { return it }
    val resources = LocalResources.current
    return if (format == SessionFormat.MULTISPORT) {
        triathlonDefaultName(resources, storedMultisportRequestOrNull()?.preset)
    } else {
        resources.getString(sport.labelRes())
    }
}

/** Verbe de la phrase d'accueil d'une séance de l'appli : « tu fais un triathlon » pour un triathlon (BUG-212). */
fun SessionEntity.headlineVerb(): HeadlineVerb =
    if (format == SessionFormat.MULTISPORT) HeadlineVerb.TRIATHLON else HeadlineVerb.of(sport)
