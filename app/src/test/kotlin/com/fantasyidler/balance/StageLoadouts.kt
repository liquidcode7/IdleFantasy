package com.fantasyidler.balance

import com.fantasyidler.balance.BalanceData.Companion.intOr
import com.fantasyidler.balance.BalanceData.Companion.items
import com.fantasyidler.data.json.EnemyData
import com.fantasyidler.data.json.EnemySpawn
import com.fantasyidler.data.json.EquipmentData
import com.fantasyidler.simulator.ArrowStats
import com.fantasyidler.simulator.MagicDamage
import com.fantasyidler.simulator.TowerScaling
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * One player setup. [style] is "melee", "ranged" or "magic"; the melee defense stat it hits
 * (attack or strength) follows the weapon's `combat_style`, as in the game. [potion] is a
 * herblore.json key. [enchanted] applies the double Legendary Empowered convention to every
 * enchantable piece. [bladeOil] is only for the separate oil check, never in band rows.
 */
data class Loadout(
    val style: String,
    val level: Int,
    val gear: List<String>,
    val enchanted: Boolean = false,
    val spell: String? = null,
    val arrow: String? = null,
    val paysRunes: Boolean = false,
    val potion: String? = null,
    val bladeOil: Boolean = false,
)

/** A place to fight at a level, with each style's best setup there. */
data class Stage(
    val level: Int,
    val where: String,
    val spawns: List<EnemySpawn>,
    val foes: Map<String, EnemyData>,
    val melee: Loadout,
    val ranged: Loadout?,
    val magicRunes: Loadout,
    val magicFree: Loadout?,
)

/**
 * Best obtainable setups per style at each stage. Dungeon stages are a port of
 * `balance-report/gen_stages.py`: an item counts at level L when its requirements are met and
 * its source is open by L (recipe level, a drop from a dungeon recommended at or below L,
 * thieving loot, Merchants' Guild stock, shop stock, skill capes at 99). Raid, Tower, heirloom
 * and Elder items are left out of dungeon stages; [endgameTiers] covers them.
 */
object StageLoadouts {

    const val ELDER = "elder"
    const val ENCHANTED = "enchanted"
    val TOWER_FLOORS = listOf(1, 100, 250, 500, 1000)

    private const val CLOSED = Int.MAX_VALUE
    private const val MAX_LEVEL = 99
    private val ARMOR_SLOTS = listOf("head", "body", "legs", "boots", "cape", "ring", "necklace")
    private val EXCLUDED_PREFIXES = listOf("heirloom_", "tower_")
    private val EXCLUDED_ITEMS = setOf("ancient_signet", "midas_band")
    private const val ELDER_PREFIX = "elder_"
    private const val MAX_PICK_PASSES = 6

    // ------------------------------------------------------------------ dungeon stages

    /**
     * One stage per dungeon at its recommended level, plus abyssal_depths at 99. [includeElder]
     * exists only to reproduce the old gen_stages.py output (which let Elder smithing in).
     */
    fun dungeonStages(data: BalanceData, withPotions: Boolean, includeElder: Boolean = false): List<Stage> {
        val gate = sourceGates(data, includeElder)
        val ordered = data.dungeons.values
            .map { it.recommendedLevel to it.name }
            .sortedWith(compareBy({ it.first }, { it.second })) + (MAX_LEVEL to "abyssal_depths")
        return ordered.map { (rawLevel, name) ->
            val level = maxOf(rawLevel, 1)
            val spawns = data.dungeons.getValue(name).enemySpawns
            val potionFor = { style: String -> if (withPotions) bestPotion(data, style, level) else null }
            val pick = Picker(data, gate, level, spawns, data.enemies, potionFor)
            val (runes, free) = pick.magic()
            Stage(
                level = level,
                where = name,
                spawns = spawns,
                foes = data.enemies,
                melee = pick.melee() ?: error("No melee weapon at $level"),
                ranged = pick.ranged(),
                magicRunes = runes ?: error("No rune-paying magic at $level"),
                magicFree = free,
            )
        }
    }

