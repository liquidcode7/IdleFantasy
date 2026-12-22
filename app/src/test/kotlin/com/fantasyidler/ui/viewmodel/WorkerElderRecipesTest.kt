package com.fantasyidler.ui.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Workers stay on the mainland: no Elder pieces and no Elder Blade Oil. */
class WorkerElderRecipesTest {

    @Test
    fun `workers cannot craft Elder pieces or brew the oil`() {
        listOf("elder_coif", "elder_robe_top", "elder_mage_ring", "elder_ranger_amulet", "elder_blade_oil")
            .forEach { assertFalse(it, workerCanCraft(it)) }
    }

    @Test
    fun `workers still craft mainland gear and potions`() {
        listOf("wyvernhide_body", "runite_sapphire_ring", "super_strength_potion")
            .forEach { assertTrue(it, workerCanCraft(it)) }
    }
}
