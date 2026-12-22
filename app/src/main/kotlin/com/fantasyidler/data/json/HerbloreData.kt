package com.fantasyidler.data.json

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class HerbloreRecipe(
    @SerialName("display_name")    val displayName:    String,
    @SerialName("level_required")  val levelRequired:  Int,
    val materials:                 Map<String, Int>,
    @SerialName("output_quantity") val outputQuantity: Int = 1,
    @SerialName("xp_per_item")    val xpPerItem:      Double,
    @SerialName("time_per_item")  val timePerItem:    Int = 120,
    val effects:                   Map<String, Int>,
)

/**
 * Ash catalysts turn a potion into its `enhanced_` form. Recipes with no effects (Elder Blade
 * Oil) have no enhanced form, so ash is not offered for them and is ignored if passed.
 */
object HerbloreCatalyst {
    fun applies(effects: Map<String, Int>): Boolean = effects.isNotEmpty()

    /** Output item key for [recipeKey] crafted with [catalystKey] (null when no ash is used). */
    fun outputKey(recipeKey: String, effects: Map<String, Int>, catalystKey: String?): String =
        if (catalystKey != null && applies(effects)) "enhanced_$recipeKey" else recipeKey
}