    /** Lowest level each equipment item becomes obtainable; [CLOSED] when it never does here. */
    private fun sourceGates(data: BalanceData, includeElder: Boolean): Map<String, Int> {
        val gate = data.equipment.keys.associateWith { CLOSED }.toMutableMap()
        fun lower(key: String, level: Int) { gate[key]?.let { gate[key] = minOf(it, level) } }

        for (file in listOf("smithing", "crafting", "fletching")) {
            data.recipeLevels(file).forEach { (k, lv) -> lower(k, lv) }
        }
        val enemyLevel = mutableMapOf<String, Int>()
        for (d in data.dungeons.values) for (s in d.enemySpawns) {
            enemyLevel[s.enemy] = minOf(enemyLevel[s.enemy] ?: CLOSED, d.recommendedLevel)
        }
        for ((key, enemy) in data.enemies) {
            val lv = enemyLevel[key] ?: continue
            (enemy.dropTable.map { it.item } + enemy.alwaysDrops.map { it.item }).forEach { lower(it, lv) }
        }
        for (npc in data.thievingNpcs) {
            val o = npc.jsonObject
            val lv = o.intOr("level_required", 1)
            o["loot_table"]?.jsonArray?.forEach { lower(it.jsonObject["item"]!!.jsonPrimitive.content, lv) }
        }
        val market = data.marketplace
        market.getValue("merchants_guild").items().forEach { (k, v) -> lower(k, v.jsonObject.intOr("mercantile_level_required", 1)) }
        market.getValue("equipment").items().keys.forEach { lower(it, 1) }
        market.getValue("buy_back_capes").items().keys.forEach { lower(it, MAX_LEVEL) }

        for ((k, v) in data.equipment) {
            val excluded = EXCLUDED_PREFIXES.any(k::startsWith) || v.heirloomSkill != null || k in EXCLUDED_ITEMS ||
                (!includeElder && k.startsWith(ELDER_PREFIX))
            if (excluded) gate[k] = CLOSED
        }
        return gate
    }

    /**
     * Best-in-slot choices at one level, scored by expected DPS ([StyleDps.meanDps]) against this
     * stage's spawns with the stage potion applied, so speed, accuracy and every bonus count.
     * Armor starts from the style's stat-first key; then the weapon (with its arrow or spell) and
     * each armor slot take turns picking their best response until nothing changes. Candidates
     * are ordered by the stat-first key (strongest first, JSON order on equal keys), so a DPS tie
     * keeps the pick that key would make.
     */
    private class Picker(
        private val data: BalanceData,
        private val gate: Map<String, Int>,
        private val level: Int,
        private val spawns: List<EnemySpawn>,
        private val foes: Map<String, EnemyData>,
        private val potionFor: (String) -> String?,
    ) {
        private val eq = data.equipment

        /** The loadout with the highest [StyleDps.meanDps] here; the first wins ties. */
        private fun bestByDps(candidates: List<Loadout>): Loadout? = candidates
            .map { it to StyleDps.meanDps(it, spawns, foes, data) }
            .maxWithOrNull(compareBy { it.second })?.first

        fun available(key: String): Boolean =
            gate.getValue(key) <= level && eq.getValue(key).requirements.values.all { it <= level }

        /** Available items of [slot], strongest by [key] first (stable for equal keys). */
        private fun slotItems(slot: String, key: Comparator<EquipmentData>): List<String> =
            eq.filter { (k, v) -> v.slot == slot && available(k) }.keys
                .sortedWith { a, b -> key.compare(eq.getValue(b), eq.getValue(a)) }

        /**
         * Weapon and armor chosen together. [weaponOptions] lists the weapon-side candidates for a
         * given armor list; armor fills [ARMOR_SLOTS] in order. Alternates best weapon for the
         * armor and best item per slot for that weapon until a full pass changes nothing.
         */
        private fun bestLoadout(key: Comparator<EquipmentData>, weaponOptions: (List<String>) -> List<Loadout>): Loadout? {
            val slots = ARMOR_SLOTS.map { slotItems(it, key) }.filter { it.isNotEmpty() }
            var armor = slots.map { it.first() }
            var best = bestByDps(weaponOptions(armor)) ?: return null
            repeat(MAX_PICK_PASSES) {
                val before = best
                for ((i, items) in slots.withIndex()) {
                    val weapon = best.gear.first()
                    best = bestByDps(items.map { item ->
                        best.copy(gear = listOf(weapon) + armor.toMutableList().also { it[i] = item })
                    }) ?: best
                    armor = best.gear.drop(1)
                }
                best = bestByDps(weaponOptions(armor)) ?: best
                if (best == before) return best
            }
            return best
        }

        /** Available weapons of [styles], strongest by [key] first (stable for equal keys). */
        private fun weapons(styles: Set<String>, key: Comparator<EquipmentData>): List<String> =
            eq.filter { (k, v) -> v.slot == "weapon" && v.combatStyle in styles && available(k) }.keys
                .sortedWith { a, b -> key.compare(eq.getValue(b), eq.getValue(a)) }

        fun melee(): Loadout? {
            val key = compareBy<EquipmentData>({ it.strengthBonus }, { it.attackBonus })
            val melee = weapons(setOf("attack", "strength"), key)
            return bestLoadout(key) { armor -> melee.map { w -> Loadout("melee", level, listOf(w) + armor, potion = potionFor("melee")) } }
        }

        fun ranged(): Loadout? {
            val key = compareBy<EquipmentData>({ it.rangedStrengthBonus ?: 0 }, { it.rangedAttackBonus ?: 0 })
            val arrows = data.recipeLevels("fletching")
                .filter { (k, lv) -> k.endsWith("_arrow") && lv <= level && k in ArrowStats.STRENGTH_BONUS }.keys
                .sortedByDescending { ArrowStats.STRENGTH_BONUS.getValue(it) }
            val bows = weapons(setOf("ranged"), key)
            return bestLoadout(key) { armor ->
                bows.flatMap { w -> arrows.map { a -> Loadout("ranged", level, listOf(w) + armor, arrow = a, potion = potionFor("ranged")) } }
            }
        }

        /** (pays runes, free runes): the highest-DPS staff and spell it doesn't / does cover. */
        fun magic(): Pair<Loadout?, Loadout?> {
            val key = compareBy<EquipmentData>({ it.magicDamageBonus ?: 0 }, { it.magicAttackBonus ?: 0 })
            val staves = weapons(setOf("magic"), key)
            val spells = data.spells.filter { (_, s) -> s.magicLevelRequired <= level }.keys
            if (staves.isEmpty() || spells.isEmpty()) return null to null
            val strength = compareBy<Pair<String, String>>(
                { (st, sp) -> data.spells.getValue(sp).maxHit + (eq.getValue(st).magicDamageBonus ?: 0) },
                { (st, _) -> eq.getValue(st).magicAttackBonus ?: 0 },
            )
            val pairs = staves.flatMap { st -> spells.map { sp -> st to sp } }.sortedWith(strength.reversed())
            fun covers(p: Pair<String, String>) = MagicDamage.staffCoversRunes(eq.getValue(p.first), data.spells.getValue(p.second))
            fun build(ps: List<Pair<String, String>>, pays: Boolean) = bestLoadout(key) { armor ->
                ps.map { (st, sp) -> Loadout("magic", level, listOf(st) + armor, spell = sp, paysRunes = pays, potion = potionFor("magic")) }
            }
            return build(pairs.filterNot(::covers), true) to build(pairs.filter(::covers), false)
        }
    }

