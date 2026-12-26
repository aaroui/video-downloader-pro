package com.aaroui.videodownloader

import org.junit.Assert.*
import org.junit.Test

class TransferProgressTest {
    private fun line(id: String, downloaded: Long, total: Long, video: Boolean, status: String = "downloading") =
        listOf("VDP_DL", status, downloaded.toString(), total.toString(), "NA", "NA",
            if(video) "avc1" else "none", if(video) "none" else "mp4a", id,
            "\"file.f$id.mp4\"", "1048576", "10").joinToString("\t")

    @Test fun twoStreamsNeverMoveBackwardsOrReach100BeforeSaving() {
        val tracker = TransferProgress(false, 0)
        tracker.accept("[info] abc: Downloading 1 format(s): 137+140", 1)
        val first = tracker.accept(line("137", 95, 100, true), 2)!!
        assertEquals(TransferStage.VIDEO, first.stage)
        assertEquals(2, first.parts)
        assertEquals(.4465f, first.overall, .0001f)
        val oscillation = tracker.accept(line("137", 95, 120, true), 3)!!
        assertTrue(oscillation.overall >= first.overall)
        val videoDone = tracker.accept(line("137", 100, 100, true, "finished"), 4)!!
        val audio = tracker.accept(line("140", 1, 100, false), 5)!!
        assertEquals(TransferStage.AUDIO, audio.stage)
        assertEquals(2, audio.part)
        assertTrue(audio.overall >= videoDone.overall)
        val audioDone = tracker.accept(line("140", 100, 100, false, "finished"), 6)!!
        assertTrue(audioDone.overall < 1f)
        val merging = tracker.accept("VDP_PP\tstarted\tMerger", 7)!!
        assertEquals(TransferStage.MERGING, merging.stage)
        assertFalse(merging.known)
        assertTrue(merging.overall >= audioDone.overall)
        val saving = tracker.saving(50, 100, 8)
        assertEquals(TransferStage.SAVING, saving.stage)
        assertTrue(saving.overall < 1f)
        assertEquals(1f, tracker.complete(9).overall, .0001f)
    }
    @Test fun oneCombinedStreamUsesOnePart() {
        val tracker = TransferProgress(false, 0)
        tracker.accept("[info] abc: Downloading 1 format(s): 18", 1)
        val state = tracker.accept(line("18", 50, 100, true), 2)!!
        assertEquals(1, state.parts)
        assertEquals(.47f, state.overall, .0001f)
        assertEquals(1048576.0, state.speedBytes!!, .001)
        assertEquals(10L, state.etaSeconds!!)
    }
    @Test fun audioOnlyAndUnknownSizeStayAccurate() {
        val tracker = TransferProgress(true, 0)
        val state = tracker.accept("VDP_DL\tdownloading\t100\tNA\tNA\tNA\tnone\topus\t251\t\"f.webm\"\t1024\tNA", 1)!!
        assertFalse(state.known)
        assertEquals(TransferStage.AUDIO, state.stage)
        assertEquals(1, state.parts)
        assertEquals(.94f, tracker.accept(line("251", 100, 100, false, "finished"), 2)!!.overall, .0001f)
        assertEquals(TransferStage.CONVERTING, tracker.accept("[ExtractAudio] Destination: track.mp3", 3)!!.stage)
    }
    @Test fun earlyMetadataHookDoesNotJumpToEnd() {
        val tracker = TransferProgress(false, 0)
        assertNull(tracker.accept("VDP_PP\tstarted\tMetadataParser", 1))
        assertEquals(0f, tracker.snapshot.overall, .001f)
    }
}
