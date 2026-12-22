package com.fantasyidler.data.model

/**
 * Elder Isle content whitelists — used to filter gathering targets, cooking/smithing/crafting
 * recipes, and firemaking logs down to isle-only entries when the player is sailed. Mainland
 * items simply won't show up in the isle Skills sheets.
 */
/** Progress toward one Elder set: [owned] of [size] pieces of [style]. */
data class ElderSetProgress(val style: String, val owned: Int, val size: Int) {
    val isComplete: Boolean get() = owned == size
}

object ElderContent {
    const val STYLE_MELEE  = "melee"
    const val STYLE_RANGED = "ranged"
    const val STYLE_MAGIC  = "magic"

    val ORES  = setOf("mythrite_ore", "abyssal_ore", "voidsteel_ore", "starforged_ore")
    val TREES = setOf("coastal_pine", "grove_oak", "abyssal_tree", "starwood_tree")
    val FISH  = setOf("raw_tidepool_crab", "raw_grove_bass", "raw_lavafin", "raw_deepwater_ray")
    val LOGS  = setOf("coastal_pine_log", "grove_oak_log", "abyssal_log", "starwood_log")
    /** Farming is not an elder skill — no elder crops exist. */
    val CROPS = emptySet<String>()

    /** Smithing on the isle covers bars AND all elder armor (armor was moved off Crafting). */
    val SMITHING_RECIPES = setOf(
        "mythrite_bar", "abyssal_bar", "voidsteel_bar", "starforged_bar",
        "coastal_helm", "coastal_platebody", "coastal_platelegs", "coastal_boots",
        "grove_helm", "grove_platebody", "grove_platelegs", "grove_boots",
        "volcanic_helm", "volcanic_platebody", "volcanic_platelegs", "volcanic_boots",
        "elder_helm", "elder_platebody", "elder_platelegs", "elder_boots",
        "elder_cape", "elder_shield", "elder_signet_ring", "elder_amulet",
    )
    val COOKING_RECIPES  = setOf("tidepool_crab", "grove_bass", "lavafin", "deepwater_ray")
    /** Crafting is not an elder skill anymore; armor lives on Smithing. */
    val CRAFTING_RECIPES = emptySet<String>()
    val FLETCHING_RECIPES = emptySet<String>()   // no elder fletching yet
    val HERBLORE_RECIPES  = emptySet<String>()   // no elder herblore yet
    val RUNES             = emptySet<String>()   // no elder runes yet
    /** Isle agility courses. Their success rate uses elder Agility level on isle. */
    val AGILITY_COURSES   = setOf(
        "elder_coastal_run",
        "elder_grove_traverse",
        "elder_volcano_scramble",
        "elder_abyssal_ascent",
    )

    /** The Elder armour sets, by combat style. Melee is the original 8-piece set. */
    val MELEE_SET = listOf(
        "elder_helm", "elder_platebody", "elder_platelegs", "elder_boots",
        "elder_cape", "elder_shield", "elder_signet_ring", "elder_amulet",
    )
    val RANGED_SET = listOf(
        "elder_coif", "elder_hide_body", "elder_chaps", "elder_hide_boots",
        "elder_ranger_ring", "elder_ranger_amulet",
    )
    val MAGIC_SET = listOf(
        "elder_hood", "elder_robe_top", "elder_robe_bottom", "elder_mage_boots",
        "elder_mage_ring", "elder_mage_amulet",
    )
    val ALL_SETS: List<List<String>> = listOf(MELEE_SET, RANGED_SET, MAGIC_SET)

    fun setFor(style: String): List<String> = when (style) {
        STYLE_RANGED -> RANGED_SET
        STYLE_MAGIC  -> MAGIC_SET
        else         -> MELEE_SET
    }

    /** Every Elder armour piece, all three styles. */
    val ALL_PIECES: Set<String> = ALL_SETS.flatten().toSet()

    /** Equipment slot of each Elder piece, as in equipment.json. */
    val PIECE_SLOTS: Map<String, String> = mapOf(
        "elder_helm" to "head", "elder_platebody" to "body", "elder_platelegs" to "legs",
        "elder_boots" to "boots", "elder_cape" to "cape", "elder_shield" to "shield",
        "elder_signet_ring" to "ring", "elder_amulet" to "necklace",
        "elder_coif" to "head", "elder_hide_body" to "body", "elder_chaps" to "legs",
        "elder_hide_boots" to "boots", "elder_ranger_ring" to "ring", "elder_ranger_amulet" to "necklace",
        "elder_hood" to "head", "elder_robe_top" to "body", "elder_robe_bottom" to "legs",
        "elder_mage_boots" to "boots", "elder_mage_ring" to "ring", "elder_mage_amulet" to "necklace",
    )

    /** Embedded stones after an embed, and the stones that go back to the inventory. */
    data class SigilEmbedResult(val embedded: Map<String, String>, val refunded: List<String>)

    /**
     * Other Elder pieces in the same equipment slot as [pieceKey] that hold a stone. Sigil stones
     * count once per slot across the three sets, so embedding into [pieceKey] moves these out.
     */
    fun sameSlotStonePieces(embedded: Map<String, String>, pieceKey: String): List<String> {
        val slot = PIECE_SLOTS[pieceKey] ?: return emptyList()
        return embedded.keys.filter { it != pieceKey && PIECE_SLOTS[it] == slot }
    }

    /**
     * Embeds [stoneKey] into [pieceKey]. The piece's previous stone and any stone in another
     * Elder piece of the same slot come out and are refunded.
     */
    fun embedSigil(embedded: Map<String, String>, pieceKey: String, stoneKey: String): SigilEmbedResult {
        val cleared = sameSlotStonePieces(embedded, pieceKey) + pieceKey
        val refunded = cleared.mapNotNull { embedded[it] }
        return SigilEmbedResult(embedded = (embedded - cleared.toSet()) + (pieceKey to stoneKey), refunded = refunded)
    }

    /**
     * The stones that give bonuses: at most one per equipment slot (melee set first, then
     * ranged, then magic), so the cap stays at eight stones however many sets are crafted.
     * Keys that are not Elder pieces count as their own slot.
     */
    fun countedSigils(embedded: Map<String, String>): Map<String, String> {
        val order = ALL_SETS.flatten()
        val sorted = embedded.entries.sortedBy { e -> order.indexOf(e.key).let { if (it < 0) Int.MAX_VALUE else it } }
        val seenSlots = mutableSetOf<String>()
        return sorted
            .filter { (key, _) -> seenSlots.add(PIECE_SLOTS[key] ?: "key:$key") }
            .associate { it.key to it.value }
    }

    /** True when [inventory] holds every piece of at least one Elder set (any one style). */
    fun hasFullSet(inventory: Map<String, Int>): Boolean =
        ALL_SETS.any { set -> set.all { (inventory[it] ?: 0) >= 1 } }

    /**
     * Progress of the set the player is furthest along: highest owned/size ratio, a complete
     * set always winning. Ties go melee, then ranged, then magic.
     */
    fun bestSetProgress(inventory: Map<String, Int>): ElderSetProgress {
        val styled = listOf(
            STYLE_MELEE to MELEE_SET, STYLE_RANGED to RANGED_SET, STYLE_MAGIC to MAGIC_SET,
        ).map { (style, set) ->
            ElderSetProgress(style, set.count { (inventory[it] ?: 0) >= 1 }, set.size)
        }
        return styled.firstOrNull { it.isComplete }
            ?: styled.reduce { best, next ->
                if (next.owned * best.size > best.owned * next.size) next else best
            }
    }
}
