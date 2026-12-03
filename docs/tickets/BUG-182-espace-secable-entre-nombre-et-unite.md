# BUG-182 — Espace sécable entre un nombre et son unité dans 77 textes : « 50 » en fin de ligne, « % d'humidité » à la suivante

- **Statut** : ouvert — à décider (designer / chef de projet), non corrigé en QA (changement transversal)
- **Gravité** : mineure (lisibilité, surtout à 200 % ; aucune valeur fausse)
- **Lié à** : BUG-101 (règle 4 du designer : « entre le nombre et son unité : U+00A0, inchangé »), `docs/design/024-j-specs.md` §1.3, BUG-181

## Étapes
1. Police du téléphone à 200 %, écran de 360 dp.
2. Calculer une sortie vélo de 4 h sans météo (20 °C, 50 % par défaut).
3. Regarder le conseil « À savoir » sous le totem du résultat.

## Attendu
Le nombre et son unité ne sont jamais séparés en fin de ligne (« 50 % » ensemble), comme le dit le §1.3.

## Obtenu
« Calculé pour 20 °C, 50 » puis « % d'humidité, » à la ligne suivante (capture QA `BUG-101-qa-resultat-200-*.png`, aussi chez le développeur). Le texte vient d'une ressource où l'espace entre `%2$s` et `%%` est une espace normale (sécable).

## Étendue
Recherche dans `app/src/main/res/values/*.xml` : **77 chaînes** où un paramètre est suivi d'une espace normale puis d'une unité (`g`, `mL`, `mg`, `°C`, `%%`, `W`, `kcal`, `kJ`, `km`, `m`, `L`), par exemple :
- `strings_engine.xml` : toutes les unités des étapes du calcul (`engine_unit_*` : « %1$s mg/h », « %1$s °C », « %1$s %% »…), avertissements et hypothèses ;
- `strings_result_j.xml` / `strings_home_intervals.xml` : `result_weather_unknown`, `result_weather_forecast`, le conseil du résultat ;
- `strings_fueling.xml` : jauges (« %1$s g sur %2$s g »), cibles, propositions ;
- `strings_products.xml` : résumé d'un produit (« %1$s mL », « %1$s mg de sodium »), aperçu par contenant ;
- `strings_reminders.xml` : notifications (« %1$s g glucides ») ; `strings_history.xml`, `strings_method.xml`, `strings_session.xml`.
Commande : `grep -nE '%[0-9]\$[sd] (g|mL|mg|°C|%%|W|kcal|kJ|km|m|L)([^a-zA-Z]|$)' app/src/main/res/values/*.xml`.
Les textes du kit J (`strings_result_j.xml` `nutrient_value_unit`, `strings_schedule.xml`…) utilisent déjà ` `.

## Piste
Remplacer l'espace par ` ` dans ces chaînes (mécanique, sans changer les mots), et ajouter un garde-fou JVM (aucune ressource « paramètre + espace normale + unité »). Les tests qui reconstruisent ces textes à la main avec une espace normale seront à adapter. Changement transversal sur de nombreux écrans : à valider avant (pas fait en QA de BUG-101).
