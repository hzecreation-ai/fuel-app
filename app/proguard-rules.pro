# Règles R8 de l'appli (ticket 103). Release seulement : le debug n'est pas minifié.
#
# Pas de « keep » global : chaque bibliothèque utilisant la réflexion fournit ses propres règles, appliquées
# automatiquement (liste complète dans app/build/outputs/mapping/release/configuration.txt) :
# - Room 2.8 : garde FuelDatabase_Impl (créée par réflexion à partir du nom de la base) ;
# - kotlinx.serialization 1.13 : garde Companion, INSTANCE et serializer() des classes @Serializable (routes typées
#   de Navigation, export app.fuel.backup, instantanés JSON) ;
# - Ktor 3.6, OkHttp 5, DataStore, Tink (protobuf interne), Navigation, Compose, coroutines.
# Les composants du manifeste (activités, service, récepteurs d'alarmes et de démarrage) sont gardés par AAPT.
# Ajouter une règle ici seulement si un essai en release minifiée montre un manque, avec son « pourquoi ».

# Navigation à routes typées (Routes.kt) : un argument de type enum est retrouvé à l'exécution par
# Class.forName(nom complet de l'enum). Renommé par R8, l'appli plante à l'ouverture de l'écran (constaté sur
# émulateur au ticket 103 : « Cannot find class with name app.fuel.data.model.ProductType? »). Garder le nom de
# chaque enum utilisé comme argument de route ; en ajouter un ici avec toute nouvelle route qui prend un enum.
# Garde-fou : RouteEnumKeepRulesTest (tests unitaires de app) échoue si un enum des routes manque ici.
-keep enum app.fuel.data.model.ProductType
-keep enum app.fuel.engine.Sport

# Plantages lisibles dans la Play Console : on garde les numéros de ligne et un nom de fichier source neutre ;
# mapping.txt (artefact du workflow Release, à déposer dans la Play Console) redonne classes et méthodes.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Garde-fou du CA4 (ticket 103, ADR 008 § 5) : la saisie de la clé API Intervals.icu est réservée au debug
# (BuildConfig.INTERVALS_API_KEY_ENTRY = false en release). Si une évolution la rendait de nouveau atteignable en
# release, R8 ferait échouer le build au lieu de la livrer.
-checkdiscard class app.fuel.feature.settings.IntervalsSettingsKt {
    void DevKeySection(...);
}
-checkdiscard class app.fuel.feature.settings.IntervalsSettingsViewModel {
    void saveAndTest(...);
}