    // ------------------------------------------------------------------ potions

    private val STYLE_STAT = mapOf("melee" to "strength", "ranged" to "ranged", "magic" to "magic")

    /**
     * The highest-level potion a herblore level of [level] makes that boosts [style]'s damage
     * stat (melee: the strength line). Overload (level 96) boosts every style, so it wins from 96. `enhanced_*` potions are skipped.
     */
    fun bestPotion(data: BalanceData, style: String, level: Int): String? {
        val stat = STYLE_STAT.getValue(style)
        return data.herblore
            .filter { (k, r) -> !k.startsWith("enhanced_") && r.levelRequired <= level && (r.effects[stat] ?: 0) > 0 }
            .maxByOrNull { (_, r) -> r.levelRequired }?.key
    }

    // ------------------------------------------------------------------ endgame

    private val celestial = listOf("celestial_hat", "celestial_robe_top", "celestial_robe_bottom", "celestial_boots")
    private val elderPlate = listOf("elder_helm", "elder_platebody", "elder_platelegs", "elder_boots")
    private val wyvernhide = listOf("wyvernhide_coif", "wyvernhide_body", "wyvernhide_chaps", "wyvernhide_boots")
    private val elderHide = listOf("elder_coif", "elder_hide_body", "elder_chaps", "elder_hide_boots",
        "elder_ranger_amulet", "elder_ranger_ring")
    private val elderRobes = listOf("elder_hood", "elder_robe_top", "elder_robe_bottom", "elder_mage_boots",
        "elder_mage_amulet", "elder_mage_ring")
    private val elderJewelry = listOf("elder_shield", "amulet_of_the_void", "midas_band", "tower_cape", "ancient_signet")
    private val runiteSapphire = listOf("runite_sapphire_necklace", "runite_sapphire_ring", "tower_cape", "ancient_signet")

