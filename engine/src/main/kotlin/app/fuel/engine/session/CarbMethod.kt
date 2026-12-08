package app.fuel.engine.session

/**
 * Méthode de calcul des glucides retenue par le moteur pour une séance (ticket 111, décision D2 de l'architecte) :
 * [POWER] = vélo avec puissance (CAL-1), [PERCEIVED] = méthode sans capteur (CAL-2). Seule source de la règle :
 * [SessionEngine.carbMethod] ; l'appli lit la méthode du résultat (`SessionCalculation.carbMethod`), jamais la saisie.
 */
enum class CarbMethod { POWER, PERCEIVED }
