# Ticket 020 — Finitions : accessibilité, performance, batterie

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 015 à 019
- **Réf.** : architecture §11

## User stories / exigences couvertes
ENF-2, ENF-8, ENF-9, ENF-10, ENF-11.

## Critères d'acceptation
- [ ] ENF-9 : démarrage à froid ≤ 2 s sur S25 Ultra et sur un émulateur milieu de gamme (Baseline Profile si nécessaire) ; recalcul des jauges ≤ 100 ms.
- [ ] ENF-10 : cibles ≥ 48 dp, contraste WCAG AA (Accessibility Scanner), mode sombre complet.
- [ ] ENF-11 : tous les éléments interactifs libellés (TalkBack testé sur les parcours clés).
- [ ] ENF-2 : parcours complet en mode avion (calcul → ravito → échéancier → séance → historique → export).
- [ ] ENF-8 : mesure finale de batterie sur 6 h jointe.


## Note du ticket 011 (25/11/2026, revue R10)
- OkHttp est **forcé en 5.4.0** (`strictly`) sous Ktor 3.6.1, qui est compilé contre OkHttp 5.5.1 : OkHttp 5.5 exige compileSdk 37. Seul le GET Open-Meteo est vérifié ; il y a un risque de `NoSuchMethodError` sur un chemin non exercé.
- **À chaque montée de Ktor ou d'OkHttp, rejouer un appel réel** : « Récupérer la météo » sur émulateur, et l'appel Intervals.icu du ticket 018.
- Retirer `strictly` au passage à compileSdk 37.

### Décision du porteur (28/11/2026)
Accessibilité ramenée au **niveau minimal** (libellés pour les tests, cibles ≥ 48 dp, contrastes AA). Les vérifications TalkBack / Accessibility Scanner de ce ticket sont **retirées** du périmètre.
