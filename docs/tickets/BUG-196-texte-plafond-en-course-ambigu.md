# BUG-196 — « plafond conseillé en course » se lit « en compétition »

- **Statut** : à faire — proposition du PO (recette du 083), texte validé par le porteur (04/12/2026)
- **Gravité** : mineure (texte)

## Constat
`engine_warning_capped_at_soft_cap_running` (`app/src/main/res/values/strings_engine.xml`) : « Ta cible est ramenée à %1$s g/h, le plafond conseillé en course : en courant, ton intestin tolère moins bien de forts apports. »
Un traileur peut lire « en course » = « en compétition », et le texte laisse croire à un plafond propre à la course à pied alors que c'est le plafond général.

## Attendu
- [ ] Texte : « Ta cible est ramenée à %1$s g/h, le plafond conseillé : à pied, ton intestin tolère moins bien de forts apports. » (espace insécable U+00A0 avant « g/h », `NumberUnitSpaceGuardTest`).
- [ ] Aucun autre texte n'emploie « en course » au sens « en courant » de façon ambiguë (rechercher et lister ; corriger seulement si même ambiguïté, sinon le signaler).
- [ ] Tests qui reconstruisent ce texte mis à jour ; aucune logique du moteur changée (`ENGINE_VERSION` inchangée).
