package com.fantasyidler.simulator

import com.fantasyidler.data.json.EquipmentData
import com.fantasyidler.data.json.SpellData

/**
 * Single source of truth for a spell's max hit. Every place that builds a magic session or
 * shows magic "strength" calls [spellMaxHit], so the formula lives here only.
 */
object MagicDamage {

    /**
     * Added to gear damage in the curve's second factor, the same role as the `+ 64` in melee's
     * max hit. Higher values make level matter more for lightly geared casters. Magic sits well
     * below melee's 64 because spells carry their own base damage: at 64 the curve alone put
     * mid-game casters 10-50% ahead of melee before any robe bonus.
     */
    const val GEAR_OFFSET = 16

    /** Divisor of the level-and-gear curve; 640 is melee's. Higher values shrink the curve's bonus. */
    const val CURVE_DIVISOR = 640

    /** Percent bonus to the curve when the cast consumes runes, paying for the rune cost with damage. */
    const val RUNE_COST_BONUS_PCT = 10

    /**
     * Max hit of a spell with [spellBase] max hit: the base plus a curve shaped like melee's,
     * `(magicLevel + gearDamage) * (gearDamage + GEAR_OFFSET) / CURVE_DIVISOR`, scaled up by
     * [RUNE_COST_BONUS_PCT] when [paysRunes] is true. [magicLevel] is level plus prestige bonus
     * plus any magic potion. Computed in Long so extreme inputs cannot overflow.
     */
    fun spellMaxHit(spellBase: Int, magicLevel: Int, gearDamage: Int, paysRunes: Boolean): Int {
        val runePct = if (paysRunes) 100 + RUNE_COST_BONUS_PCT else 100
        val curve = (magicLevel.toLong() + gearDamage) * (gearDamage + GEAR_OFFSET) * runePct /
            (CURVE_DIVISOR * 100L)
        return (spellBase + curve).toInt()
    }

    /** True when [weapon] gives infinite runes for [spell], so casting it costs nothing. */
    fun staffCoversRunes(weapon: EquipmentData?, spell: SpellData?): Boolean =
        spell != null && (weapon?.infiniteRunes == "all" || weapon?.infiniteRunes == spell.runeType)
}
