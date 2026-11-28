package app.fuel.data.model

import kotlinx.serialization.json.Json

/**
 * Configuration JSON unique pour **tout** ce qui est persisté ou exporté : instantanés produit, et côté `:app`
 * les colonnes `paramsJson`, `inputsJson`, `calcDetailsJson` de la séance (paramètres, entrée et étapes du moteur).
 *
 * - `encodeDefaults = true` : les valeurs par défaut (dont les `formatVersion`) sont écrites. Sans lui, une
 *   valeur égale à son défaut serait omise, et un changement de défaut dans une version ultérieure modifierait
 *   silencieusement la relecture d'une séance ancienne (reproductibilité, ENF-13).
 * - `ignoreUnknownKeys = true` : une donnée écrite par une version plus récente reste lisible.
 */
val PersistenceJson: Json = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}