    /**
     * The old harness's level-99 tiers: [ELDER] (maxed heirlooms, Elder armor, unenchanted) and
     * [ENCHANTED] (double Empowered on every enchantable piece). In each list the order is
     * melee, ranged, magic paying runes (primary), extra magic rows, then the free-rune Void Staff.
     * Ranged: the Elder tier wears the Elder hide set and its jewelry; the enchanted tier is
     * enchanted wyvernhide and the top crafted (runite emerald) jewelry on the Tower Crossbow,
     * the ranged counterpart of melee's raid Void Reaver (no crafted bow can carry the tier).
     * Magic mirrors ranged: the Elder tier wears the Elder robes and their jewelry on the heirloom
     * staff (the Void Staff row is the free-rune line); the enchanted tier is enchanted celestial
     * and the top crafted (runite sapphire) jewelry on the Kraken's trident.
     */
    fun endgameTiers(data: BalanceData, withPotions: Boolean): Map<String, List<Loadout>> {
        val tiers = mapOf(
            ELDER to listOf(
                Loadout("melee", MAX_LEVEL, listOf("heirloom_greathammer") + elderPlate + elderJewelry),
                Loadout("ranged", MAX_LEVEL, listOf("heirloom_longbow") + elderHide + listOf("tower_cape", "ancient_signet"), arrow = "runite_arrow"),
                Loadout("magic", MAX_LEVEL, listOf("heirloom_staff") + elderRobes + listOf("tower_cape", "ancient_signet"), spell = "blood_wave", paysRunes = true),
                Loadout("magic", MAX_LEVEL, listOf("heirloom_staff") + elderPlate + elderJewelry, spell = "blood_wave", paysRunes = true),
                Loadout("magic", MAX_LEVEL, listOf("void_staff") + elderRobes + listOf("tower_cape", "ancient_signet"), spell = "blood_wave"),
            ),
            ENCHANTED to listOf(
                Loadout("melee", MAX_LEVEL, listOf("void_reaver", "volcanic_helm", "volcanic_platebody", "volcanic_platelegs", "volcanic_boots",
                    "amulet_of_the_void", "ring_of_flame", "tower_cape", "ancient_signet"), enchanted = true),
                Loadout("ranged", MAX_LEVEL, listOf("tower_crossbow") + wyvernhide +
                    listOf("runite_emerald_necklace", "runite_emerald_ring", "tower_cape", "ancient_signet"), enchanted = true, arrow = "runite_arrow"),
                Loadout("magic", MAX_LEVEL, listOf("trident_of_the_seas") + celestial + runiteSapphire,
                    enchanted = true, spell = "blood_wave", paysRunes = true),
                Loadout("magic", MAX_LEVEL, listOf("heirloom_staff") + celestial + runiteSapphire,
                    enchanted = true, spell = "blood_wave", paysRunes = true),
                Loadout("magic", MAX_LEVEL, listOf("void_staff") + celestial + runiteSapphire, enchanted = true, spell = "blood_wave"),
            ),
        )
        if (!withPotions) return tiers
        return tiers.mapValues { (_, ls) -> ls.map { it.copy(potion = bestPotion(data, it.style, it.level)) } }
    }

    /** Tower floors [TOWER_FLOORS] for each endgame tier; `where` is `floor_<n>:<tier>`. */
    fun towerStages(data: BalanceData, withPotions: Boolean): List<Stage> {
        val tiers = endgameTiers(data, withPotions)
        return TOWER_FLOORS.flatMap { floor ->
            val spawns = TowerScaling.tierFor(floor)
            val foes = TowerScaling.scaledEnemies(floor, data.enemies)
            tiers.map { (tier, ls) -> endgameStage("floor_$floor:$tier", spawns, foes, ls) }
        }
    }

    /** Wraps a tier list as a [Stage]: first rune-paying magic is primary, last free-rune magic is the free row. */
    fun endgameStage(where: String, spawns: List<EnemySpawn>, foes: Map<String, EnemyData>, ls: List<Loadout>): Stage = Stage(
        level = MAX_LEVEL, where = where, spawns = spawns, foes = foes,
        melee = ls.first { it.style == "melee" },
        ranged = ls.firstOrNull { it.style == "ranged" },
        magicRunes = ls.first { it.style == "magic" && it.paysRunes },
        magicFree = ls.lastOrNull { it.style == "magic" && !it.paysRunes },
    )
}
