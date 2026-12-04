# Ticket 079 — Réglages J (2/2) : mes données, « À propos », « Comment c'est calculé »

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
- **Taille** : S/M
- **Dépendances** : 058
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.14 ; tickets 017, 019 ; HIS-5, INF-2, ENF-4
- **Parallélisme** : en même temps que 077 et 078 (ce ticket possède `DataSettings.kt`, `DataSettingsScreens.kt`, `AboutScreen.kt`, `MethodScreen.kt`, `MethodFacts.kt` ; `Attributions.kt` a reçu la ligne de la police au 057) et que les autres écrans.

## Objectif
Les pages de données et de texte de J : actions d'export, d'import et de suppression claires ; textes longs en `bodyLarge`, pleine largeur de lecture.

## Périmètre
- `DataSettingsScreens.kt`, `DataSettings.kt` : export et import (progression puis message), « Supprimer toutes mes données » en `Danger` avec confirmation.
- `AboutScreen.kt`, `MethodScreen.kt` : `SectionHeader` de J, textes en `bodyLarge`, liens en `accentText`, `InfoBlock` pour les mises en garde.

## Critères d'acceptation
- [ ] CA1 : « Supprimer toutes mes données » n'est jamais citron et demande confirmation ; comportement ENF-4 inchangé.
- [ ] CA2 : textes de santé et de calcul inchangés (comparaison des ressources).
- [ ] CA3 : à 200 %, aucun texte coupé ; les titres de section restent annoncés comme titres.
- [ ] CA4 : attribution Open-Meteo et licence de la police visibles dans « À propos ».

## Tests existants impactés
`DataSettingsScreenTest`, `DataSettingsScreenQaTest`, `DataSettingsQaTest`, `DataSettingsCaptureTest`, tests du 019 : textes conservés.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : mes données, confirmation de suppression, « À propos », « Comment c'est calculé » → `docs/captures/079-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (02/12/2026)

### Fait
- **Mes données** (`DataSettingsScreens.kt`) : chaque action est un bloc du kit (`SegmentedBlock` : titre annoncé comme titre, explication, `FuelButton` pleine largeur de 48 dp). « Exporter » en `Primary`, « Importer un fichier » en `Outline`, « Supprimer toutes mes données » en `Danger` (contour et libellé corail, jamais citron). Pendant une opération : phrase annoncée et barre de progression, bouton de l'opération en chargement, les autres désactivés ; puis message en toutes lettres : réussite sur fond « dans la cible » avec coche, échec dans l'`ErrorBanner` du kit. Dialogues : action en `Danger` (« Remplacer mes données », « Continuer », « Tout supprimer »), « Annuler » en `Text` ; la double confirmation ENF-4 est inchangée.
- **À propos** (`AboutScreen.kt`) : en-tête (nom, versions) dans un bloc ; `SectionHeader` du kit ; textes en `bodyLarge` pleine largeur ; liens en lignes `accentText` avec chevron (cible ≥ 48 dp, rôle bouton) à la place des boutons à contour. Les avis de licence reproduits tels quels (OFL de Google Sans Flex, SLF4J, Protocol Buffers) restent en `bodySmall`. Attribution Open-Meteo (CC BY 4.0) et police Google Sans Flex (SIL OFL 1.1, texte complet) toujours présentes.
- **Comment c'est calculé** (`MethodScreen.kt`) : paragraphes et sources en `bodyLarge` ; la mise en garde « repères de départ » (`method_estimate`) dans un `InfoBlock` (Info).
- `DataSettings.kt` (ViewModel), `MethodFacts.kt` et `Attributions.kt` : inchangés. Aucune ressource texte modifiée (CA2 : `git diff develop -- app/src/main/res` est vide).
- Nouveau test de captures `SettingsDataTextJCaptureTest` (ignoré sans `FUEL_CAPTURES_DIR`).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.settings.*" --tests "app.fuel.ui.theme.*"` (tests 017 et 019 conservés et passants, débordement à 200 %, garde-fou 061).
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu>/docs/captures FUEL_CAPTURES_PREFIX=avant|apres ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.settings.SettingsDataTextJCaptureTest"` → `docs/captures/079-{avant,apres}-*-{100,200}-{clair,sombre}.png` (mes données, export en cours, import terminé, import refusé, confirmation d'import, suppression 1 et 2, à propos, méthode).
- Sur le téléphone : Réglages › Mes données (exporter, importer, supprimer puis annuler aux deux étapes), › À propos (ouvrir un lien), › Comment c'est calculé.

### Hypothèses
- « Remplacer mes données » (import) est traité comme une action destructrice (`Danger`) : il efface ce qui n'est pas dans le fichier.
- L'avertissement santé d'« À propos » reste le composant partagé `DisclaimerText` (onboarding, hors périmètre, déjà en `bodyLarge`) plutôt qu'un `InfoBlock`, pour garder chaque phrase intacte et cherchable par les tests.
- Captures : à 200 %, les dialogues ne grossissent pas (fenêtre à part, l'échelle de police du test ne s'y applique pas) ; la barre de progression indéterminée apparaît figée.

### Libellés renommés
Aucun. Aucun test retiré.

## Revue + QA (02/12/2026)
Une seule passe (revue de code et QA), tête `46b8c8a`, détail dans `docs/tests.md` §73.

**Verdict : favorable au merge**, sous réserve de l'installation sur le S25 et de l'accord du porteur. Un défaut préexistant fiché (BUG-152), non bloquant pour ce ticket.

- Revue : kit réutilisé (`SegmentedBlock`, `FuelButton`, `ErrorBanner`, `InfoBlock`, `SectionHeader`), aucune valeur visuelle en dur, aucun ViewModel / moteur / donnée / ressource modifié, fichiers dans le périmètre. Comportements du 017 conservés (double confirmation ENF-4, import confirmé, boutons désactivés pendant une opération, messages en toutes lettres). « Remplacer mes données » en `Danger` : juste (action destructrice, §3.14 ; BUG-112 ne vise que les boîtes « Quitter sans enregistrer ? »). Hypothèses du développeur acceptées.
- CA1 : OK (aucun pixel citron dans les actions de suppression et d'import, clair et sombre ; ENF-4 inchangé).
- CA2 : OK (`git diff origin/develop...HEAD -- app/src/main/res` vide).
- CA3 : OK pour les écrans et les boîtes à 200 % réels (textes entiers, titres annoncés comme titres, boutons ≥ 48 dp) ; **BUG-152** (mineur, préexistant depuis le 017) : dans la boîte d'import à 200 %, « Annuler » recouvre le bas de « Remplacer mes données » passé sur deux lignes.
- CA4 : OK (Open-Meteo CC BY 4.0 et Google Sans Flex SIL OFL 1.1 avec texte complet).
- Contrastes AA clair et sombre : OK. Conflit avec le 078 : aucun fichier commun (voir §73.1).
- Tests ajoutés : `SettingsDataTextJQaTest` (7 + 1 ignoré pour BUG-152).
- Suite complète : appli 1 599 tests (115 ignorés), données 158 (1), moteur 439, 0 échec ; spotless, lint et assemblage verts.
- Reste sur le S25 : boîtes à 200 % (import : BUG-152 ; suppression), export / import / suppression réels, liens d'« À propos », accord du porteur.
