# BUG-137 — Accueil : pas de profil d'intensité sur une séance enregistrée venue d'Intervals.icu

- **Statut** : à corriger — signalé par le porteur sur le S25 (02/12/2026)
- **Gravité** : mineure
- **Lié à** : 064 (lignes « Cette semaine »), 026 (profil d'intensité)

## Constat
Dans « Cette semaine », une séance **enregistrée dans l'appli** et venue d'Intervals.icu (ex. « Endurance + Strides 55min », pastille « À composer ») n'affiche pas son profil d'intensité, alors que « Tout voir » l'affiche et que les séances Intervals.icu non enregistrées l'ont.

## Attendu
- Toute ligne de séance (appli ou Intervals.icu) qui a des étapes d'intensité affiche son profil, comme au 026, dans « Cette semaine » et « Tout voir ».
- Une séance sans étapes n'affiche rien.

## Critères d'acceptation
- [ ] CA1 : séance de l'appli importée d'Intervals.icu avec étapes ⇒ profil visible sur sa ligne.
- [ ] CA2 : séance sans étapes ⇒ aucun profil.
- [ ] CA3 : police 200 % sur 360 dp : rien de rogné.

## Même capture : départ « 00:00 »
Une séance Intervals.icu posée sans heure puis **enregistrée** dans l'appli s'affiche « 00:00 » (ou 09:00 par défaut). La règle BUG-115 (heure inconnue) ne couvre que les séances non enregistrées. À vérifier : si l'enregistrement garde l'information « heure inconnue » (`startTimeDefaulted` ou équivalent), l'afficher sans heure ; sinon, le noter pour le PO (limite connue de BUG-115).
