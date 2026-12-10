# Ticket 120 — Lien de la politique de confidentialité vers le site Kerozen (Cloudflare)

- **Statut** : en revue — décision du porteur (09/12/2026)
- **Taille** : XS
- **Priorité** : 1 (cohérence avec la Play Console avant publication)
- **Dépendances** : ticket 102 (lien dans « À propos ») ; page `site/confidentialite.html` en ligne sur Cloudflare Pages

## Contexte
Le ticket 102 a ajouté dans « À propos » un lien vers la politique publiée sur Google Sites (https://sites.google.com/view/kerozen-confidentialite). Depuis, le site Kerozen (https://kerozen.pages.dev, Cloudflare Pages) publie le même texte sur https://kerozen.pages.dev/confidentialite (spec `docs/design/site-kerozen.md` § 4.1, option A).

## Décision du porteur (09/12/2026)
La Play Console déclare https://kerozen.pages.dev/confidentialite comme politique de confidentialité ; l'appli doit pointer vers la même adresse. La page Google Sites **reste en ligne** : les versions déjà installées et Intervals.icu y renvoient. Elle devient une copie ; la page du site est la référence.

## Critères d'acceptation
- [x] CA1 : le lien « Lire la politique de confidentialité » de « À propos » ouvre https://kerozen.pages.dev/confidentialite (même composant et même comportement qu'avant).
- [x] CA2 : l'adresse reste écrite à un seul endroit (`PRIVACY_POLICY_URL`), testée ; aucune autre occurrence de l'ancienne adresse dans le code de l'appli.
- [x] CA3 : `site/confidentialite.html` dit que cette page est la référence et que la page Google Sites reste une copie.
- [x] CA4 : documentation à jour par notes datées, sans réécrire l'historique : `docs/deploiement.md`, `docs/publication/politique-de-confidentialite.md`, `docs/design/site-kerozen.md`, fiche 102.

## Réalisation (développeur, 09/12/2026)
Branche `fix/120-lien-confidentialite-cloudflare`, depuis `develop`.

### Fait
- **CA1, CA2** : `PRIVACY_POLICY_URL` vaut `https://kerozen.pages.dev/confidentialite` (KDoc complétée) ; `AboutPrivacyTest` (valeur de la constante, ouverture via `UriHandler`) et `AboutMethodScreensTest` (liste des 10 liens) attendent la nouvelle adresse. Plus aucune occurrence de l'ancienne adresse dans `app/` ; elle ne reste que dans les notes historiques (`docs/`, fiche 102, `docs/tests.md` Q-102-1) et dans le commentaire du site qui la cite comme copie.
- **CA3** : commentaire d'en-tête de `site/confidentialite.html` : la page est la référence depuis le 09/12/2026, Google Sites reste en ligne comme copie (même texte, règle « reporté aux deux endroits le même jour » inchangée). Le texte visible de la page n'a pas changé.
- **CA4** : notes datées du 09/12/2026 ajoutées aux quatre documents.

### Fichiers
- `app/src/main/kotlin/app/fuel/feature/settings/AboutScreen.kt`
- `app/src/test/kotlin/app/fuel/feature/settings/AboutPrivacyTest.kt`
- `app/src/test/kotlin/app/fuel/feature/settings/AboutMethodScreensTest.kt`
- `site/confidentialite.html`
- `docs/deploiement.md`, `docs/publication/politique-de-confidentialite.md`, `docs/design/site-kerozen.md`, `docs/tickets/102-lien-politique-de-confidentialite.md`

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.settings.*About*"`
- Sur téléphone : Réglages › À propos › « Lire la politique de confidentialité » ouvre https://kerozen.pages.dev/confidentialite dans le navigateur.
- Vérifier que https://sites.google.com/view/kerozen-confidentialite reste accessible (rien à faire côté appli).
