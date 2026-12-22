package com.fantasyidler.simulator

/**
 * Elder Blade Oil: melee's per-fight consumable, the counterpart of ranged's arrows and
 * magic's runes. It is not a potion, so it stacks with whatever potion is drunk. A melee
 * session burns one oil at start when the player owns any.
 */
object BladeOil {

    const val ITEM_KEY = "elder_blade_oil"

    /** Percent added to melee max hit while the blade is coated. */
    const val DAMAGE_PCT = 10

    /** True for every style that swings a blade: anything but ranged and magic. */
    fun appliesTo(combatStyle: String): Boolean = combatStyle != "ranged" && combatStyle != "magic"

    /** The melee damage percent a session gets: [DAMAGE_PCT] for melee with oil on hand, else 0. */
    fun damagePctFor(combatStyle: String, owned: Int): Int =
        if (appliesTo(combatStyle) && owned > 0) DAMAGE_PCT else 0
}
