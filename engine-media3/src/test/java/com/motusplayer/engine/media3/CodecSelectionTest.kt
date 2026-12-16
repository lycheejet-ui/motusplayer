package com.motusplayer.engine.media3

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecSelectionTest {

    @Test
    fun `isSoftwareCodecName detects standard software decoders accurately`() {
        assertTrue(CodecSelection.isSoftwareCodecName("OMX.google.h264.decoder"))
        assertTrue(CodecSelection.isSoftwareCodecName("c2.android.hevc.decoder"))
        assertTrue(CodecSelection.isSoftwareCodecName("OMX.qcom.video.decoder.avc.sw.test"))
        assertTrue(CodecSelection.isSoftwareCodecName("OMX.ffmpeg.h264.decoder"))
    }

    @Test
    fun `isSoftwareCodecName does not flag vendor hardware decoders as software`() {
        assertFalse(CodecSelection.isSoftwareCodecName("c2.qti.avc.decoder"))
        assertFalse(CodecSelection.isSoftwareCodecName("c2.mtk.hevc.decoder"))
        assertFalse(CodecSelection.isSoftwareCodecName("OMX.Exynos.avc.dec"))
        assertFalse(CodecSelection.isSoftwareCodecName("c2.hisilicon.video.decoder.hevc"))
    }
}
