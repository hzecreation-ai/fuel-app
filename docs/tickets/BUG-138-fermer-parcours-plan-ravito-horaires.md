# BUG-138 — Plan, ravito, horaires : pouvoir fermer sans démarrer ni revenir en arrière

- **Statut** : à corriger — demandé par le porteur sur le S25 (02/12/2026)
- **Gravité** : moyenne (ergonomie)
- **Lié à** : 062 (coque, barre masquée sur les détails), 066, 069, 070

## Constat
Sur « Horaires des prises », les seules sorties sont « Démarrer la séance » et la flèche de retour, qui ramène à l'écran précédent (plan, ravito…). Le porteur veut **fermer** l'écran directement.

## Attendu
- Une action « Fermer » (icône croix, cible ≥ 48 dp, description « Fermer ») en haut à droite des écrans du parcours d'une séance : **Voir le plan**, **Composer le ravito**, **Horaires des prises** (et le résultat d'une séance enregistrée s'il fait partie du même parcours).
- « Fermer » ramène à l'**écran racine de l'onglet d'origine** (en général l'Accueil), en vidant la pile du parcours.
- Les protections de saisie restent : s'il y a des modifications non enregistrées, la boîte de confirmation (BUG-112) s'affiche avant de fermer.
- La flèche de retour garde son comportement (écran précédent).

## Critères d'acceptation
- [ ] CA1 : croix « Fermer » présente sur les écrans listés, ≥ 48 dp.
- [ ] CA2 : depuis l'accueil → plan → ravito → horaires, « Fermer » ramène à l'accueil en un appui ; le retour système ensuite quitte l'appli comme depuis l'accueil (pile vidée).
- [ ] CA3 : modifications non enregistrées ⇒ boîte BUG-112 ; « Annuler » reste sur l'écran.
- [ ] CA4 : ouvert depuis un autre onglet (ex. Historique), « Fermer » ramène à cet onglet.

## Même capture : « Départ prévu à 00:00 »
L'écran des horaires d'une séance Intervals.icu posée sans heure affiche « Départ prévu à 00:00 ». Voir BUG-137 (heure inconnue après enregistrement).
