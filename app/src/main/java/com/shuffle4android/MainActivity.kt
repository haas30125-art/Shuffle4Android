package com.shuffle4android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ShuffleSyncScreen()
                }
            }
        }
    }
}

private enum class FolderChoice { SOURCE, TARGET }

@Composable
private fun ShuffleSyncScreen() {
    val context = LocalContext.current
    val preferences = remember {
        context.getSharedPreferences("shuffle_sync", Context.MODE_PRIVATE)
    }
    val scope = rememberCoroutineScope()

    var sourceUri by remember {
        mutableStateOf(preferences.getString("source_uri", null)?.let(Uri::parse))
    }
    var targetUri by remember {
        mutableStateOf(preferences.getString("target_uri", null)?.let(Uri::parse))
    }
    var sourceCount by remember { mutableIntStateOf(0) }
    var sourceCountError by remember { mutableStateOf<String?>(null) }
    var sourceFolderName by remember { mutableStateOf("Noch kein Ordner ausgewählt") }
    var targetFolderName by remember { mutableStateOf("Noch kein Ordner ausgewählt") }
    var syncing by remember { mutableStateOf(false) }
    var progressCurrent by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var progressFilename by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var pendingChoice by remember { mutableStateOf(FolderChoice.SOURCE) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val resultData = result.data
        val uri = resultData?.data
        if (result.resultCode == Activity.RESULT_OK && resultData != null && uri != null) {
            val requestedFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                (if (pendingChoice == FolderChoice.TARGET) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            val grantedFlags = resultData.flags and
                (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            try {
                if ((grantedFlags and requestedFlags) != requestedFlags) {
                    throw SecurityException("Der Ordneranbieter hat nicht alle benötigten Zugriffsrechte erteilt.")
                }
                context.contentResolver.takePersistableUriPermission(uri, requestedFlags)
                if (pendingChoice == FolderChoice.SOURCE) {
                    sourceUri = uri
                    preferences.edit().putString("source_uri", uri.toString()).apply()
                } else {
                    targetUri = uri
                    preferences.edit().putString("target_uri", uri.toString()).apply()
                }
                message = null
            } catch (exception: SecurityException) {
                message = "Der Ordnerzugriff konnte nicht dauerhaft gespeichert werden: ${exception.message}"
                isError = true
            }
        }
    }

    LaunchedEffect(sourceUri) {
        val selected = sourceUri ?: return@LaunchedEffect
        sourceCountError = null
        try {
            val scan = withContext(Dispatchers.IO) {
                val folder = DocumentFile.fromTreeUri(context, selected)
                    ?: throw IOException("Der Quellordner ist nicht mehr verfügbar.")
                (folder.name ?: selected.lastPathSegment.orEmpty()) to
                    ShuffleSyncService.countAudioFiles(context, selected)
            }
            sourceFolderName = scan.first
            sourceCount = scan.second
        } catch (exception: IOException) {
            sourceFolderName = selected.lastPathSegment ?: "Quellordner"
            sourceCountError = exception.message ?: "Der Quellordner konnte nicht gelesen werden."
        } catch (exception: SecurityException) {
            sourceFolderName = selected.lastPathSegment ?: "Quellordner"
            sourceCountError = exception.message ?: "Der Zugriff auf den Quellordner wurde verweigert."
        }
    }

    LaunchedEffect(targetUri) {
        val selected = targetUri ?: return@LaunchedEffect
        try {
            targetFolderName = withContext(Dispatchers.IO) {
                DocumentFile.fromTreeUri(context, selected)?.name
                    ?: selected.lastPathSegment
                    ?: selected.toString()
            }
        } catch (exception: SecurityException) {
            targetFolderName = selected.lastPathSegment ?: "iPod-Zielordner"
        }
    }

    fun pickFolder(initialUri: Uri?) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
            )
            if (initialUri != null) {
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
            }
        }
        folderPicker.launch(intent)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Shuffle Sync",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "Musik direkt vom Smartphone auf den iPod shuffle (4. Generation) kopieren.",
            style = MaterialTheme.typography.bodyLarge,
        )

        FolderCard(
            title = "Musik-Quellordner",
            folderName = sourceFolderName,
            detail = when {
                sourceCountError != null -> sourceCountError!!
                sourceUri != null -> "$sourceCount unterstützte Audiodateien gefunden"
                else -> "MP3, M4A und WAV werden rekursiv gesucht."
            },
            buttonText = "Quellordner auswählen",
            enabled = !syncing,
            onClick = {
                pendingChoice = FolderChoice.SOURCE
                pickFolder(sourceUri)
            },
        )

        FolderCard(
            title = "iPod-Zielordner",
            folderName = targetFolderName,
            detail = "Wähle das Hauptverzeichnis des iPod-Laufwerks.",
            buttonText = "iPod-Ordner auswählen",
            enabled = !syncing,
            onClick = {
                pendingChoice = FolderChoice.TARGET
                pickFolder(targetUri)
            },
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Beim Synchronisieren werden vorhandene MP3-, M4A- und WAV-Dateien im iPod-Musikordner gelöscht und durch die ausgewählten Titel ersetzt.",
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Button(
            onClick = {
                val source = sourceUri
                val target = targetUri
                if (source == null || target == null) {
                    message = "Bitte wähle zuerst Quell- und iPod-Zielordner aus."
                    isError = true
                    return@Button
                }
                syncing = true
                progressCurrent = 0
                progressTotal = 0
                progressFilename = ""
                message = null
                scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            ShuffleSyncService.synchronize(
                                context = context,
                                sourceTreeUri = source,
                                targetTreeUri = target,
                            ) { current, total, filename ->
                                withContext(Dispatchers.Main) {
                                    progressCurrent = current
                                    progressTotal = total
                                    progressFilename = filename
                                }
                            }
                        }
                        message = "Synchronisierung abgeschlossen: ${result.trackCount} Titel übertragen."
                        isError = false
                        sourceCount = result.trackCount
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: IOException) {
                        message = exception.message ?: "Beim Synchronisieren ist ein Dateifehler aufgetreten."
                        isError = true
                    } catch (exception: SecurityException) {
                        message = exception.message ?: "Der Zugriff auf einen Ordner wurde verweigert."
                        isError = true
                    } catch (exception: IllegalArgumentException) {
                        message = exception.message ?: "Die iTunesSD-Datenbank konnte nicht erstellt werden."
                        isError = true
                    } finally {
                        syncing = false
                    }
                }
            },
            enabled = !syncing && sourceUri != null && targetUri != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Auf iPod synchronisieren")
        }

        if (syncing) {
            LinearProgressIndicator(
                progress = {
                    if (progressTotal == 0) 0f else progressCurrent.toFloat() / progressTotal
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                if (progressTotal == 0) "iPod wird vorbereitet …"
                else "Titel $progressCurrent von $progressTotal" +
                    if (progressFilename.isNotEmpty()) ": $progressFilename" else "",
            )
        }

        message?.let {
            Text(
                text = it,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun FolderCard(
    title: String,
    folderName: String,
    detail: String,
    buttonText: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(folderName, style = MaterialTheme.typography.bodyMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall)
            Spacer(modifier = Modifier.height(2.dp))
            OutlinedButton(onClick = onClick, enabled = enabled) {
                Text(buttonText)
            }
        }
    }
}
