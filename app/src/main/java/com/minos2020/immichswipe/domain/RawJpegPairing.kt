package com.minos2020.immichswipe.domain

import com.minos2020.immichswipe.domain.model.Asset
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlin.math.abs

/**
 * A card in the swipe pile: one asset shown on screen, plus any companion assets
 * (for example the RAW behind a JPEG) that share every decision made on it.
 */
data class AssetGroup(
    val primary: Asset,
    val companions: List<Asset> = emptyList()
) {
    val allIds: List<String> get() = listOf(primary.id) + companions.map { it.id }
}

/**
 * Pairs a RAW file with the JPEG/HEIC the camera wrote alongside it, so the pair
 * can be decided with a single swipe.
 *
 * Two assets form a pair when all of these hold:
 *  - one is a RAW file and the other a JPEG/HEIC,
 *  - their file names share the same stem, taken up to the first dot
 *    (`DSC_0001.NEF` / `DSC_0001.JPG`, and Pixel's
 *    `PXL_x.RAW-02.ORIGINAL.dng` / `PXL_x.RAW-01.MP.COVER.jpg`),
 *  - they have the same owner,
 *  - their capture times are at most [MAX_CAPTURE_GAP_SECONDS] apart, which keeps
 *    a counter rollover or a second camera with the same names from pairing.
 *
 * Each RAW pairs with at most one JPEG/HEIC and the other way round, so extra
 * files with the same stem (exports, edits) stay separate cards.
 */
object RawJpegPairing {

    const val MAX_CAPTURE_GAP_SECONDS = 2L

    private val RAW_EXTENSIONS = setOf(
        "dng", "nef", "nrw", "cr2", "cr3", "crw", "arw", "srf", "sr2", "raf", "rw2",
        "orf", "pef", "srw", "3fr", "fff", "iiq", "rwl", "x3f", "erf", "kdc", "dcr",
        "mos", "mef", "mrw", "gpr", "raw"
    )

    private val DISPLAY_EXTENSIONS = setOf("jpg", "jpeg", "heic", "heif", "hif")

    /**
     * Groups [assets] into cards. Order follows the input: each card takes the
     * position of its primary (the JPEG/HEIC). Unpaired assets become single cards.
     */
    fun group(assets: List<Asset>): List<AssetGroup> {
        val companionOf = pairs(assets) // raw id -> display asset
        if (companionOf.isEmpty()) return assets.map { AssetGroup(it) }

        val rawByDisplayId = companionOf.entries.associate { (rawId, display) -> display.id to rawId }
        val byId = assets.associateBy { it.id }
        return assets.mapNotNull { asset ->
            when {
                companionOf.containsKey(asset.id) -> null // a paired RAW rides on its JPEG card
                rawByDisplayId.containsKey(asset.id) ->
                    AssetGroup(asset, listOfNotNull(byId[rawByDisplayId.getValue(asset.id)]))
                else -> AssetGroup(asset)
            }
        }
    }

    private fun pairs(assets: List<Asset>): Map<String, Asset> {
        val result = mutableMapOf<String, Asset>()
        assets.filter { it.type == "IMAGE" }
            .groupBy { it.ownerId to stemOf(it) }
            .forEach { (key, candidates) ->
                if (key.second == null || candidates.size < 2) return@forEach
                val raws = candidates.filter { isRaw(it) }
                val displays = candidates.filter { isDisplay(it) }.toMutableList()
                raws.forEach { raw ->
                    val rawTime = captureEpochSeconds(raw) ?: return@forEach
                    val match = displays
                        .mapNotNull { d -> captureEpochSeconds(d)?.let { d to abs(it - rawTime) } }
                        .filter { it.second <= MAX_CAPTURE_GAP_SECONDS }
                        .minByOrNull { it.second }
                        ?.first
                        ?: return@forEach
                    displays.remove(match)
                    result[raw.id] = match
                }
            }
        return result
    }

    fun isRaw(asset: Asset): Boolean {
        val ext = extensionOf(asset)
        if (ext != null) return ext in RAW_EXTENSIONS
        val mime = asset.originalMimeType?.lowercase() ?: return false
        return mime == "image/dng" || mime.startsWith("image/x-")
    }

    fun isDisplay(asset: Asset): Boolean {
        val ext = extensionOf(asset)
        if (ext != null) return ext in DISPLAY_EXTENSIONS
        val mime = asset.originalMimeType?.lowercase() ?: return false
        return mime == "image/jpeg" || mime == "image/heic" || mime == "image/heif"
    }

    private fun extensionOf(asset: Asset): String? =
        asset.originalFileName?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotEmpty() }

    private fun stemOf(asset: Asset): String? =
        asset.originalFileName?.substringBefore('.')?.lowercase()?.takeIf { it.isNotEmpty() }

    private fun captureEpochSeconds(asset: Asset): Long? {
        val raw = asset.exifInfo?.dateTimeOriginal ?: asset.fileCreatedAt
        return try {
            OffsetDateTime.parse(raw).toEpochSecond()
        } catch (_: DateTimeParseException) {
            null
        }
    }
}

/** The user's existing Immich stacks: stack id -> member asset ids, primary first. */
data class StackIndex(val members: Map<String, List<String>> = emptyMap()) {
    val stackOfAsset: Map<String, String> by lazy {
        members.flatMap { (stackId, ids) -> ids.map { it to stackId } }.toMap()
    }
}

/**
 * A card plus whether its grouping still has to be written to Immich as a stack.
 */
data class Card(
    val group: AssetGroup,
    val needsStack: Boolean
)

/**
 * Builds the swipe cards: existing Immich stacks first (one card per stack, its
 * primary on top when loaded), then RAW+JPEG pairs among the remaining assets.
 * Pairs found here are not stacks on the server yet, so they are flagged
 * [Card.needsStack].
 */
object CardGrouping {
    fun build(assets: List<Asset>, stacks: StackIndex): List<Card> {
        val byStack = assets.filter { stacks.stackOfAsset.containsKey(it.id) }
            .groupBy { stacks.stackOfAsset.getValue(it.id) }
        val stackCards = mutableMapOf<String, Card>() // keyed by the id of the asset that leads the card
        byStack.forEach { (stackId, loaded) ->
            val order = stacks.members.getValue(stackId)
            val sorted = loaded.sortedBy { order.indexOf(it.id) }
            stackCards[sorted.first().id] = Card(AssetGroup(sorted.first(), sorted.drop(1)), needsStack = false)
        }
        val stacked = byStack.values.flatten().map { it.id }.toSet()
        val pairCards = RawJpegPairing.group(assets.filter { it.id !in stacked })
            .associateBy { it.primary.id }

        return assets.mapNotNull { asset ->
            stackCards[asset.id]
                ?: pairCards[asset.id]?.let { Card(it, needsStack = it.companions.isNotEmpty()) }
        }
    }
}
