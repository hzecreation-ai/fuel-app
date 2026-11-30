package app.fuel

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.fuel.feature.onboarding.AppGate
import app.fuel.feature.onboarding.AppViewModel
import app.fuel.ui.FuelApp
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val appViewModel: AppViewModel by viewModels {
        viewModelFactory {
            initializer { AppViewModel((application as FuelApplication).container.data.profileRepository) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Écran de démarrage gardé tant que le profil n'est pas lu : pas de flash de l'accueil ni d'écran vide.
        installSplashScreen().setKeepOnScreenCondition { appViewModel.gate.value == AppGate.LOADING }
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            // Filet de sécurité : un « arrêt forcé » (ou la veille profonde One UI) annule les alarmes sans
            // prévenir l'appli ; à chaque ouverture on reprogramme la séance en cours (sans effet s'il n'y en a pas).
            // Pas dans Application.onCreate : le processus démarre aussi pour les alarmes elles-mêmes.
            val container = (application as FuelApplication).container
            container.appScope.launch(CoroutineName("open-reschedule")) { container.liveSession.reschedule() }
        }
        enableEdgeToEdge()
        setContent {
            FuelTheme {
                FuelApp(appViewModel)
            }
        }
    }
}
