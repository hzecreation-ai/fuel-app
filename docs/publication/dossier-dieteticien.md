# Kerozen — dossier de relecture pour un diététicien du sport (version 1.1.0)

Merci de votre relecture. Les détails et toutes les références sont dans `engine/SOURCES.md`.
Repères : **[F]** fondé sur une source publiée ; **[P]** choix prudent du projet, sans source qui fixe la valeur exacte.

## 1. Ce que fait l'appli
- Appli Android, pour **adultes** (18 ans et plus). Le sportif saisit sa séance (sport, durée, intensité, météo, poids, profil de sudation) ; l'appli calcule **ce qu'il faut prendre pendant l'effort** : glucides (g/h), eau (mL/h), sodium (mg/h), puis propose ses produits et les horaires des prises.
- Principe : **prescrire, pas contrôler**. L'appli dit quoi prendre ; elle ne mesure ni ne vérifie ce qui est consommé.
- Avertissements déjà affichés : « ne remplace pas l'avis d'un médecin ou d'un diététicien » ; avis médical conseillé en cas de diabète, maladie rénale, cardiaque, hypertension, grossesse, allaitement ou trouble du comportement alimentaire ; « repères généraux, pas un avis médical ». Toujours : « bois selon ta soif ».
- Sports : vélo, course, trail, natation (publiés en 1.0.0) ; **triathlon ajouté en 1.1.0**. Valeurs par défaut sans saisie : 70 kg, 20 °C, 50 % d'humidité, sudation moyenne.

## 2. Règles à valider
**Glucides.** Vélo avec capteur : dépense mesurée (kJ ≈ kcal) × part glucidique selon l'intensité × part à remplacer selon la durée ÷ 4 kcal/g. Sans capteur et course : table durée × intensité ressentie (ex. 1 h 30 « Tempo » = 35 g/h). Plafond selon la durée (vélo) : 60 g/h jusqu'à 1 h 15, 80 g/h à 2 h, 90 g/h dès 2 h 30 ; « intestin entraîné » (case du profil) : jusqu'à 120 g/h dès 2 h 30. Course, trail : 90 g/h au plus. [F] Jeukendrup 2014, Thomas/Erdman/Burke 2016, Smith 2013 ; [P] paliers exacts.
**Eau.** Sueur estimée (profils 500 / 800 / 1 200 mL/h modulés par chaleur, humidité, intensité, poids) ; l'eau vise une perte de 2 % du poids sur la séance ; garde-fous : eau **≤ 80 % de la sueur estimée** et **≤ 1 200 mL/h** ; plancher 300 mL/h, qui cède devant la limite des 80 %. [F] objectif < 2 % (Sawka 2007) et risque d'hyponatrémie par excès d'eau (Hew-Butler 2015) ; [P] 80 %, 300 et 1 200 mL/h.
**Sodium.** Eau × concentration de la sueur (500 / 850 / 1 300 mg/L selon le profil « peu / moyen / très salé »), entre 200 et 1 500 mg/h, jamais plus concentré que la sueur la plus salée. [F] Baker 2016 (≈ 825 mg/L en moyenne) ; [P] valeurs du profil.
**Natation.** Piscine : rien pendant. Eau libre : prises seulement si un ravitaillement est déclaré et au-delà de 90 min, toutes les 30 min, première vers 45-60 min ; glucides ≤ 60 g/h (90 g/h au-delà de 2 h 30 avec intestin entraîné), ≤ 60 g et ≤ 300 mL par arrêt ; eau ≤ 400 mL/h. Sueur dans l'eau : 0,2 L/h (< 18 °C), 0,3 (18-24 °C), 0,5 (24-28 °C), 0,8 (> 28 °C), 0,5 au moins avec combinaison dès 22 °C. Avertissement « eau chaude » au-delà de 28 °C (24 °C en combinaison). [F] mesures peu nombreuses (Cox 2002, Macaluso 2011) ; [P] toutes les valeurs.
**Triathlon.**
- Rien pendant la natation (eau libre, sans ravitaillement) ni pendant T1 et T2. Le besoin de glucides de la nage est reporté sur le vélo, dans son plafond ; l'eau et le sodium ne sont jamais reportés. [P]
- Vélo : premiers glucides à 15 min, eau dès le départ. Course : ≤ 60 g/h (90 g/h intestin entraîné). [F] ordre de grandeur, Jeukendrup 2014 ; [P] application après le vélo (Pfeiffer 2012).
- Format court (≤ 2 h 30 au total) : 30-60 g/h ; total ≤ 75 min ou segment ≤ 30 min : pas de glucides. [F] Thomas 2016 ; [P] seuils.
- Perte de poids **cumulée** : natation sans boisson, **transitions comptées sans boisson** au débit de sueur du segment suivant. [P]
- **Une seule marge de 2 %** pour tout le triathlon (2 % − natation − transitions), répartie entre vélo et course au prorata de leur sueur. [F] objectif < 2 % sur l'effort entier ; [P] répartition.
- **Eau de la course ≤ 800 mL/h**, l'excédent reporté sur le vélo dans ses garde-fous (80 %, 1 200 mL/h) ; ce qui ne passe pas reste en perte. [F] 0,4-0,8 L/h (ACSM) ; [P] seuil et report.
- **Avertissement si la perte cumulée dépasse 2 %** : « Même en suivant ces repères, tu perdras probablement plus de 2 % de ton poids sur tout le triathlon […] Ne te force pas à boire plus pour compenser : bois selon ta soif. Ralentis si tu te sens mal, surtout à la chaleur. »

