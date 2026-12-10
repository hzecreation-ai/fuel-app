package app.fuel.ui.components

/**
 * Répartition des options d'un [ChoiceGroup] en rangées (pure, testée en JVM, ADR 009 R3). Largeurs en pixels.
 * Une option garde au moins sa largeur naturelle (libellé sur une ligne) : c'est ce qui évite de couper un mot ; à
 * 200 % de police, les options passent donc en plusieurs rangées au lieu de rétrécir.
 */
object ChoiceGroupModel {
    /**
     * Nombre d'options de chaque rangée, dans l'ordre : on remplit une rangée tant que les largeurs naturelles et
     * les écarts tiennent dans [available] ; une option plus large que la rangée occupe une rangée seule.
     */
    fun rows(natural: List<Int>, available: Int, gap: Int): List<Int> {
        val rows = mutableListOf<Int>()
        var count = 0
        var used = 0
        natural.forEach { width ->
            val needed = if (count == 0) width else used + gap + width
            if (count > 0 && needed > available) {
                rows += count
                count = 1
                used = width
            } else {
                count++
                used = needed
            }
        }
        if (count > 0) rows += count
        return rows
    }

    /**
     * Nombre de colonnes d'une grille de tuiles de même largeur (ticket 084-j, maquette 084-a § 1 : 4 sports sur une
     * rangée, 2 rangées de 2 à 200 %) : le plus grand diviseur de [count] (rangées pleines) pour lequel chaque tuile
     * garde au moins la plus grande largeur minimale ([minWidths] : le plus long mot du libellé, qui passe à la ligne
     * entre deux mots, jamais au milieu d'un mot). Une colonne si rien d'autre ne tient.
     */
    fun tileColumns(minWidths: List<Int>, available: Int, gap: Int): Int {
        val count = minWidths.size
        if (count == 0) return 1
        val widest = minWidths.max()
        return (count downTo 1).filter { count % it == 0 }.firstOrNull { columns ->
            (available - gap * (columns - 1)) / columns >= widest
        } ?: 1
    }

    /** Largeurs égales de [columns] tuiles sur [available] (le reste de la division va aux premières). */
    fun tileWidths(columns: Int, available: Int, gap: Int): List<Int> {
        val free = (available - gap * (columns - 1)).coerceAtLeast(0)
        val share = free / columns
        val extra = free % columns
        return List(columns) { i -> share + if (i < extra) 1 else 0 }
    }

    /**
     * Largeurs des options d'une rangée : chacune reçoit sa largeur naturelle plus une part égale de la place
     * restante, pour que la rangée remplisse [available] ; une option seule trop large est ramenée à [available]
     * (son libellé passe alors à la ligne entre deux mots). Le reste de la division va aux premières options.
     */
    fun rowWidths(natural: List<Int>, available: Int, gap: Int): List<Int> {
        if (natural.isEmpty()) return emptyList()
        val free = available - natural.sum() - gap * (natural.size - 1)
        if (free <= 0) return natural.map { minOf(it, available) }
        val share = free / natural.size
        val extra = free % natural.size
        return natural.mapIndexed { i, width -> width + share + if (i < extra) 1 else 0 }
    }
}
