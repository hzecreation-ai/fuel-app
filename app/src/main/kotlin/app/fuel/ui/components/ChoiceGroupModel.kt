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
