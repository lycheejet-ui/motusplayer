package com.motusplayer.engine.mpv

import com.motusplayer.core.model.DecoderMode
import com.motusplayer.core.model.VideoEq
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvOptionsTest {

    @Test
    fun `hwdecStringFor maps decoder modes to mpv-android hwdec values`() {
        assertEquals("mediacodec-copy", MpvOptions.hwdecStringFor(DecoderMode.AUTO, hardwareSupported = true))
        assertEquals("mediacodec,mediacodec-copy", MpvOptions.hwdecStringFor(DecoderMode.HW, hardwareSupported = true))
        assertEquals("no", MpvOptions.hwdecStringFor(DecoderMode.SW, hardwareSupported = true))
    }

    @Test
    fun `hwdecStringFor forces software decoding when hardware MediaCodec is unreliable`() {
        assertEquals("no", MpvOptions.hwdecStringFor(DecoderMode.AUTO, hardwareSupported = false))
        assertEquals("no", MpvOptions.hwdecStringFor(DecoderMode.HW, hardwareSupported = false))
        assertEquals("no", MpvOptions.hwdecStringFor(DecoderMode.SW, hardwareSupported = false))
    }

    @Test
    fun `isHardwareMediaCodecReliable distinguishes virtualized emulators from physical hardware`() {
        assertFalse(
            MpvOptions.isHardwareMediaCodecReliable(
                hardware = "ranchu",
                device = "emu64a",
                product = "sdk_gphone64_arm64",
                fingerprint = "google/sdk_gphone64_arm64/emu64a:16/..."
            )
        )
        assertTrue(
            MpvOptions.isHardwareMediaCodecReliable(
                hardware = "qcom",
                device = "kalama",
                product = "missi",
                fingerprint = "Xiaomi/missi/missi:15/..."
            )
        )
    }

    @Test
    fun `formatDecoderLabel formats active hardware and software states clearly`() {
        assertEquals("mpv · mediacodec (h264)", MpvOptions.formatDecoderLabel("mediacodec", "h264"))
        assertEquals("mpv · mediacodec-copy (h264)", MpvOptions.formatDecoderLabel("mediacodec-copy", "h264"))
        assertEquals("mpv · FFmpeg SW (hevc)", MpvOptions.formatDecoderLabel("no", "hevc"))
        assertEquals("mpv · FFmpeg SW", MpvOptions.formatDecoderLabel("", null))
    }

    @Test
    fun `VideoEq clamped keeps parameters within -100 to 100`() {
        val clamped = VideoEq(brightness = 250, contrast = -200, saturation = 30, gamma = -50).clamped()
        assertEquals(VideoEq(brightness = 100, contrast = -100, saturation = 30, gamma = -50), clamped)
    }
}
