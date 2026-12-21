package com.minos2020.immichswipe.feature.swipe

import com.minos2020.immichswipe.MainDispatcherRule
import com.minos2020.immichswipe.data.repository.AssetRepository
import com.minos2020.immichswipe.data.repository.SessionRepository
import com.minos2020.immichswipe.data.repository.SwipeDecisionRepository
import com.minos2020.immichswipe.data.repository.AlbumRepository
import com.minos2020.immichswipe.domain.StackIndex
import com.minos2020.immichswipe.domain.model.Album
import com.minos2020.immichswipe.domain.model.Asset
import com.minos2020.immichswipe.domain.model.ExifInfo
import com.minos2020.immichswipe.data.local.entity.SwipeDecisionEntity
import com.minos2020.immichswipe.core.SessionConfig
import com.minos2020.immichswipe.core.SwipeSortOrder
import com.minos2020.immichswipe.core.SwipeSortPriority
import com.minos2020.immichswipe.core.CardDisplayMode
import com.minos2020.immichswipe.core.IconPosition
import com.minos2020.immichswipe.core.PlaybackBehavior
import android.util.Log
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.coVerify
import io.mockk.coEvery
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi

@OptIn(ExperimentalCoroutinesApi::class)
class SwipeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val assetRepository: AssetRepository = mockk(relaxed = true)
    private val sessionRepository: SessionRepository = mockk(relaxed = true)
    private val swipeDecisionRepository: SwipeDecisionRepository = mockk(relaxed = true)
    private val albumRepository: AlbumRepository = mockk(relaxed = true)
    
    private val testAlbum = Album(id = "album1", albumName = "Test Album", assetCount = 10, albumThumbnailAssetId = null)
    private val testUserId = "user1"

    // Sources de données stables pour les Mocks
    private val sessionConfigFlow = MutableStateFlow<SessionConfig?>(SessionConfig("http://url", "key", testUserId))
    private val includeArchivedFlow = MutableStateFlow(false)
    private val swipeSortOrderFlow = MutableStateFlow(SwipeSortOrder.DATE_DESC)
    private val swipeSortPriorityFlow = MutableStateFlow(SwipeSortPriority.NONE)
    private val decisionsFlow = MutableStateFlow<List<SwipeDecisionEntity>>(emptyList())
    private val assetsFlow = MutableStateFlow<List<Asset>>(emptyList())

    @Before
    fun setup() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } answers { println("DEBUG: ${it.invocation.args[0]}: ${it.invocation.args[1]}"); 0 }
        every { Log.i(any(), any()) } answers { println("INFO: ${it.invocation.args[0]}: ${it.invocation.args[1]}"); 0 }
        every { Log.w(any<String>(), any<String>()) } answers { println("WARN: ${it.invocation.args[0]}: ${it.invocation.args[1]}"); 0 }
        every { Log.w(any<String>(), any<String>(), any<Throwable>()) } answers { println("WARN: ${it.invocation.args[0]}: ${it.invocation.args[1]}"); 0 }
        every { Log.e(any(), any(), any()) } answers { 
            val t = it.invocation.args[2] as? Throwable
            println("ERROR: ${it.invocation.args[0]}: ${it.invocation.args[1]} - ${t?.message}")
            0 
        }
        every { Log.e(any(), any()) } answers { println("ERROR: ${it.invocation.args[0]}: ${it.invocation.args[1]}"); 0 }

        every { sessionRepository.sessionConfig } returns sessionConfigFlow
        every { sessionRepository.includeArchived } returns includeArchivedFlow
        every { sessionRepository.swipeSortOrder } returns swipeSortOrderFlow
        every { sessionRepository.swipeSortPriority } returns swipeSortPriorityFlow
        every { sessionRepository.defaultCardDisplayMode } returns MutableStateFlow(CardDisplayMode.FILL)
        every { sessionRepository.swipeInverted } returns MutableStateFlow(false)
        every { sessionRepository.skipLifespanDays } returns MutableStateFlow(30L)
        
        every { sessionRepository.showFavoriteButton } returns MutableStateFlow(true)
        every { sessionRepository.showArchiveButton } returns MutableStateFlow(true)
        every { sessionRepository.showLockButton } returns MutableStateFlow(true)
        every { sessionRepository.showKeepDeleteButtons } returns MutableStateFlow(true)
        every { sessionRepository.showAddToAlbumButton } returns MutableStateFlow(true)
        every { sessionRepository.showShareButton } returns MutableStateFlow(true)
        every { sessionRepository.showFullscreenButton } returns MutableStateFlow(true)
        every { sessionRepository.showImmichButton } returns MutableStateFlow(true)
        every { sessionRepository.showCardDisplayButton } returns MutableStateFlow(true)
        every { sessionRepository.showMuteButton } returns MutableStateFlow(true)
        every { sessionRepository.showRotateButton } returns MutableStateFlow(true)
        every { sessionRepository.syncRotate } returns MutableStateFlow(true)
        every { sessionRepository.autoNextOnFav } returns MutableStateFlow(true)
        
        every { sessionRepository.fullscreenButtonPosition } returns MutableStateFlow(IconPosition.TOP_RIGHT)
        every { sessionRepository.immichButtonPosition } returns MutableStateFlow(IconPosition.TOP_LEFT)
        every { sessionRepository.cardDisplayButtonPosition } returns MutableStateFlow(IconPosition.TOP_RIGHT)
        every { sessionRepository.muteButtonPosition } returns MutableStateFlow(IconPosition.BOTTOM_RIGHT)
        every { sessionRepository.shareButtonPosition } returns MutableStateFlow(IconPosition.TOP_LEFT)
        every { sessionRepository.rotateButtonPosition } returns MutableStateFlow(IconPosition.BOTTOM_RIGHT)
        every { sessionRepository.playbackBehavior } returns MutableStateFlow(PlaybackBehavior.PAUSE_OTHERS)

        every { swipeDecisionRepository.getDecisionsForAlbum(testAlbum.id, testUserId) } returns decisionsFlow
        every { assetRepository.getAssetsByAlbum(any(), any(), any(), any(), any()) } returns assetsFlow
        coEvery { assetRepository.getStackIndex() } returns StackIndex()
        // Sinon le mock relaxé renvoie un Asset vide (id="") qui écrase la carte dans loadAssetDetail
        coEvery { assetRepository.getAssetDetail(any(), any()) } answers {
            assetsFlow.value.first { it.id == firstArg() }
        }
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    private fun createAsset(id: String) = Asset(
        id = id,
        ownerId = "owner1",
        fileCreatedAt = "2024-01-01",
        type = "IMAGE",
        isFavorite = false,
        isArchived = false,
        isLocked = false,
        isTrashed = false,
        originalFileName = "file_$id",
        exifInfo = null,
        isEdited = false
    )

    // Une paire RAW+JPEG : même stem, même propriétaire, capture à 2s maximum d'écart
    private fun createPairedAssets(): List<Asset> {
        val time = "2026-12-20T10:00:00.000Z"
        val raw = Asset(
            id = "raw1",
            ownerId = "owner1",
            fileCreatedAt = time,
            type = "IMAGE",
            isFavorite = false,
            isArchived = false,
            isLocked = false,
            isTrashed = false,
            originalFileName = "DSC_0001.NEF",
            exifInfo = ExifInfo(dateTimeOriginal = time),
            isEdited = false
        )
        val jpg = raw.copy(id = "jpg1", originalFileName = "DSC_0001.JPG")
        return listOf(raw, jpg)
    }

    @Test
    fun `A RAW+JPEG pair shows as one asset in the timeline`() = runTest {
        assetsFlow.value = createPairedAssets()

        val viewModel = SwipeViewModel(assetRepository, sessionRepository, swipeDecisionRepository, albumRepository, testAlbum)
        testScheduler.advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.assets.size)
        assertEquals("jpg1", viewModel.uiState.value.assets[0].id)
        assertEquals(listOf("raw1"), viewModel.uiState.value.companions["jpg1"]?.map { it.id })
        assertTrue(viewModel.uiState.value.pendingStacks.contains("jpg1"))
    }

    @Test
    fun `Swiping a pair saves the decision for both ids`() = runTest {
        assetsFlow.value = createPairedAssets()
        val viewModel = SwipeViewModel(assetRepository, sessionRepository, swipeDecisionRepository, albumRepository, testAlbum)
        testScheduler.advanceUntilIdle()

        viewModel.onSwipe(SwipeDecision.DELETE)
        testScheduler.advanceUntilIdle()

        coVerify {
            swipeDecisionRepository.saveDecision(eq("jpg1"), any(), any(), eq("DELETE"), any(), any())
            swipeDecisionRepository.saveDecision(eq("raw1"), any(), any(), eq("DELETE"), any(), any())
        }
    }

    @Test
    fun `applyChanges deletes both ids of a deleted pair`() = runTest {
        assetsFlow.value = createPairedAssets()
        val viewModel = SwipeViewModel(assetRepository, sessionRepository, swipeDecisionRepository, albumRepository, testAlbum)
        testScheduler.advanceUntilIdle()

        viewModel.onSwipe(SwipeDecision.DELETE)
        testScheduler.advanceUntilIdle()
        viewModel.applyChanges()
        testScheduler.advanceUntilIdle()

        coVerify { assetRepository.deleteAssets(listOf("jpg1", "raw1")) }
    }

    @Test
    fun `applyChanges creates a stack for a kept pair`() = runTest {
        assetsFlow.value = createPairedAssets()
        val viewModel = SwipeViewModel(assetRepository, sessionRepository, swipeDecisionRepository, albumRepository, testAlbum)
        testScheduler.advanceUntilIdle()

        viewModel.onSwipe(SwipeDecision.KEEP)
        testScheduler.advanceUntilIdle()
        viewModel.applyChanges()
        testScheduler.advanceUntilIdle()

        coVerify { assetRepository.createStack(listOf("jpg1", "raw1")) }
    }

    @Test
    fun `applyChanges does not create a stack for a deleted pair`() = runTest {
        assetsFlow.value = createPairedAssets()
        val viewModel = SwipeViewModel(assetRepository, sessionRepository, swipeDecisionRepository, albumRepository, testAlbum)
        testScheduler.advanceUntilIdle()

        viewModel.onSwipe(SwipeDecision.DELETE)
        testScheduler.advanceUntilIdle()
        viewModel.applyChanges()
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 0) { assetRepository.createStack(any()) }
    }

    @Test
    fun `A createStack failure does not fail the sync`() = runTest {
        assetsFlow.value = createPairedAssets()
        coEvery { assetRepository.createStack(any()) } throws RuntimeException("missing stack.create")
        val viewModel = SwipeViewModel(assetRepository, sessionRepository, swipeDecisionRepository, albumRepository, testAlbum)
        testScheduler.advanceUntilIdle()

        viewModel.onSwipe(SwipeDecision.KEEP)
        testScheduler.advanceUntilIdle()
        viewModel.applyChanges()
        testScheduler.advanceUntilIdle()

        assertEquals(null, viewModel.uiState.value.error)
        assertEquals(false, viewModel.uiState.value.isSyncing)
    }

    @Test
    fun `Timeline size must equal Total assets minus Synced assets`() = runTest {
        // GIVEN : 10 photos au total, 5 traitées dont 3 synchronisées
        val allAssets = (1..10).map { createAsset("photo_$it") }
        assetsFlow.value = allAssets
        
        decisionsFlow.value = listOf(
            SwipeDecisionEntity("photo_1", testAlbum.id, testUserId, "KEEP", isSynced = true),
            SwipeDecisionEntity("photo_2", testAlbum.id, testUserId, "KEEP", isSynced = true),
            SwipeDecisionEntity("photo_3", testAlbum.id, testUserId, "KEEP", isSynced = true),
            SwipeDecisionEntity("photo_6", testAlbum.id, testUserId, "KEEP", isSynced = false),
            SwipeDecisionEntity("photo_8", testAlbum.id, testUserId, "KEEP", isSynced = false)
        )

        // WHEN
        val viewModel = SwipeViewModel(assetRepository, sessionRepository, swipeDecisionRepository, albumRepository, testAlbum)
        testScheduler.advanceUntilIdle()

        // THEN
        assertEquals("La timeline doit contenir 7 photos (10 total - 3 synchro)", 7, viewModel.uiState.value.totalCount)
    }

    @Test
    fun `Remaining count must equal Total assets minus Treated assets (synced or not)`() = runTest {
        // GIVEN : 5 photos au total, 1 déjà synchronisée
        assetsFlow.value = (1..5).map { createAsset("photo_$it") }
        decisionsFlow.value = listOf(
            SwipeDecisionEntity("photo_1", testAlbum.id, testUserId, "KEEP", isSynced = true)
        )
        
        val viewModel = SwipeViewModel(assetRepository, sessionRepository, swipeDecisionRepository, albumRepository, testAlbum)
        testScheduler.advanceUntilIdle()

        // WHEN: On swipe une nouvelle photo (photo_2) localement (unsynced)
        viewModel.onSwipe(SwipeDecision.KEEP)
        testScheduler.advanceUntilIdle()

        // THEN
        // Total (5) - Traités (1 synced + 1 unsynced) = 3 restant
        assertEquals("Il doit rester 3 photos à traiter (5 total - 2 traités)", 3, viewModel.uiState.value.remainingCount)
    }

    @Test
    fun `Progress must be 100 percent when all timeline assets have a decision`() = runTest {
        // GIVEN : 2 photos, 1 déjà synchronisée
        assetsFlow.value = listOf(createAsset("photo_1"), createAsset("photo_2"))
        decisionsFlow.value = listOf(
            SwipeDecisionEntity("photo_1", testAlbum.id, testUserId, "KEEP", isSynced = true)
        )
        
        val viewModel = SwipeViewModel(assetRepository, sessionRepository, swipeDecisionRepository, albumRepository, testAlbum)
        testScheduler.advanceUntilIdle()

        // WHEN: On swipe la seule photo restante de la timeline (photo_2)
        viewModel.onSwipe(SwipeDecision.KEEP)
        testScheduler.advanceUntilIdle()

        // THEN
        assertEquals(1.0f, viewModel.uiState.value.progress)
        assertTrue("L'index doit être à la fin de la liste", 
            viewModel.uiState.value.currentIndex >= viewModel.uiState.value.assets.size)
        assertTrue("L'asset courant doit être null (Fin du tri)", 
            viewModel.uiState.value.currentAsset == null)
    }

    @Test
    fun `Progress must be 0 percent when no timeline assets have a decision`() = runTest {
        // GIVEN : 5 photos, aucune synchronisée
        assetsFlow.value = (1..5).map { createAsset("photo_$it") }
        decisionsFlow.value = emptyList()

        // WHEN
        val viewModel = SwipeViewModel(assetRepository, sessionRepository, swipeDecisionRepository, albumRepository, testAlbum)
        testScheduler.advanceUntilIdle()

        // THEN
        assertEquals(0.0f, viewModel.uiState.value.progress)
    }

    @Test
    fun `SwipeViewModel must purge assets immediately when userId changes`() = runTest {
        // GIVEN : Le ViewModel est chargé avec Alice
        assetsFlow.value = listOf(createAsset("photo_alice"))
        val viewModel = SwipeViewModel(assetRepository, sessionRepository, swipeDecisionRepository, albumRepository, testAlbum)
        testScheduler.advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.assets.size)

        // WHEN : On change l'utilisateur dans la session
        sessionConfigFlow.value = SessionConfig("http://url", "key", "user_bob")
        
        // On déclenche manuellement une émission sur les autres flux pour forcer le combine
        decisionsFlow.value = emptyList()

        testScheduler.advanceUntilIdle()

        // THEN : Le ViewModel doit avoir détecté la fuite potentielle et vidé sa liste
        assertTrue("La liste d'assets doit être vidée lors du changement d'utilisateur", 
            viewModel.uiState.value.assets.isEmpty())
    }
}
