package com.shuffle4android

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

data class IpodTrack(
    val filename: String,
    val fileType: Int,
)

object ITunesSdGenerator {
    private const val DATABASE_HEADER_SIZE = 64
    private const val TRACK_HEADER_SIZE = 20
    private const val TRACK_RECORD_SIZE = 372
    private const val PLAYLIST_HEADER_SIZE = 24
    private const val PLAYLIST_RECORD_HEADER_SIZE = 44

    private const val SHDB_MAGIC = 0x73686462
    private const val SHTH_MAGIC = 0x73687468
    private const val SHTR_MAGIC = 0x73687472
    private const val SHPH_MAGIC = 0x73687068
    private const val SHPL_MAGIC = 0x7368706c

    fun write(tracks: List<IpodTrack>, output: OutputStream) {
        output.write(generateBytes(tracks))
    }

    internal fun generateBytes(tracks: List<IpodTrack>): ByteArray {
        validateTracks(tracks)

        val trackCount = tracks.size
        val trackIndexSize = TRACK_HEADER_SIZE + (trackCount * 4)
        val trackSectionSize = trackIndexSize + (trackCount * TRACK_RECORD_SIZE)
        val playlistOffset = DATABASE_HEADER_SIZE + trackSectionSize
        val playlistRecordSize = PLAYLIST_RECORD_HEADER_SIZE + (trackCount * 4)
        val totalSize = playlistOffset + PLAYLIST_HEADER_SIZE + playlistRecordSize
        val buffer = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        buffer.putInt(SHDB_MAGIC)
        buffer.putInt(0x02000003)
        buffer.putInt(DATABASE_HEADER_SIZE)
        buffer.putInt(trackCount)
        buffer.putInt(1)
        buffer.putLong(0L)
        buffer.put(0)
        buffer.put(0)
        buffer.putShort(0)
        buffer.putInt(trackCount)
        buffer.putInt(DATABASE_HEADER_SIZE)
        buffer.putInt(playlistOffset)
        buffer.put(ByteArray(20))

        buffer.putInt(SHTH_MAGIC)
        buffer.putInt(trackIndexSize)
        buffer.putInt(trackCount)
        buffer.putLong(0L)
        val firstTrackOffset = DATABASE_HEADER_SIZE + trackIndexSize
        repeat(trackCount) { index ->
            buffer.putInt(firstTrackOffset + (index * TRACK_RECORD_SIZE))
        }

        tracks.forEach { track ->
            buffer.putInt(SHTR_MAGIC)
            buffer.putInt(TRACK_RECORD_SIZE)
            buffer.putInt(0)
            buffer.putInt(0)
            buffer.putInt(0)
            buffer.putInt(track.fileType)
            val path = "/iPod_Control/Music/${track.filename}"
                .toByteArray(StandardCharsets.US_ASCII)
            buffer.put(path)
            buffer.position(buffer.position() + (256 - path.size))
            buffer.putInt(0)
            buffer.put(1)
            buffer.put(0)
            buffer.put(0)
            buffer.put(0)
            buffer.putInt(0x200)
            buffer.putInt(0x200)
            buffer.putInt(0)
            buffer.putInt(0)
            buffer.putInt(0)
            buffer.putInt(0)
            buffer.putInt(0)
            buffer.putShort(1)
            buffer.putShort(0)
            buffer.putLong(0L)
            buffer.put(ByteArray(8))
            buffer.putInt(0)
            buffer.put(ByteArray(32))
        }

        buffer.putInt(SHPH_MAGIC)
        buffer.putInt(PLAYLIST_HEADER_SIZE)
        buffer.putInt(1)
        buffer.putShort(0xffff.toShort())
        buffer.putShort(1)
        buffer.putShort(0xffff.toShort())
        buffer.putShort(0)
        buffer.putInt(playlistOffset + PLAYLIST_HEADER_SIZE)

        buffer.putInt(SHPL_MAGIC)
        buffer.putInt(playlistRecordSize)
        buffer.putInt(trackCount)
        buffer.putInt(0)
        buffer.put(ByteArray(8))
        buffer.putInt(1)
        buffer.put(ByteArray(16))
        repeat(trackCount) { index -> buffer.putInt(index) }

        check(buffer.position() == totalSize) {
            "iTunesSD size mismatch: ${buffer.position()} != $totalSize"
        }
        return buffer.array()
    }

    private fun validateTracks(tracks: List<IpodTrack>) {
        require(tracks.size <= (Int.MAX_VALUE - 152) / 380) {
            "Zu viele Titel für eine iTunesSD-Datei."
        }
        tracks.forEach { track ->
            require(track.fileType in 1..4 && track.fileType != 3) {
                "Nicht unterstützter iPod-Dateityp: ${track.fileType}"
            }
            val path = "/iPod_Control/Music/${track.filename}"
            require(path.all { it.code in 0x20..0x7e }) {
                "Der iPod-Pfad muss aus druckbaren ASCII-Zeichen bestehen."
            }
            require(path.toByteArray(StandardCharsets.US_ASCII).size < 256) {
                "Der iPod-Pfad ist zu lang für den Track-Eintrag."
            }
        }
    }
}
