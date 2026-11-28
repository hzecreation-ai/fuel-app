# Design 015 — Séance en cours (+ ressenti 016)

> designer-ux, 28/11/2026 — **à valider par le porteur avant implémentation**. Palette et règles d'effort : `principes.md`. Maquette : `015-seance-en-cours.svg`.

## Contexte d'usage
Téléphone en poche de maillot, sur le cintre ou à la main en courant ; plein soleil, gants, vibrations, quelques secondes d'attention. La majorité des interactions passeront par la **notification** (téléphone verrouillé) ou la **montre/compteur** (relais, lecture seule). L'écran de l'appli doit donc être un **résumé d'un coup d'œil** + 2 grosses actions.

## Écran « Séance en cours »

Thème : **toujours sombre** pendant la séance (fond `#000000`), quel que soit le thème de l'appli ; option « Garder l'écran allumé » (désactivée par défaut, batterie ENF-8). Pas de barre de navigation du bas (plein écran, retour = revient à l'accueil, la séance continue).

Zones de haut en bas :

1. **Barre d'état séance** (40 dp) : pastille « EN COURS » (primary) ou « EN PAUSE » (warn, clignotement lent désactivable) · nom de la séance (16 sp, 1 ligne).
2. **Chrono** : temps écoulé hors pauses, 72 sp Bold tabulaire, `1:12:45`. Sous-ligne 16 sp : « sur 2 h 30 · fin prévue 12:15 ».
3. **Carte « Prochaine prise »** (tertiary ambre, la zone la plus visible) :
   - « Prochaine prise dans » 16 sp, puis **compte à rebours 64 sp** `6:20` (min:s ; « MAINTENANT » quand échue).
   - Quoi prendre, 24 sp Medium, 2 lignes max : « 1 gel + 150 mL de boisson ».
   - Apport 14 sp : « 25 g glucides · 150 mL · 120 mg sodium ».
   - Quand la prise est échue : carte en pleine intensité + vibration ; les boutons Pris/Sauté s'activent en mode « principal ». Avant l'échéance, les boutons restent disponibles (prendre en avance).
4. **Actions** (zone du pouce) : deux boutons côte à côte, **≥ 72 dp de haut**, demi-largeur chacun, 12 dp d'écart :
   - « ✓ Pris » (plein, primary) — à gauche ;
   - « Sauté » (contour) — à droite.
   - Après action : haptique + snackbar 5 s « Prise notée — Annuler ».
5. **Cumul réalisé vs cible à cet instant** : 3 barres horizontales (glucides, eau, sodium), chacune :
   - libellé + valeur `85 / 100 g` (20 sp tabulaire) ;
   - barre (8 dp) avec repère de la cible actuelle ;
   - état en texte + icône : « OK » (✓ vert), « En retard » (▼ ambre/warn), « En avance » (▲ neutre). Pas de rouge sauf avertissement de sécurité (ex. trop d'eau sans sodium : « Ajoutez du sodium »).
6. **Barre basse** : « Pause » / « Reprendre » (bouton tonal 56 dp) · « Liste des prises » (texte) · « Terminer » (contour error, **appui long 1 s** avec anneau de progression ; libellé d'aide « Maintenir pour terminer »). Un appui court affiche « Maintenez pour terminer la séance ».

**États**
| État | Affichage |
|---|---|
| Pause | chrono figé et grisé, pastille « EN PAUSE · 3:10 », carte prise : « Rappels suspendus » ; bouton « Reprendre » devient le bouton plein principal |
| Dernière prise faite | carte prise : « Plus de prise prévue » + « Fin prévue dans 12 min » |
| Rappels dégradés (autorisation retirée) | bandeau error en haut : « Rappels peut-être en retard — Vérifier » → écran Rappels & batterie |
| Prise manquée (> 10 min sans action) | ligne discrète sous la carte : « 1 prise sans réponse » → liste |

## Notification permanente (FGS) et écran verrouillé
- Canal « Séance en cours » (silencieux, persistant) : 
  - titre : `Prochaine : gel + 150 mL · 6 min`
  - texte : `1:12 écoulé · 85/100 g glucides`
  - chronomètre système (`setUsesChronometer`) ; actions : « Pris », « Sauté », « Pause ».
- Canal « Prises » (alerte, son + vibration, visible sur écran verrouillé `VISIBILITY_PUBLIC`) à l'échéance : titre `Gel + 150 mL boisson`, texte `25 g glucides · prise 4/9`, actions « Pris » / « Sauté ». La notification de prise précédente est annulée à chaque nouvelle (évite le regroupement, note 002).
- Aucun contenu sensible : visibilité publique acceptable.

## Relais Forerunner 265S / Edge 1030 (≤ 40 caractères)
L'écran de la montre n'affiche bien que le **titre** et le début du texte ; le titre doit se suffire :
- Titre de la notification « Prises » (≤ 40 car.) : **`Gel + 150 mL boisson`** — format `<produit> + <quantité>`, abrégé si besoin (`2 gels + 300 mL`, `Barre 40 g + eau 200 mL`).
- Texte (≤ 40 car.) : **`25 g glucides · prise 4/9`**.
- Ne pas relayer la notification permanente (canal silencieux, à désactiver dans Garmin Connect : documenté dans la page d'aide).
- Pas d'emoji ni d'accent critique en début de titre (rendu Garmin incertain : à vérifier au protocole 002).
- Actions Pris/Sauté non attendues sur la montre (lecture seule) ; si Garmin les propose, elles doivent marcher (mêmes PendingIntent).

## Fin de séance → formulaire de ressenti (016)
Après appui long « Terminer » : écran **« Séance terminée »** (retour au thème de l'appli) :
- Résumé : durée, « 7 prises sur 9 », totaux réalisés vs prévus (3 lignes).
- **Ressenti** (cibles ≥ 56 dp, une question par bloc) :
  - « Énergie pendant la séance » : 5 boutons segmentés « Très faible · Faible · Correcte · Bonne · Excellente » ;
  - « Estomac » : « Rien à signaler · Gêne légère · Troubles » ;
  - « Soif » : « Pas soif · Un peu · Très soif » ;
  - « Crampes » : interrupteur Oui/Non ;
  - « Note libre » (facultative).
- Boutons : « Enregistrer le ressenti » (plein) · « Plus tard » (texte ; rappel possible depuis l'historique).

## Critères d'acceptation UI (testables)
- [ ] SEC-1 : l'écran utilise le thème sombre (fond `#000000`) même si l'appli est en clair (test Compose sur la couleur de fond).
- [ ] SEC-2 : chrono ≥ 64 sp, compte à rebours ≥ 56 sp, chiffres tabulaires (pas de « saut » de largeur entre 1:11 et 1:12).
- [ ] SEC-3 : Pris et Sauté ≥ 72 dp de haut, ≥ 8 dp d'écart, `contentDescription` « Prise faite : gel + 150 mL » / « Prise sautée : … ».
- [ ] SEC-4 : après Pris/Sauté : haptique, snackbar « Annuler » 5 s, et l'annulation remet la prise `PENDING`/`FIRED`.
- [ ] SEC-5 : chaque barre de cumul affiche l'état en texte (« OK », « En retard », « En avance ») ; aucune information par couleur seule.
- [ ] SEC-6 : « Terminer » n'agit qu'après 1 s d'appui long ; appui court = message d'aide ; TalkBack propose une action personnalisée « Terminer la séance » avec confirmation.
- [ ] SEC-7 : en pause, chrono figé, rappels suspendus, bouton principal « Reprendre ».
- [ ] SEC-8 : titres et textes des notifications « Prises » ≤ 40 caractères (test unitaire sur le formateur, cas : 1 produit, 2 produits, noms longs tronqués proprement).
- [ ] SEC-9 : la notification permanente montre prochaine prise + délai + chrono, avec actions Pris / Sauté / Pause fonctionnelles écran verrouillé.
- [ ] SEC-10 : lisible à 200 % de police sans chiffre tronqué (cartes passent sur plusieurs lignes, l'écran défile).
- [ ] SEC-11 : « Terminer » → écran « Séance terminée » avec formulaire de ressenti ; « Plus tard » ne perd pas la séance (`DONE`, ressenti vide).
- [ ] SEC-12 : captures `docs/captures/015-en-cours.png`, `015-pause.png`, `015-notification.png`, photo du relais montre et compteur.
