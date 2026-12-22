package com.fantasyidler.balance

import com.fantasyidler.data.json.BossData
import com.fantasyidler.data.json.DungeonData
import com.fantasyidler.data.json.EnemyData
import com.fantasyidler.data.json.EquipmentData
import com.fantasyidler.data.json.HerbloreRecipe
import com.fantasyidler.data.json.SpellData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * The shipped game data the balance model reads, loaded straight from `assets/data` so every
 * number comes from the same JSON the app ships. Each file is read once, on first use.
 */
class BalanceData {

    private val json = Json { ignoreUnknownKeys = true }

    /** Works from both the repo root and the `app/` module dir (Gradle runs tests from `app/`). */
    fun dataFile(name: String): File =
        listOf("src/main/assets/data/$name", "app/src/main/assets/data/$name")
            .map(::File).firstOrNull { it.exists() } ?: error("Could not locate asset $name")

    val equipment: Map<String, EquipmentData> by lazy { json.decodeFromString(dataFile("equipment.json").readText()) }
    val enemies: Map<String, EnemyData> by lazy { json.decodeFromString(dataFile("enemies.json").readText()) }
    val spells: Map<String, SpellData> by lazy { json.decodeFromString(dataFile("spells.json").readText()) }
    val bosses: Map<String, BossData> by lazy { json.decodeFromString(dataFile("raid_bosses.json").readText()) }
    val herblore: Map<String, HerbloreRecipe> by lazy { json.decodeFromString(dataFile("recipes/herblore.json").readText()) }

    /** Every dungeon, keyed by its `name`. */
    val dungeons: Map<String, DungeonData> by lazy {
        val files = File(dataFile("enemies.json").parentFile, "dungeons").listFiles { f -> f.extension == "json" }
            ?: error("No dungeons directory next to enemies.json")
        files.sortedBy { it.name }.associate { f ->
            val d: DungeonData = json.decodeFromString(f.readText())
            d.name to d
        }
    }

    /** Recipe key -> `level_required` (default 1) for a recipe file such as `smithing`. */
    fun recipeLevels(file: String): Map<String, Int> =
        readObject("recipes/$file.json").mapValues { (_, r) -> r.jsonObject.intOr("level_required", 1) }

    /** Thieving NPCs as raw JSON: `level_required` and `loot_table[].item`. */
    val thievingNpcs: JsonArray by lazy { json.parseToJsonElement(dataFile("thieving_npcs.json").readText()).jsonArray }

    /** marketplace.json as raw JSON: `merchants_guild`, `equipment`, `buy_back_capes`. */
    val marketplace: JsonObject by lazy { readObject("marketplace.json") }

    private fun readObject(name: String): JsonObject = json.parseToJsonElement(dataFile(name).readText()).jsonObject

    companion object {
        fun JsonObject.intOr(key: String, default: Int): Int = this[key]?.jsonPrimitive?.int ?: default
        fun JsonElement.items(): JsonObject = jsonObject["items"]?.jsonObject ?: JsonObject(emptyMap())
    }
}
