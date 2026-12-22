package com.fantasyidler.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fantasyidler.data.db.AppDatabase
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Embedding and removing sigil stones must never create or destroy a stone: the stone
 * spent, the stones refunded and the flag update happen in one locked step.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ElderSigilEmbedAtomicTest {

    private lateinit var db: AppDatabase
    private lateinit var playerRepo: PlayerRepository

    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setup() {
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val gameData = GameDataRepository(context, json)
        playerRepo = PlayerRepository(
            db.playerDao(),
            db.questProgressDao(),
            db.farmingPatchDao(),
            json,
            DailyQuestRepository(gameData),
            WeeklyQuestRepository(gameData),
            BuffNotificationScheduler(context),
            gameData,
            BoostRepository(gameData),
            db,
        )
        runBlocking { playerRepo.getOrCreatePlayer() }
    }

    @After
    fun tearDown() = db.close()

    private suspend fun stones(key: String) = playerRepo.getInventory()[key] ?: 0

    @Test
    fun `embedding moves a same-slot stone back to the inventory`() = runBlocking {
        playerRepo.addItems(mapOf(NEW_STONE to 1))
        playerRepo.updateFlags(playerRepo.getFlags().copy(embeddedSigils = mapOf(MELEE_HEAD to OLD_STONE)))

        assertTrue(playerRepo.embedSigil(RANGED_HEAD, NEW_STONE))

        assertEquals(mapOf(RANGED_HEAD to NEW_STONE), playerRepo.getFlags().embeddedSigils)
        assertEquals(0, stones(NEW_STONE))
        assertEquals(1, stones(OLD_STONE))
    }

    @Test
    fun `embedding without the stone changes nothing`() = runBlocking {
        playerRepo.updateFlags(playerRepo.getFlags().copy(embeddedSigils = mapOf(MELEE_HEAD to OLD_STONE)))

        assertFalse(playerRepo.embedSigil(RANGED_HEAD, NEW_STONE))

        assertEquals(mapOf(MELEE_HEAD to OLD_STONE), playerRepo.getFlags().embeddedSigils)
        assertEquals(0, stones(OLD_STONE))
    }

    @Test
    fun `a double tap with one stone embeds once and refunds once`() = runBlocking {
        playerRepo.addItems(mapOf(NEW_STONE to 1))
        playerRepo.updateFlags(playerRepo.getFlags().copy(embeddedSigils = mapOf(MELEE_HEAD to OLD_STONE)))

        val results = listOf(
            async { playerRepo.embedSigil(RANGED_HEAD, NEW_STONE) },
            async { playerRepo.embedSigil(RANGED_HEAD, NEW_STONE) },
        ).awaitAll()

        assertEquals(1, results.count { it })
        assertEquals(1, stones(OLD_STONE))
        assertEquals(0, stones(NEW_STONE))
        assertEquals(mapOf(RANGED_HEAD to NEW_STONE), playerRepo.getFlags().embeddedSigils)
    }

    @Test
    fun `removing twice refunds the stone once`() = runBlocking {
        playerRepo.updateFlags(playerRepo.getFlags().copy(embeddedSigils = mapOf(MELEE_HEAD to OLD_STONE)))

        val results = listOf(
            async { playerRepo.removeSigil(MELEE_HEAD) },
            async { playerRepo.removeSigil(MELEE_HEAD) },
        ).awaitAll()

        assertEquals(listOf(OLD_STONE), results.filterNotNull())
        assertEquals(1, stones(OLD_STONE))
        assertNull(playerRepo.getFlags().embeddedSigils[MELEE_HEAD])
    }

    private companion object {
        const val MELEE_HEAD = "elder_helm"
        const val RANGED_HEAD = "elder_coif"
        const val OLD_STONE = "test_sigil_old"
        const val NEW_STONE = "test_sigil_new"
    }
}
