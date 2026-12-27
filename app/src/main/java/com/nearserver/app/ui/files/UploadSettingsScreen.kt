package com.nearserver.app.ui.files

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nearserver.app.core.files.FileRepository
import com.nearserver.app.core.files.StorageRoot
import com.nearserver.app.core.util.Formatting
import com.nearserver.app.core.util.Lang
import com.nearserver.app.server.ServerManager
import com.nearserver.app.server.SizeUnit
import com.nearserver.app.server.UploadSettings
import java.io.File

/**
 * Settings for files sent by clients ("Przyjmuj pliki" ⋮): target folder, optional
 * per-person size limit, the always-on executable block, and who sent how much.
 */
@Composable
fun UploadSettingsScreen(onBack: () -> Unit) {
    val settings by ServerManager.uploadSettings.collectAsStateWithLifecycle()
    val usage by ServerManager.uploadUsage.collectAsStateWithLifecycle()
    var pickFolder by rememberSaveable { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }

    // The folder browser replaces this screen (not a separate dialog window), so it
    // stays inside the app's layout above the navigation bar on every device.
    if (pickFolder) {
        FolderPicker(
            initial = settings.folder,
            onPick = { ServerManager.setUploadFolder(it); pickFolder = false },
            onDismiss = { pickFolder = false },
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = Lang.tr("Wstecz", "Back"))
            }
            Text(
                Lang.tr("Odbieranie plików", "Receiving files"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = settings.enabled, onCheckedChange = ServerManager::setUploadEnabled)
            Spacer(Modifier.width(12.dp))
        }

        LazyColumn(Modifier.fillMaxSize()) {
            item { SectionTitle(Lang.tr("Folder docelowy", "Destination folder")) }
            item {
                ListItem(
                    headlineContent = { Text(displayUploadPath(settings.folder)) },
                    supportingContent = {
                        Text(
                            if (settings.folder == ServerManager.defaultUploadFolder) {
                                Lang.tr("Domyślny folder (Pobrane)", "Default folder (Downloads)")
                            } else {
                                settings.folder
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    leadingContent = { Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    trailingContent = {
                        TextButton(onClick = { pickFolder = true }) { Text(Lang.tr("Zmień", "Change")) }
                    },
                    modifier = Modifier.clickable { pickFolder = true },
                )
            }
            if (settings.folder != ServerManager.defaultUploadFolder) {
                item {
                    TextButton(
                        onClick = { ServerManager.setUploadFolder(ServerManager.defaultUploadFolder) },
                        modifier = Modifier.padding(start = 12.dp),
                    ) { Text(Lang.tr("Przywróć domyślny (Pobrane)", "Restore default (Downloads)")) }
                }
            }

            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item { SectionTitle(Lang.tr("Limit na osobę", "Limit per person")) }
            item { LimitSection(settings) }

            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.Block, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                Lang.tr("Pliki wykonywalne są zawsze odrzucane", "Executable files are always rejected"),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                Lang.tr(
                                    "Aplikacje i programy (APK, EXE, MSI, JAR, DEX…) oraz skrypty (BAT, PS1, VBS, JS, SH, PY…).",
                                    "Apps and programs (APK, EXE, MSI, JAR, DEX…) and scripts (BAT, PS1, VBS, JS, SH, PY…).",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item {
                Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { SectionTitle(Lang.tr("Wysłane przez klientów", "Sent by clients")) }
                    if (usage.isNotEmpty()) {
                        TextButton(onClick = { confirmReset = true }) { Text(Lang.tr("Wyzeruj", "Reset")) }
                    }
                }
            }
            if (usage.isEmpty()) {
                item {
                    Text(
                        Lang.tr("Nikt jeszcze nie wysłał plików.", "No one has uploaded files yet."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            } else {
                items(usage, key = { it.host }) { u ->
                    val limit = settings.limitBytes
                    ListItem(
                        headlineContent = {
                            Text(
                                u.nick.ifBlank { Lang.tr("Anonimowe urządzenie", "Anonymous device") },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = {
                            Text(
                                Lang.tr("${u.host} • plików: ${u.files}", "${u.host} • files: ${u.files}"),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        leadingContent = { Icon(Icons.Rounded.Devices, contentDescription = null) },
                        trailingContent = {
                            Text(
                                if (limit != null) "${Formatting.size(u.bytes)} / ${settings.limitLabel}"
                                else Formatting.size(u.bytes),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (limit != null && u.bytes >= limit) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
            }
            item { Spacer(Modifier.size(24.dp)) }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(Lang.tr("Wyzerować liczniki?", "Reset counters?")) },
            text = {
                Text(
                    Lang.tr(
                        "Każda osoba znów będzie mogła wysłać pliki do pełnego limitu. Odebrane pliki nie zostaną usunięte.",
                        "Everyone will be able to upload up to the full limit again. Received files will not be deleted.",
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = { ServerManager.resetUploadUsage(); confirmReset = false }) {
                    Text(Lang.tr("Wyzeruj", "Reset"))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text(Lang.tr("Anuluj", "Cancel")) }
            },
        )
    }
}

@Composable
private fun LimitSection(settings: UploadSettings) {
    // Text kept locally so partial input ("1," or "") is not rejected while typing.
    var text by rememberSaveable { mutableStateOf(UploadSettings.formatValue(settings.limitValue)) }
    val parsed = text.replace(',', '.').toDoubleOrNull()
    val invalid = settings.limitEnabled && (parsed == null || parsed <= 0)

    Column {
        ListItem(
            headlineContent = { Text(Lang.tr("Ogranicz rozmiar", "Limit size")) },
            supportingContent = {
                Text(
                    Lang.tr(
                        "Łączny rozmiar plików, jaki jedna osoba (urządzenie) może wysłać.",
                        "Total size of files one person (device) can upload.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            leadingContent = { Icon(Icons.Rounded.DataUsage, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            trailingContent = {
                Switch(checked = settings.limitEnabled, onCheckedChange = ServerManager::setUploadLimitEnabled)
            },
        )
        if (settings.limitEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v ->
                        val clean = v.filter { it.isDigit() || it == ',' || it == '.' }.take(9)
                        // At most one decimal separator.
                        if (clean.count { it == ',' || it == '.' } <= 1) {
                            text = clean
                            clean.replace(',', '.').toDoubleOrNull()?.let { num ->
                                if (num > 0) ServerManager.setUploadLimit(num, settings.limitUnit)
                            }
                        }
                    },
                    label = { Text(Lang.tr("Limit", "Limit")) },
                    isError = invalid,
                    supportingText = if (invalid) {
                        { Text(Lang.tr("Wpisz liczbę większą od 0", "Enter a number greater than 0")) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                SizeUnit.entries.forEach { unit ->
                    FilterChip(
                        selected = settings.limitUnit == unit,
                        onClick = { ServerManager.setUploadLimit(parsed?.takeIf { it > 0 } ?: settings.limitValue, unit) },
                        label = { Text(unit.label) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
    )
}

/**
 * Folder browser for the upload target, shown in place of the settings screen. Starts
 * in [initial] (or the list of storage volumes when it does not exist), shows
 * sub-folders only, can create a new folder, and returns the chosen absolute path.
 * Only writable folders can be chosen. System back goes one folder up.
 */
@Composable
private fun FolderPicker(
    initial: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val roots = remember { FileRepository.roots(context) }
    // null = list of storage volumes.
    var current by rememberSaveable {
        mutableStateOf(initial.takeIf { File(it).isDirectory && roots.any { r -> it.startsWith(r.path) } })
    }
    var refresh by remember { mutableStateOf(0) }
    var newFolder by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val dirs = remember(current, refresh) {
        current?.let { path ->
            (File(path).listFiles() ?: emptyArray())
                .filter { it.isDirectory && !it.isHidden }
                .sortedBy { it.name.lowercase() }
        } ?: emptyList()
    }
    val atRoot = current != null && roots.any { it.path == current }
    val canWrite = current?.let { File(it).canWrite() } == true

    val goUp: () -> Unit = {
        when {
            current == null -> onDismiss()
            atRoot -> current = null
            else -> current = File(current!!).parentFile?.absolutePath
        }
    }
    BackHandler(onBack = goUp)

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = goUp) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = Lang.tr("W górę", "Up"))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    Lang.tr("Wybierz folder", "Choose folder"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    current?.let { displayUploadPath(it) } ?: Lang.tr("Pamięć urządzenia", "Device storage"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (current != null) {
                IconButton(onClick = { newFolder = true }, enabled = canWrite) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = Lang.tr("Nowy folder", "New folder"))
                }
            }
        }
        HorizontalDivider()

        LazyColumn(Modifier.weight(1f)) {
            if (current == null) {
                items(roots, key = { it.path }) { root: StorageRoot ->
                    ListItem(
                        headlineContent = { Text(FileRepository.displayName(root)) },
                        supportingContent = { Text(root.path, style = MaterialTheme.typography.bodySmall) },
                        leadingContent = {
                            Icon(
                                if (root.removable) Icons.Rounded.SdStorage else Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        modifier = Modifier.clickable { current = root.path },
                    )
                }
            } else if (dirs.isEmpty()) {
                item {
                    Text(
                        Lang.tr("Brak podfolderów.", "No subfolders."),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            } else {
                items(dirs, key = { it.absolutePath }) { dir ->
                    ListItem(
                        headlineContent = { Text(dir.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable { current = dir.absolutePath },
                    )
                }
            }
        }

        HorizontalDivider()
        if (current != null && !canWrite) {
            Text(
                Lang.tr("Brak prawa zapisu w tym folderze.", "No write permission in this folder."),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                Text(Lang.tr("Anuluj", "Cancel"))
            }
            Button(
                onClick = { current?.let(onPick) },
                enabled = current != null && canWrite,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(Lang.tr("Wybierz ten", "Choose this"))
            }
        }
    }

    if (newFolder) {
        var name by remember { mutableStateOf("") }
        val err = error
        AlertDialog(
            onDismissRequest = { newFolder = false; error = null },
            title = { Text(Lang.tr("Nowy folder", "New folder")) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    singleLine = true,
                    label = { Text(Lang.tr("Nazwa", "Name")) },
                    isError = err != null,
                    supportingText = if (err != null) {
                        { Text(err) }
                    } else {
                        null
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = name.trim()
                    when {
                        clean.isEmpty() || clean == "." || clean == ".." ||
                            clean.any { it in "/\\:*?\"<>|" } -> error = Lang.tr("Nieprawidłowa nazwa", "Invalid name")
                        else -> {
                            val dir = File(current!!, clean)
                            if (dir.exists() || dir.mkdir()) {
                                newFolder = false
                                error = null
                                current = dir.absolutePath
                                refresh++
                            } else {
                                error = Lang.tr("Nie udało się utworzyć folderu", "Could not create folder")
                            }
                        }
                    }
                }) { Text(Lang.tr("Utwórz", "Create")) }
            },
            dismissButton = {
                TextButton(onClick = { newFolder = false; error = null }) {
                    Text(Lang.tr("Anuluj", "Cancel"))
                }
            },
        )
    }
}

/** "/storage/emulated/0/Documents/NearServer" → "Pamięć wewnętrzna/Documents/NearServer" or "Internal storage/...". */
fun displayUploadPath(path: String): String {
    val internal = runCatching { Environment.getExternalStorageDirectory().absolutePath }.getOrNull()
    return if (internal != null && (path == internal || path.startsWith("$internal/"))) {
        Lang.tr("Pamięć wewnętrzna", "Internal storage") + path.removePrefix(internal)
    } else {
        path
    }
}
