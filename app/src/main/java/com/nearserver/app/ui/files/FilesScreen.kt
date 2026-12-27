package com.nearserver.app.ui.files

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MoveToInbox
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.nearserver.app.core.files.FileRepository
import com.nearserver.app.core.model.FileModel
import com.nearserver.app.core.model.MediaCategory
import com.nearserver.app.core.util.Formatting
import com.nearserver.app.core.util.Lang
import com.nearserver.app.core.util.StoragePermission
import com.nearserver.app.server.ServerManager
import com.nearserver.app.server.UploadSettings
import java.io.File

@Composable
fun FilesScreen(
    onOpenUploadSettings: () -> Unit = {},
    viewModel: FilesViewModel = viewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val upload by ServerManager.uploadSettings.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshPermission() }

    val legacyPermLauncher = rememberLauncherForActivityResult(RequestPermission()) {
        viewModel.refreshPermission()
    }
    val settingsLauncher = rememberLauncherForActivityResult(StartActivityForResult()) {
        viewModel.refreshPermission()
    }

    if (!ui.hasPermission) {
        PermissionCard(onGrant = {
            if (StoragePermission.usesSettingsScreen) {
                settingsLauncher.launch(StoragePermission.allFilesAccessIntent(context))
            } else {
                legacyPermLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        })
        return
    }

    var sheetFile by remember { mutableStateOf<FileModel?>(null) }

    val title = when {
        ui.showingShared -> Lang.tr("Udostępnione", "Shared")
        ui.currentCategory != null -> categoryTitle(ui.currentCategory!!)
        ui.currentPath != null -> ui.roots.firstOrNull { it.path == ui.currentPath }?.let(FileRepository::displayName)
            ?: File(ui.currentPath!!).name
        else -> Lang.tr("Pliki", "Files")
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(
            title = title,
            subtitle = ui.currentPath,
            inList = ui.inList,
            onUp = viewModel::goUp,
            showShareAll = ui.inList && ui.entries.any { !it.isDirectory },
            allShared = viewModel.allFilesSharedHere(),
            onToggleShareAll = viewModel::toggleShareAllHere,
        )

        if (!ui.inList) {
            RootsAndShortcuts(
                upload = upload,
                onToggleUpload = ServerManager::setUploadEnabled,
                onUploadSettings = onOpenUploadSettings,
                roots = ui.roots,
                sharedCount = ui.sharedPaths.size,
                onShared = viewModel::openShared,
                onCategory = viewModel::openCategory,
                onOpenRoot = { viewModel.openRoot(it) },
            )
        } else {
            SearchSortBar(
                query = ui.query,
                sort = ui.sort,
                ascending = ui.sortAscending,
                onQuery = viewModel::setQuery,
                onSort = viewModel::setSort,
            )
            if (ui.loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(ui.visibleEntries, key = { it.path }) { entry ->
                        FileRow(
                            model = entry,
                            isShared = entry.path in ui.sharedPaths,
                            onClick = { if (entry.isDirectory) viewModel.open(entry) else sheetFile = entry },
                            onToggleShare = { viewModel.toggleShare(entry) },
                        )
                    }
                }
            }
        }
    }

    sheetFile?.let { file ->
        FileSheet(
            file = file,
            isShared = file.path in ui.sharedPaths,
            link = viewModel.linkFor(file),
            serverRunning = ui.serverRunning,
            onToggleShare = { viewModel.toggleShare(file) },
            onDismiss = { sheetFile = null },
        )
    }
}

