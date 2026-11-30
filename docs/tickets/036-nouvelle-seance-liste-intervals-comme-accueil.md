# Ticket 036 — Nouvelle séance : liste Intervals.icu présentée comme sur l'accueil

- **Statut** : à faire — demande du porteur (30/11/2026)
- **Taille** : S/M
- **Dépendances** : 022 et 026 (séances Intervals.icu sur l'accueil, vignettes), 018 (Intervals.icu)

## Besoin (porteur)
Quand on appuie sur « Nouvelle séance » puis qu'on choisit « depuis Intervals.icu », une liste de séances s'affiche. Cette liste doit reprendre **la même présentation que l'accueil** : vignettes ou cartes du 026, avec le sport, la durée et le profil d'intensité. Elle doit aussi porter le badge **« Enregistrée »** sur les séances déjà enregistrées dans l'appli.

## Critères d'acceptation
- [ ] CA1 : la liste de choix Intervals.icu réutilise les composants de l'accueil (026), sans les dupliquer, avec le même ordre et le même regroupement par jour.
- [ ] CA2 : badge « Enregistrée » sur une séance déjà présente dans l'appli, identique à celui de l'accueil. Toucher une séance enregistrée ouvre la séance existante au lieu d'en créer un doublon.
- [ ] CA3 : états chargement, erreur, hors ligne et « non connecté » identiques à ceux de l'accueil.
- [ ] CA4 : mode sombre, cibles ≥ 48 dp, tests, captures `docs/captures/036-*.png`.
