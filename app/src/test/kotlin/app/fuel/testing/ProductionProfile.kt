package app.fuel.testing

import androidx.datastore.preferences.core.edit
import app.fuel.data.prefs.profileDataStore
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment

/**
 * Vide le profil du **vrai** DataStore (`Context.profileDataStore`). Ce DataStore est créé une seule fois par
 * processus (délégué `preferencesDataStore`) et garde ses données en mémoire : sous Robolectric, il survit d'un test
 * à l'autre dans la même JVM, alors que l'application et ses fichiers sont recréés. Un test qui l'écrit (avertissement
 * santé accepté, profil rempli via `FuelApp()`) doit le remettre à zéro ; un test qui dépend du premier lancement
 * aussi, avant de démarrer (ticket 020 : l'ordre des classes diffère en CI).
 */
fun resetProductionProfile() = runBlocking {
    RuntimeEnvironment.getApplication().profileDataStore.edit { it.clear() }
    Unit
}