@Composable
private fun TopBar(
    title: String,
    subtitle: String?,
    inList: Boolean,
    onUp: () -> Unit,
    showShareAll: Boolean,
    allShared: Boolean,
    onToggleShareAll: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (inList) {
            IconButton(onClick = onUp) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = Lang.tr("W górę", "Up"))
            }
        } else {
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showShareAll) {
            IconButton(onClick = onToggleShareAll) {
                Icon(
                    if (allShared) Icons.Rounded.PlaylistRemove else Icons.Rounded.PlaylistAdd,
                    contentDescription = if (allShared) {
                        Lang.tr("Cofnij udostępnienie wszystkich", "Unshare all")
                    } else {
                        Lang.tr("Udostępnij wszystkie z folderu", "Share all in folder")
                    },
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun RootsAndShortcuts(
    upload: UploadSettings,
    onToggleUpload: (Boolean) -> Unit,
    onUploadSettings: () -> Unit,
    roots: List<com.nearserver.app.core.files.StorageRoot>,
    sharedCount: Int,
    onShared: () -> Unit,
    onCategory: (MediaCategory) -> Unit,
    onOpenRoot: (String) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ReceiveCard(upload = upload, onToggle = onToggleUpload, onSettings = onUploadSettings)
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp).clickable { onShared() },
                shape = RoundedCornerShape(16.dp),
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Share, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            Lang.tr("Udostępnione", "Shared"),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            Lang.tr(
                                "Liczba plików do udostępniania klientom: $sharedCount",
                                "Files shared with clients: $sharedCount",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(16.dp)) {
                Text(
                    Lang.tr("Kategorie", "Categories"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CategoryCard(Modifier.weight(1f), Icons.Rounded.Image, Lang.tr("Zdjęcia", "Photos")) { onCategory(MediaCategory.IMAGE) }
                    CategoryCard(Modifier.weight(1f), Icons.Rounded.Movie, Lang.tr("Filmy", "Videos")) { onCategory(MediaCategory.VIDEO) }
                    CategoryCard(Modifier.weight(1f), Icons.Rounded.MusicNote, Lang.tr("Dźwięki", "Audio")) { onCategory(MediaCategory.AUDIO) }
                    CategoryCard(Modifier.weight(1f), Icons.Rounded.Description, Lang.tr("Dokumenty", "Docs")) { onCategory(MediaCategory.DOCUMENT) }
                }
            }
        }
        item {
            Text(
                Lang.tr("Pamięć telefonu", "Device storage"),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
            )
        }
        items(roots, key = { it.path }) { root ->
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
                modifier = Modifier.clickable { onOpenRoot(root.path) },
            )
        }
    }
}

