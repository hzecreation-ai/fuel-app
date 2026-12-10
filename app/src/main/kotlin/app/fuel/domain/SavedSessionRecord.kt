package app.fuel.domain

import kotlinx.serialization.Serializable

/** Séance déjà enregistrée depuis ce parcours (BUG-014) : ce qui a été enregistré, et sous quel identifiant. */
@Serializable
data class SavedSessionRecord(val id: Long, val request: SessionRequest, val startAtMillis: Long)

/** Séance à modifier introuvable ou en lecture seule (ticket 023, CA4). */
enum class EditUnavailable { NOT_FOUND, READ_ONLY }
