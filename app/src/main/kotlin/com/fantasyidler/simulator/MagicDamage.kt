package com.fantasyidler.simulator

import com.fantasyidler.data.json.EquipmentData
import com.fantasyidler.data.json.SpellData

/**
 * Single source of truth for a spell's max hit. Every place that builds a magic session or
 * shows magic "strength" calls [spellMaxHit], so the formula lives here only.
 */
object MagicDamage {

    /**
     * Max hit of a spell with [spellBase] max hit and [gearDamage] total magic damage gear.
     * [magicLevel] (level plus prestige bonuses, not potions) and [paysRunes] (true when the
     * cast consumes runes) are threaded through for the level-and-gear curve that follows;
     * they are not used yet.
     */
    @Suppress("UNUSED_PARAMETER")
    fun spellMaxHit(spellBase: Int, magicLevel: Int, gearDamage: Int, paysRunes: Boolean): Int =
        spellBase + gearDamage

    /** True when [weapon] gives infinite runes for [spell], so casting it costs nothing. */
    fun staffCoversRunes(weapon: EquipmentData?, spell: SpellData?): Boolean =
        spell != null && (weapon?.infiniteRunes == "all" || weapon?.infiniteRunes == spell.runeType)
}
