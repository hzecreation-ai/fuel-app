package app.fuel.ui

import app.fuel.engine.Sport

/** Verbe du titre selon le sport (ticket 063, D3) : « tu roules », « tu cours », « tu cours … en trail », sinon « tu t'entraînes ». */
enum class HeadlineVerb {
    RIDE,
    RUN,
    TRAIL,

    /** « tu nages » (natation, ticket 084-c). */
    SWIM,

    /** « tu fais un triathlon » (séance `MULTISPORT`, BUG-212) : jamais déduit du sport, voir `SessionEntity.headlineVerb()`. */
    TRIATHLON,
    TRAIN;

    companion object {
        // Le verbe de chaque sport est déclaré dans `SportUi` (ticket 083).
        fun of(sport: Sport?): HeadlineVerb = sport?.ui?.headlineVerb ?: TRAIN
    }
}
