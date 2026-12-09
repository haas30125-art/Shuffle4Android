package com.shuffle4android

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Test

class ITunesSdGeneratorTest {
    @Test
    fun writesLittleEndianHeadersOffsetsAndMasterTrackList() {
        val bytes = ITunesSdGenerator.generateBytes(
            listOf(
                IpodTrack("track_001.mp3", 1),
                IpodTrack("track_002.m4a", 2),
                IpodTrack("track_003.wav", 4),
            ),
        )
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals("bdhs", String(bytes, 0, 4, StandardCharsets.US_ASCII))
        assertEquals(0x02000003, buffer.getInt(4))
        assertEquals(3, buffer.getInt(12))
        assertEquals(1, buffer.getInt(16))
        assertEquals(64, buffer.getInt(36))
        assertEquals(64 + 20 + (3 * 376), buffer.getInt(40))

        val firstTrackOffset = 64 + 20 + (3 * 4)
        assertEquals(firstTrackOffset, buffer.getInt(84))
        assertEquals(firstTrackOffset + 372, buffer.getInt(88))
        assertEquals(firstTrackOffset + (2 * 372), buffer.getInt(92))
        assertEquals("rths", String(bytes, firstTrackOffset, 4, StandardCharsets.US_ASCII))
        assertEquals(372, buffer.getInt(firstTrackOffset + 4))
        assertEquals(1, buffer.getInt(firstTrackOffset + 20))
        val trackPath = "/iPod_Control/Music/track_001.mp3"
        assertEquals(trackPath, String(bytes, firstTrackOffset + 24, trackPath.length, StandardCharsets.US_ASCII))
        assertEquals(0, bytes[firstTrackOffset + 24 + trackPath.length].toInt())
        assertEquals(2, buffer.getInt(firstTrackOffset + 372 + 20))
        assertEquals(4, buffer.getInt(firstTrackOffset + (2 * 372) + 20))

        val playlistHeaderOffset = buffer.getInt(40)
        assertEquals("hphs", String(bytes, playlistHeaderOffset, 4, StandardCharsets.US_ASCII))
        val masterPlaylistOffset = buffer.getInt(playlistHeaderOffset + 20)
        assertEquals("lphs", String(bytes, masterPlaylistOffset, 4, StandardCharsets.US_ASCII))
        assertEquals(3, buffer.getInt(masterPlaylistOffset + 8))
        assertEquals(0, buffer.getInt(masterPlaylistOffset + 44))
        assertEquals(1, buffer.getInt(masterPlaylistOffset + 48))
        assertEquals(2, buffer.getInt(masterPlaylistOffset + 52))
        assertEquals(masterPlaylistOffset + 56, bytes.size)
    }

    @Test
    fun supportsAnEmptyDatabaseWithoutMalformedOffsets() {
        val bytes = ITunesSdGenerator.generateBytes(emptyList())
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals(152, bytes.size)
        assertEquals(84, buffer.getInt(40))
        assertEquals(0, buffer.getInt(12))
        assertEquals(108, buffer.getInt(104))
        assertEquals("lphs", String(bytes, 108, 4, StandardCharsets.US_ASCII))
        assertEquals(0, buffer.getInt(116))
    }
}