**Cas limites connus.** XXL (≈ 12 h 30) toujours averti, même à 10 °C : 20 % de la sueur jamais remplacés suffisent à dépasser 2 %. XXL à 30 °C : 6,35 % prévus, parce que la course est plafonnée à 800 mL/h et que le vélo est déjà à 80 % de sa sueur (le plafond échange de la perte contre la tolérance digestive). L à 20 °C et 80 % d'humidité : averti (≈ 2,15 %).

## 3. Exemples réels (moteur v12, 70 kg, sudation moyenne, 20 °C et 50 % sauf mention)
| Cas (identifiant du corpus) | Glucides | Eau | Sodium | Perte prévue |
|---|---|---|---|---|
| Vélo 2 h, FTP 210 W, IF 0,70 (`durations-0041`) | 47,6 g/h | 300 mL/h (sueur 600) | 255 mg/h | 0,86 % |
| Course 1 h 30 « Tempo » (`durations-0019`) | 35 g/h | 300 mL/h (sueur 800) | 255 mg/h | 1,07 % |
| Natation eau libre 3 h, ravitaillement, combinaison (`swim-water-0054`) | 55 g/h, 4 arrêts | 240 mL/h (80 % de 300) | 204 mg/h | 0,26 % |
| Triathlon S : 18 / 3 / 40 / 2 / 27 min (`tri-presets-0001`) | vélo 30 · course 0 g/h | 300 · 300 mL/h | 255 · 255 mg/h | 1,35 % |
| Triathlon M : 32 / 4 / 75 / 2 / 52 min (`tri-presets-0017`) | vélo 51 · course 25 g/h | 376 · 444 mL/h | 319 · 378 mg/h | 2,00 % |
| Triathlon L : 40 / 5 / 175 / 3 / 125 min (`tri-presets-0033`) | vélo 82 · course 60 g/h | 572 · 783 mL/h | 486 · 665 mg/h | 2,00 % |
| Triathlon XXL : 80 / 8 / 375 / 5 / 285 min (`tri-presets-0049`) | vélo 89 · course 60 g/h | 480 · 800 mL/h | 408 · 680 mg/h | 3,51 %, averti |
| Triathlon XXL à 30 °C, 60 % (`tri-presets-0050`) | vélo 89 · course 60 g/h | 643 · 800 mL/h | 546 · 680 mg/h | 6,35 %, averti |

Triathlon : natation / T1 / vélo / T2 / course ; rien pendant la natation et les transitions.

## 4. Questions (répondez par oui / non, ou par une valeur)
1. Plafond des glucides selon la durée (60 g/h jusqu'à 1 h 15, 80 g/h à 2 h, 90 g/h dès 2 h 30) : acceptable ?
2. 120 g/h dès 2 h 30 si le sportif coche « intestin entraîné » : acceptable ? Sinon, quel plafond ?
3. Course 1 h 30 « Tempo » à 35 g/h, au-dessus du repère d'environ 30 g/h pour 1-2 h : acceptable ?
4. Eau au plus 80 % de la sueur estimée : bonne marge ? Sinon, quel pourcentage ?
5. Eau au plus 1 200 mL/h : oui ? Sinon, quelle valeur ?
6. Plancher de 300 mL/h (qui cède devant la limite des 80 %) : oui ?
7. Sodium = eau × 500 / 850 / 1 300 mg/L, entre 200 et 1 500 mg/h : oui ?
8. Table de sueur dans l'eau (0,2 / 0,3 / 0,5 / 0,8 L/h) : oui ?
9. Natation : eau ≤ 400 mL/h et ≤ 300 mL par arrêt : oui ?
10. Natation : glucides ≤ 60 g/h et ≤ 60 g par arrêt, aucune prise sous 90 min : oui ?
11. Triathlon : reporter sur le vélo les glucides non pris en nageant (dans le plafond du vélo) : oui ?
12. Triathlon : course plafonnée à 60 g/h (90 g/h intestin entraîné) : oui ?
13. Format court (≤ 2 h 30) : 30-60 g/h, rien si total ≤ 75 min ou segment ≤ 30 min : oui ?
14. Transitions comptées sans boisson, au débit de sueur du segment suivant : oui ?
15. Une seule marge de 2 % pour tout le triathlon, répartie au prorata de la sueur : oui ?
16. Eau de la course du triathlon ≤ 800 mL/h, excédent reporté sur le vélo : oui ? Sinon, quelle valeur ?
17. Seuil d'avertissement à 2 % de perte cumulée : oui ? Sinon, quelle valeur ?
18. Dans l'avertissement, la formulation « Ne te force pas à boire plus pour compenser : bois selon ta soif » (qui remplace « Ne bois pas plus que les repères pour compenser ») vous convient-elle ?
19. XXL à 30 °C, 6,35 % prévus : l'avertissement suffit-il (oui), ou l'appli doit-elle aussi conseiller de réduire l'allure ou de renoncer (non) ?
20. Collation de 30 à 60 g dans l'heure avant le départ, au plus tard 15 min avant : oui ?
21. Récupération : 24 à 30 g de glucides dans les 15 min après : oui ?