/** "Przyjmuj pliki" — switch, plus ⋮ to the receive settings once it is on. */
@Composable
private fun ReceiveCard(
    upload: UploadSettings,
    onToggle: (Boolean) -> Unit,
    onSettings: () -> Unit,
) {
    val on = upload.enabled
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp)
            .clickable { if (on) onSettings() else onToggle(true) },
        shape = RoundedCornerShape(16.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = if (on) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Row(
            Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = if (on) MaterialTheme.colorScheme.onSecondaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant
            Icon(Icons.Rounded.MoveToInbox, contentDescription = null, tint = ink)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(Lang.tr("Przyjmuj pliki", "Receive files"), fontWeight = FontWeight.SemiBold, color = ink)
                Text(
                    if (on) {
                        buildString {
                            append(Lang.tr("Do: ", "To: ")).append(displayUploadPath(upload.folder))
                            if (upload.limitEnabled) {
                                append(Lang.tr(" • limit ", " • limit "))
                                    .append(upload.limitLabel)
                                    .append(Lang.tr(" / os.", " / person"))
                            }
                        }
                    } else {
                        Lang.tr(
                            "Pozwól klientom wysyłać pliki na ten telefon",
                            "Allow clients to send files to this phone",
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (on) {
                IconButton(onClick = onSettings) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = Lang.tr("Ustawienia odbierania plików", "File receiving settings"),
                        tint = ink,
                    )
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
            Switch(checked = on, onCheckedChange = onToggle)
            Spacer(Modifier.width(8.dp))
        }
    }
}

@Composable
private fun CategoryCard(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Card(modifier = modifier.clickable { onClick() }, shape = RoundedCornerShape(16.dp)) {
        Column(
            Modifier.padding(vertical = 14.dp, horizontal = 4.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
private fun SearchSortBar(
    query: String,
    sort: SortMode,
    ascending: Boolean,
    onQuery: (String) -> Unit,
    onSort: (SortMode) -> Unit,
) {
    Column(Modifier.padding(horizontal = 12.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            placeholder = { Text(Lang.tr("Szukaj po nazwie", "Search by name")) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = Lang.tr("Wyczyść", "Clear"))
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SortChip(Lang.tr("Nazwa", "Name"), SortMode.NAME, sort, ascending, onSort)
            SortChip(Lang.tr("Data", "Date"), SortMode.DATE, sort, ascending, onSort)
            SortChip(Lang.tr("Rozmiar", "Size"), SortMode.SIZE, sort, ascending, onSort)
        }
    }
}

@Composable
private fun SortChip(
    label: String,
    mode: SortMode,
    current: SortMode,
    ascending: Boolean,
    onSort: (SortMode) -> Unit,
) {
    val selected = mode == current
    val arrow = if (selected) (if (ascending) " ↑" else " ↓") else ""
    FilterChip(
        selected = selected,
        onClick = { onSort(mode) },
        label = { Text(label + arrow) },
    )
}

@Composable
private fun FileRow(
    model: FileModel,
    isShared: Boolean,
    onClick: () -> Unit,
    onToggleShare: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(model.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                if (model.isDirectory) Lang.tr("Folder", "Folder") else Formatting.size(model.sizeBytes),
                style = MaterialTheme.typography.bodySmall,
            )
        },
        leadingContent = { LeadingThumb(model) },
        trailingContent = if (model.isDirectory) null else {
            {
                IconButton(onClick = onToggleShare) {
                    Icon(
                        if (isShared) Icons.Rounded.CheckCircle else Icons.Rounded.Share,
                        contentDescription = if (isShared) Lang.tr("Udostępnione", "Shared") else Lang.tr("Udostępnij", "Share"),
                        tint = if (isShared) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileSheet(
    file: FileModel,
    isShared: Boolean,
    link: String?,
    serverRunning: Boolean,
    onToggleShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    val clipboard = LocalClipboardManagerSafe()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (file.hasThumbnail) {
                    AsyncImage(
                        model = File(file.path),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    Icon(iconFor(file), contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(file.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${categoryTitle(file.category)} • ${Formatting.size(file.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Button(onClick = onToggleShare, modifier = Modifier.fillMaxWidth()) {
                Icon(if (isShared) Icons.Rounded.CheckCircle else Icons.Rounded.Share, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (isShared) Lang.tr("Zatrzymaj udostępnianie", "Stop sharing")
                    else Lang.tr("Udostępnij na serwer", "Share on server"),
                )
            }

            if (isShared) {
                if (link != null) {
                    Text(Lang.tr("Link do udostępnienia:", "Share link:"), style = MaterialTheme.typography.labelMedium)
                    Card {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                link,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { clipboard(link) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = Lang.tr("Kopiuj link", "Copy link"))
                            }
                        }
                    }
                } else {
                    Text(
                        text = if (!serverRunning) {
                            Lang.tr(
                                "Plik jest udostępniony. Uruchom serwer na zakładce Serwer, aby link był aktywny.",
                                "This file is shared. Start the server on the Server tab to activate the link.",
                            )
                        } else {
                            Lang.tr(
                                "Serwer działa, ale brak adresu LAN. Połącz telefon z Wi-Fi, aby uzyskać link.",
                                "The server is running, but there is no LAN address. Connect to Wi-Fi to get a link.",
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionCard(onGrant: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            Lang.tr("Dostęp do plików", "File access"),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            Lang.tr(
                "Aby przeglądać i udostępniać pliki z pamięci urządzenia, aplikacja potrzebuje uprawnienia dostępu do plików.",
                "To browse and share files from device storage, the app needs file access permission.",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        Button(onClick = onGrant) { Text(Lang.tr("Przyznaj dostęp", "Grant access")) }
    }
}

private fun categoryTitle(category: MediaCategory): String = when (category) {
    MediaCategory.IMAGE -> Lang.tr("Zdjęcia", "Photos")
    MediaCategory.VIDEO -> Lang.tr("Filmy", "Videos")
    MediaCategory.AUDIO -> Lang.tr("Dźwięki", "Audio")
    MediaCategory.DOCUMENT -> Lang.tr("Dokumenty", "Documents")
    MediaCategory.ARCHIVE -> Lang.tr("Archiwa", "Archives")
    MediaCategory.APK -> "APK"
    MediaCategory.OTHER -> Lang.tr("Pliki", "Files")
}

private val FileModel.hasThumbnail: Boolean
    get() = !isDirectory && (category == MediaCategory.VIDEO || category == MediaCategory.IMAGE)

@Composable
private fun LeadingThumb(model: FileModel) {
    if (model.hasThumbnail) {
        AsyncImage(
            model = File(model.path),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
        )
    } else {
        Icon(
            iconFor(model),
            contentDescription = null,
            tint = if (model.isDirectory) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun iconFor(model: FileModel): ImageVector = when {
    model.isDirectory -> Icons.Rounded.Folder
    else -> when (model.category) {
        MediaCategory.VIDEO -> Icons.Rounded.Movie
        MediaCategory.AUDIO -> Icons.Rounded.MusicNote
        MediaCategory.IMAGE -> Icons.Rounded.Image
        MediaCategory.DOCUMENT -> Icons.Rounded.Description
        MediaCategory.ARCHIVE -> Icons.Rounded.FolderZip
        MediaCategory.APK -> Icons.Rounded.Android
        MediaCategory.OTHER -> Icons.Rounded.InsertDriveFile
    }
}

@Composable
private fun LocalClipboardManagerSafe(): (String) -> Unit {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    return { text -> clipboard.setText(AnnotatedString(text)) }
}
