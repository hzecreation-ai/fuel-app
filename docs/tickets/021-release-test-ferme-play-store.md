# Ticket 021 — Build signé et test fermé Play Store

- **Statut** : en cours — partie technique en revue (branche `feature/021-release-kerozen`) ; actions de compte réservées au porteur
- **Taille** : M
- **Dépendances** : 020 ; nom de l'appli et package définitifs (D4 : « Kerozen », `com.hze.kerozen`, porteur 04/12/2026)
- **Réf.** : architecture §10 et §12 ; ENF-4, ENF-12, H3, Q3

## User stories couvertes
Livraison du MVP (Q3 : test fermé puis public).

## Critères d'acceptation
- [ ] Workflow `release.yml` (déclenchement manuel) produisant un AAB signé avec la clé d'upload fournie par le porteur via les secrets GitHub ; Play App Signing activé.
- [x] `docs/deploiement.md` (agent devops) : procédure de build, signature et dépôt.
- [ ] Politique de confidentialité publiée (données locales ; seuls appels sortants : Open-Meteo et Intervals.icu ; suppression).
- [ ] Play Console renseignée par le porteur : Sécurité des données, déclaration du type de service de premier plan + vidéo, alarmes exactes, classification du contenu, public adulte.
- [ ] Piste **test fermé** ouverte ; si l'accès production est visé, ≥ 12 testeurs inscrits 14 jours consécutifs (règle des comptes développeur personnels récents).
- [ ] Aucune publication ni push sans accord explicite du porteur.


## Note du ticket 011 (25/11/2026, revue R4)
Politique de confidentialité et section « Sécurité des données » du Play Store :
- **Position approximative** : lue une seule fois au moment de « Récupérer la météo », après une explication et l'accord de l'utilisateur (`ACCESS_COARSE_LOCATION` seulement).
- Elle est **envoyée arrondie (~1 km) à Open-Meteo** (tiers, Suisse) pour la prévision, avec l'adresse IP inhérente à tout appel réseau, **puis oubliée** : jamais enregistrée, journalisée ni exportée.
- Seules la température, l'humidité et leur source sont gardées dans la séance.
- Play Console, « Sécurité des données » : position approximative « collectée » (transmise hors de l'appareil), éphémère (non stockée), facultative, pour une fonctionnalité de l'appli (météo), non partagée à des fins publicitaires.

### Note héritée (porteur, 28/11/2026)
- Logo Intervals.icu : utilisé dans l'appli pour l'usage personnel (ticket 022). **Avant toute publication**, vérifier ses conditions d'utilisation (marque) et le remplacer par un pictogramme original + texte si nécessaire.

## Réalisation (devops, 04/12/2026)
Branche `feature/021-release-kerozen` (depuis `docs/021-nom-kerozen`). Partie technique seulement : aucune clé, aucun secret, aucun envoi.

- [x] **Nom D4** : `applicationId = "com.hze.kerozen"`, `app_name` « Kerozen » (lanceur, À propos, notifications système), fichier d'export proposé `kerozen-export-AAAAMMJJ.json`, titre du README. Inchangés volontairement : `namespace` et packages `app.fuel`, classes `Fuel*`, thème `Theme.Fuel`, base `fuel.db`, DataStore, alias du coffre `fuel_secret_master_key`, format d'export `app.fuel.backup` (un export de « Fuel » s'importe donc dans Kerozen), actions et URI internes des rappels (`app.fuel.reminders.action.*`, `fuel://…`), tags de log. Aucun User-Agent n'est défini (Ktor par défaut) ; canaux de notification sans nom d'appli.
- [x] **Signature** : `signingConfigs.release` lu dans `KEROZEN_KEYSTORE_PATH`, `KEROZEN_KEYSTORE_PASSWORD`, `KEROZEN_KEY_ALIAS`, `KEROZEN_KEY_PASSWORD` (ou propriétés `kerozen.signing.*`), appliqué seulement si les 4 sont présentes ; erreur explicite si partielles. `.gitignore` couvre `*.jks`, `*.keystore`, `keystore.properties`.
- [x] **Versions** : `kerozen.versionCode` / `kerozen.versionName` dans `gradle.properties`, surchargeables par `-P` ou par les entrées du workflow, validées à la configuration. Règle écrite dans `docs/deploiement.md` (« Versions »). R8 laissé désactivé (point à trancher).
- [x] **Workflow** `.github/workflows/release.yml` : `workflow_dispatch` (entrées `version_code`, `version_name`), keystore décodé depuis `KEROZEN_UPLOAD_KEYSTORE_BASE64`, `spotlessCheck lint test :app:bundleRelease`, vérification de la signature, AAB publié en artefact (30 jours). Aucun envoi vers le Play Store.
- [x] **Documentation** : `docs/deploiement.md`, section « Publication (ticket 021) » (clé d'upload, base64, secrets, workflow, Play Console, Play App Signing, 12 testeurs / 14 jours, passage Fuel → Kerozen par export / import, actions réservées au porteur, points à trancher).
- [x] **Vérifié en local** : suite complète verte ; `:app:bundleRelease` sans clé (AAB non signé) et avec une clé jetable hors dépôt, supprimée ensuite (AAB signé, `com.hze.kerozen`).
- [ ] Reste au porteur : critère 1 (secrets, premier run, Play App Signing), critères 3 à 5 (voir la liste ordonnée dans `docs/deploiement.md`).
