package com.shuffle4android

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import java.util.Locale

data class SyncResult(val trackCount: Int)

object ShuffleSyncService {
    private val audioExtensions = setOf("mp3", "m4a", "wav")

    fun countAudioFiles(context: Context, treeUri: Uri): Int =
        findAudioFiles(requireRoot(context, treeUri)).size

    suspend fun synchronize(
        context: Context,
        sourceTreeUri: Uri,
        targetTreeUri: Uri,
        onProgress: suspend (current: Int, total: Int, filename: String) -> Unit,
    ): SyncResult {
        if (treesOverlap(sourceTreeUri, targetTreeUri)) {
            throw IOException("Quell- und Zielordner dürfen sich nicht überschneiden.")
        }

        val sourceFiles = findAudioFiles(requireRoot(context, sourceTreeUri))
        if (sourceFiles.isEmpty()) {
            throw IOException("Im Quellordner wurden keine MP3-, M4A- oder WAV-Dateien gefunden.")
        }

        val targetRoot = requireRoot(context, targetTreeUri)
        val ipodControl = getOrCreateDirectory(targetRoot, "iPod_Control")
        val musicDirectory = getOrCreateDirectory(ipodControl, "Music")
        val itunesDirectory = getOrCreateDirectory(ipodControl, "iTunes")

        deleteExistingAudio(musicDirectory)

        val tracks = ArrayList<IpodTrack>(sourceFiles.size)
        onProgress(0, sourceFiles.size, "")
        sourceFiles.forEachIndexed { index, source ->
            val extension = extensionOf(source.name)
            val outputName = String.format(Locale.ROOT, "track_%03d.%s", index + 1, extension)
            val mimeType = when (extension) {
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                else -> "audio/wav"
            }
            val destination = musicDirectory.createFile(mimeType, outputName)
                ?: throw IOException("Zieldatei konnte nicht angelegt werden: $outputName")

            val input = context.contentResolver.openInputStream(source.uri)
                ?: throw IOException("Quelldatei kann nicht geöffnet werden: ${source.name}")
            input.use { inputStream ->
                val output = context.contentResolver.openOutputStream(destination.uri, "wt")
                    ?: throw IOException("Zieldatei kann nicht beschrieben werden: $outputName")
                output.use { outputStream -> inputStream.copyTo(outputStream) }
            }

            val fileType = when (extension) {
                "mp3" -> 1
                "m4a" -> 2
                else -> 4
            }
            tracks += IpodTrack(outputName, fileType)
            onProgress(index + 1, sourceFiles.size, outputName)
        }

        val oldDatabase = itunesDirectory.findFile("iTunesSD")
        if (oldDatabase != null && !oldDatabase.delete()) {
            throw IOException("Die alte iTunesSD-Datenbank konnte nicht ersetzt werden.")
        }
        val database = itunesDirectory.createFile("application/octet-stream", "iTunesSD")
            ?: throw IOException("Die iTunesSD-Datenbank konnte nicht angelegt werden.")
        val databaseOutput = context.contentResolver.openOutputStream(database.uri, "wt")
            ?: throw IOException("Die iTunesSD-Datenbank kann nicht beschrieben werden.")
        databaseOutput.use { ITunesSdGenerator.write(tracks, it) }

        return SyncResult(tracks.size)
    }

    private fun requireRoot(context: Context, treeUri: Uri): DocumentFile =
        DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("Der ausgewählte Ordner ist nicht mehr verfügbar.")

    private fun treesOverlap(first: Uri, second: Uri): Boolean {
        if (first.authority != second.authority) return false
        val firstId = DocumentsContract.getTreeDocumentId(first)
        val secondId = DocumentsContract.getTreeDocumentId(second)
        val (firstVolume, firstPath) = splitDocumentId(firstId)
        val (secondVolume, secondPath) = splitDocumentId(secondId)
        if (firstVolume != secondVolume) return false
        return isPathAtOrBelow(firstPath, secondPath) || isPathAtOrBelow(secondPath, firstPath)
    }

    private fun splitDocumentId(documentId: String): Pair<String, String> {
        val separator = documentId.indexOf(':')
        return if (separator >= 0) {
            documentId.substring(0, separator).lowercase(Locale.ROOT) to
                documentId.substring(separator + 1).trim('/').lowercase(Locale.ROOT)
        } else {
            "" to documentId.trim('/').lowercase(Locale.ROOT)
        }
    }

    private fun isPathAtOrBelow(path: String, possibleParent: String): Boolean =
        possibleParent.isEmpty() || path == possibleParent || path.startsWith("$possibleParent/")

    private fun findAudioFiles(root: DocumentFile): List<DocumentFile> {
        val result = mutableListOf<DocumentFile>()
        val visitedDirectories = mutableSetOf<String>()

        fun visit(directory: DocumentFile) {
            if (!visitedDirectories.add(directory.uri.toString())) return
            directory.listFiles()
                .sortedBy { it.name.orEmpty().lowercase(Locale.ROOT) }
                .forEach { child ->
                    when {
                        child.isDirectory -> visit(child)
                        child.isFile && extensionOf(child.name) in audioExtensions -> result += child
                    }
                }
        }

        visit(root)
        return result
    }

    private fun deleteExistingAudio(directory: DocumentFile) {
        directory.listFiles().forEach { child ->
            when {
                child.isDirectory -> deleteExistingAudio(child)
                child.isFile && extensionOf(child.name) in audioExtensions -> {
                    if (!child.delete()) {
                        throw IOException("Eine alte Audiodatei konnte nicht gelöscht werden: ${child.name}")
                    }
                }
            }
        }
    }

    private fun getOrCreateDirectory(parent: DocumentFile, name: String): DocumentFile {
        val existing = parent.findFile(name)
        if (existing != null) {
            if (!existing.isDirectory) {
                throw IOException("$name existiert im iPod-Ziel, ist aber kein Ordner.")
            }
            return existing
        }
        return parent.createDirectory(name)
            ?: throw IOException("Der iPod-Ordner $name konnte nicht angelegt werden.")
    }

    private fun extensionOf(filename: String?): String =
        filename?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
}
