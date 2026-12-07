# BUG-193 — Textes « clé Intervals.icu » restants hors « À propos » avec la connexion OAuth

- **Statut** : corrigé — fusionné dans develop avec le ticket 054 (PR #136, 04/12/2026) — statut précédent : corrigé dans le ticket 054 (branche `feature/054-oauth-intervals`), vérifié par la QA le 04/12/2026 (`docs/tests.md` § 102, Q-054-24) ; ouvert le 04/12/2026
- **Gravité** : mineure (texte inexact, aucun effet sur les données) ; à corriger **avant la version publiée** qui embarque l'OAuth, au même titre que `about_intervals` (ticket 102)
- **Lié à** : 102 (CA3), 054, ADR 008, `docs/publication/politique-de-confidentialite.md`

## Étapes
Trouvé à la revue du 102 : `grep -i "clé" app/src/main/res/values/*.xml` sur `feature/102-lien-confidentialite` (ee0bfd0).

## Attendu
Une fois la connexion OAuth en place (version publiée, la clé API étant réservée au debug selon la décision du porteur du 04/12), les textes visibles parlent de la **connexion** ou du **jeton de connexion** Intervals.icu, comme la politique de confidentialité (« ton jeton de connexion Intervals.icu ») et le nouveau texte `about_intervals`.

## Obtenu
Textes qui parlent encore de « clé » en dehors de l'écran de réglage Intervals.icu (que le 054 refait) :
- `strings_data.xml` : `data_import_text` (« Ta clé Intervals.icu n'est pas modifiée. »), `data_wipe_text` et `data_wipe_first_text` (« … et la clé Intervals.icu … »).
- `strings_home_intervals.xml` : `upcoming_unauthorized` (« Clé Intervals.icu refusée. »), `upcoming_check_key` (« Vérifier la clé ») ; l'ADR 008 prévoit pour OAuth « Connexion à Intervals.icu expirée » + « Se reconnecter ».
- `strings_intervals.xml` : `intervals_settings_*` (clé API) — attendu, refait par le 054 (lot 2).

La fiche 054 cite les textes de son écran (CA17, lot 2) mais pas explicitement ceux de « Mes données » (`strings_data.xml`).

## Piste
Ajouter à la fiche 054 un critère « plus aucun texte "clé" visible en mode OAuth hors du mode avancé debug », avec un test qui balaie les ressources (à l'image du test anti-vouvoiement).
