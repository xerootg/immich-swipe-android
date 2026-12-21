package com.minos2020.immichswipe.domain

import com.minos2020.immichswipe.domain.model.Asset
import com.minos2020.immichswipe.domain.model.ExifInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RawJpegPairingTest {

    private fun asset(
        id: String,
        fileName: String,
        ownerId: String = "owner1",
        time: String = "2026-12-20T10:00:00.000Z",
        type: String = "IMAGE"
    ) = Asset(
        id = id,
        ownerId = ownerId,
        fileCreatedAt = time,
        type = type,
        originalFileName = fileName,
        exifInfo = ExifInfo(dateTimeOriginal = time)
    )

    @Test
    fun `Nef and Jpg with same stem and time form one group with the Jpg primary`() {
        val raw = asset("raw1", "DSC_0001.NEF")
        val jpg = asset("jpg1", "DSC_0001.JPG")

        val groups = RawJpegPairing.group(listOf(raw, jpg))

        assertEquals(1, groups.size)
        assertEquals("jpg1", groups[0].primary.id)
        assertEquals(listOf("raw1"), groups[0].companions.map { it.id })
    }

    @Test
    fun `Pixel raw and cover jpg are paired`() {
        val dng = asset("raw1", "PXL_20261220_123456789.RAW-02.ORIGINAL.dng")
        val cover = asset("jpg1", "PXL_20261220_123456789.RAW-01.MP.COVER.jpg")

        val groups = RawJpegPairing.group(listOf(dng, cover))

        assertEquals(1, groups.size)
        assertEquals("jpg1", groups[0].primary.id)
        assertEquals(listOf("raw1"), groups[0].companions.map { it.id })
    }

    @Test
    fun `Same stem with capture times 10 seconds apart is not paired`() {
        val raw = asset("raw1", "DSC_0001.NEF", time = "2026-12-20T10:00:00.000Z")
        val jpg = asset("jpg1", "DSC_0001.JPG", time = "2026-12-20T10:00:10.000Z")

        val groups = RawJpegPairing.group(listOf(raw, jpg))

        assertEquals(2, groups.size)
        assertTrue(groups.all { it.companions.isEmpty() })
    }

    @Test
    fun `Same stem with different owners is not paired`() {
        val raw = asset("raw1", "DSC_0001.NEF", ownerId = "owner1")
        val jpg = asset("jpg1", "DSC_0001.JPG", ownerId = "owner2")

        val groups = RawJpegPairing.group(listOf(raw, jpg))

        assertEquals(2, groups.size)
        assertTrue(groups.all { it.companions.isEmpty() })
    }

    @Test
    fun `Only one Jpg pairs when an edited Jpg shares the stem`() {
        val raw = asset("raw1", "DSC_0001.NEF")
        val jpg = asset("jpg1", "DSC_0001.JPG")
        val edited = asset("edited1", "DSC_0001.edited.jpg")

        val groups = RawJpegPairing.group(listOf(raw, jpg, edited))

        assertEquals(2, groups.size)
        assertEquals("jpg1", groups[0].primary.id)
        assertEquals(listOf("raw1"), groups[0].companions.map { it.id })
        assertEquals("edited1", groups[1].primary.id)
        assertTrue(groups[1].companions.isEmpty())
    }

    @Test
    fun `Two Jpgs with the same stem and no raw are not grouped`() {
        val jpg1 = asset("jpg1", "DSC_0001.JPG")
        val jpg2 = asset("jpg2", "DSC_0001.jpeg")

        val groups = RawJpegPairing.group(listOf(jpg1, jpg2))

        assertEquals(2, groups.size)
        assertTrue(groups.all { it.companions.isEmpty() })
    }

    @Test
    fun `Video assets are never grouped`() {
        val video = asset("vid1", "DSC_0001.MP4", type = "VIDEO")
        val jpg = asset("jpg1", "DSC_0001.JPG")
        val video2 = asset("vid2", "DSC_0002.MP4", type = "VIDEO")
        val video3 = asset("vid3", "DSC_0002.MOV", type = "VIDEO")

        val groups = RawJpegPairing.group(listOf(video, jpg, video2, video3))

        assertEquals(4, groups.size)
        assertTrue(groups.all { it.companions.isEmpty() })
    }

    @Test
    fun `CardGrouping build keeps existing stacks together without needsStack`() {
        val stackPrimary = asset("primary1", "DSC_0001.JPG")
        val stackMember = asset("member1", "DSC_0001.NEF")
        val stacks = StackIndex(members = mapOf("stack1" to listOf("primary1", "member1")))

        val cards = CardGrouping.build(listOf(stackMember, stackPrimary), stacks)

        assertEquals(1, cards.size)
        assertFalse(cards[0].needsStack)
        assertEquals("primary1", cards[0].group.primary.id)
        assertEquals(listOf("member1"), cards[0].group.companions.map { it.id })
    }

    @Test
    fun `CardGrouping build flags new pairs as needing a stack`() {
        val raw = asset("raw1", "DSC_0001.NEF")
        val jpg = asset("jpg1", "DSC_0001.JPG")

        val cards = CardGrouping.build(listOf(raw, jpg), StackIndex())

        assertEquals(1, cards.size)
        assertTrue(cards[0].needsStack)
        assertEquals("jpg1", cards[0].group.primary.id)
    }

    @Test
    fun `CardGrouping build output order follows the input order of each primary`() {
        val stackPrimary = asset("primary1", "DSC_0001.JPG")
        val stackMember = asset("member1", "DSC_0001.NEF")
        val raw = asset("raw1", "DSC_0002.NEF")
        val jpg = asset("jpg1", "DSC_0002.JPG")
        val single = asset("single1", "DSC_0003.JPG")
        val stacks = StackIndex(members = mapOf("stack1" to listOf("primary1", "member1")))

        val cards = CardGrouping.build(listOf(stackMember, raw, stackPrimary, single, jpg), stacks)

        assertEquals(listOf("primary1", "single1", "jpg1"), cards.map { it.group.primary.id })
        assertTrue(cards[0].let { !it.needsStack && it.group.companions.map { c -> c.id } == listOf("member1") })
        assertFalse(cards[1].needsStack)
        assertTrue(cards[2].needsStack)
    }
}
