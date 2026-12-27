package com.nearserver.app.ui.dashboard

import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nearserver.app.NearServerApp
import com.nearserver.app.core.model.ClientInfo
import com.nearserver.app.core.model.ServerState
import com.nearserver.app.core.util.AppLanguage
import com.nearserver.app.core.util.Formatting
import com.nearserver.app.core.util.Lang
import com.nearserver.app.core.util.QrGenerator
import com.nearserver.app.server.StreamingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val PinOnGreen = Color(0xFF2E7D32)
private val PinOffRed = Color(0xFFC62828)

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel = viewModel(),
    onOpenFiles: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentLang by Lang.current.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showPinDialog by remember { mutableStateOf(false) }
    var showClients by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("NearServer", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    Lang.tr("Lokalny serwer multimedialny", "Local media server"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { showLanguageDialog = true }) {
                Icon(
                    Icons.Rounded.Language,
                    contentDescription = Lang.tr("Język", "Language"),
                )
            }
        }

        StatusCard(state = state, onToggle = viewModel::toggleServer)

        when {
            state.isRunning && !state.isOnLan -> NoWifiCard()
            state.isRunning && state.baseUrl != null -> ConnectionCard(baseUrl = state.baseUrl!!)
            else -> HintCard()
        }

        StatsRow(
            state = state,
            onClientsClick = { showClients = true },
            onSharedClick = onOpenFiles,
            onPinClick = {
                if (state.authEnabled) viewModel.applyPin(null) else showPinDialog = true
            },
        )

        Text(
            Lang.tr(
                "Kafelek PIN włącza i wyłącza ochronę. Przy włączonym PIN-ie klient musi podać nick; bez PIN-u nick jest opcjonalny. Dotknij kafelka Klienci, aby zobaczyć listę połączonych urządzeń.",
                "The PIN tile toggles protection. When PIN is enabled, clients must enter a nickname; without PIN it is optional. Tap Clients to view connected devices.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (showPinDialog) {
        PinDialog(
            onConfirm = { pin -> viewModel.applyPin(pin); showPinDialog = false },
            onDismiss = { showPinDialog = false },
        )
    }
    if (showClients) {
        ClientsDialog(
            pending = state.pendingClients,
            active = state.clients,
            blocked = state.blockedClients,
            requireApproval = state.requireApproval,
            onRequireApprovalChange = viewModel::setRequireApproval,
            onApprove = viewModel::approveClient,
            onDeny = viewModel::denyClient,
            onBlock = viewModel::blockClient,
            onUnblock = viewModel::unblockClient,
            onDismiss = { showClients = false },
        )
    }
    if (showLanguageDialog) {
        LanguageDialog(
            selected = currentLang,
            onSelect = { chosen ->
                showLanguageDialog = false
                if (chosen != currentLang) {
                    Lang.setLanguage(context, chosen)
                    NearServerApp.createChannels(context)
                    StreamingService.refreshNotificationIfRunning(context)
                    (context as? Activity)?.recreate()
                }
            },
            onDismiss = { showLanguageDialog = false },
        )
    }
}

@Composable
private fun LanguageDialog(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.tr("Język aplikacji", "App language")) },
        text = {
            Column {
                AppLanguage.entries.forEach { lang ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(lang) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = lang == selected,
                            onClick = { onSelect(lang) },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(lang.nativeName, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.tr("Zamknij", "Close")) }
        },
    )
}

@Composable
private fun StatusCard(state: ServerState, onToggle: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (state.isRunning) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
        ),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(12.dp).clip(CircleShape)
                        .background(if (state.isRunning) Color(0xFF2EE6B6) else MaterialTheme.colorScheme.outline),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (state.isRunning) Lang.tr("Serwer działa", "Server running")
                    else Lang.tr("Serwer zatrzymany", "Server stopped"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            state.lastError?.let {
                Spacer(Modifier.height(8.dp))
                Text(
                    Lang.tr("Błąd: $it", "Error: $it"),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = if (state.isRunning) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Icon(if (state.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.isRunning) Lang.tr("Zatrzymaj serwer", "Stop server")
                    else Lang.tr("Uruchom serwer", "Start server"),
                )
            }
        }
    }
}

@Composable
private fun ConnectionCard(baseUrl: String) {
    val clipboard = LocalClipboardManager.current
    val qr by produceState<ImageBitmap?>(initialValue = null, baseUrl) {
        value = withContext(Dispatchers.Default) { QrGenerator.encode(baseUrl, 600)?.asImageBitmap() }
    }

    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                Lang.tr("Szybkie połączenie", "Quick connect"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                Lang.tr(
                    "Zeskanuj kod QR innym telefonem lub otwórz adres w przeglądarce — bez instalacji aplikacji.",
                    "Scan the QR code with another phone or open the address in a browser — no app required.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp),
            )

            qr?.let {
                Box(
                    Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp),
                ) {
                    Image(
                        bitmap = it,
                        contentDescription = Lang.tr("Kod QR serwera", "Server QR code"),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    baseUrl,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                )
                IconButton(onClick = { clipboard.setText(AnnotatedString(baseUrl)) }) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = Lang.tr("Kopiuj adres", "Copy address"),
                    )
                }
            }
        }
    }
}

@Composable
private fun NoWifiCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    Lang.tr("Brak połączenia Wi-Fi", "No Wi-Fi connection"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    Lang.tr(
                        "Serwer działa, ale telefon nie jest w sieci LAN (prawdopodobnie dane mobilne). Połącz telefon z tą samą siecią Wi-Fi co pozostałe urządzenia.",
                        "The server is running, but the phone is not on a LAN (probably mobile data). Connect it to the same Wi-Fi network as your other devices.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun HintCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Text(
            Lang.tr(
                "Uruchom serwer, aby uzyskać adres i kod QR do połączenia innych urządzeń w tej samej sieci Wi-Fi.",
                "Start the server to get an address and QR code for connecting other devices on the same Wi-Fi network.",
            ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(20.dp),
        )
    }
}

@Composable
private fun StatsRow(
    state: ServerState,
    onClientsClick: () -> Unit,
    onSharedClick: () -> Unit,
    onPinClick: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ClientsChip(
            modifier = Modifier.weight(1f),
            count = state.connectedClients,
            requireApproval = state.requireApproval,
            hasPending = state.pendingClients.isNotEmpty(),
            onClick = onClientsClick,
        )
        StatChip(
            modifier = Modifier.weight(1f),
            icon = Icons.Rounded.Folder,
            value = state.sharedItemCount.toString(),
            label = Lang.tr("Udostępnione", "Shared"),
            onClick = onSharedClick,
        )
        StatChip(
            modifier = Modifier.weight(1f),
            icon = Icons.Rounded.Lock,
            value = if (state.authEnabled) "ON" else "OFF",
            label = "PIN",
            onClick = onPinClick,
            container = if (state.authEnabled) PinOnGreen else PinOffRed,
            content = Color.White,
        )
    }
}

@Composable
private fun StatChip(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    value: String,
    label: String,
    onClick: (() -> Unit)? = null,
    container: Color? = null,
    content: Color? = null,
) {
    val clickMod = if (onClick != null) Modifier.clickable { onClick() } else Modifier
    Card(
        modifier = modifier.then(clickMod),
        shape = RoundedCornerShape(20.dp),
        colors = if (container != null) {
            CardDefaults.cardColors(containerColor = container, contentColor = content ?: Color.White)
        } else {
            CardDefaults.cardColors()
        },
    ) {
        Column(
            Modifier.padding(vertical = 16.dp, horizontal = 12.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, tint = content ?: MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = content ?: MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ClientsChip(
    modifier: Modifier = Modifier,
    count: Int,
    requireApproval: Boolean,
    hasPending: Boolean,
    onClick: () -> Unit,
) {
    Box(modifier) {
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onClick() },
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(
                Modifier.padding(vertical = 16.dp, horizontal = 12.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.People, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    if (requireApproval) {
                        Spacer(Modifier.width(3.dp))
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = Lang.tr("Wymaga zatwierdzenia", "Requires approval"),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(count.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    Lang.tr("Klienci", "Clients"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (hasPending) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(12.dp)
                    .clip(CircleShape).background(Color(0xFFE53935)),
            )
        }
    }
}

@Composable
private fun PinDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.tr("Ustaw PIN", "Set PIN")) },
        text = {
            Column {
                Text(
                    Lang.tr(
                        "Po włączeniu ochrony każdy klient poda nick i PIN, aby uzyskać dostęp.",
                        "When protection is enabled, every client must enter a nickname and PIN to connect.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text("PIN") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (pin.isNotBlank()) onConfirm(pin) }) {
                Text(Lang.tr("Włącz", "Enable"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.tr("Anuluj", "Cancel")) }
        },
    )
}

@Composable
private fun ClientsDialog(
    pending: List<ClientInfo>,
    active: List<ClientInfo>,
    blocked: List<String>,
    requireApproval: Boolean,
    onRequireApprovalChange: (Boolean) -> Unit,
    onApprove: (String) -> Unit,
    onDeny: (String) -> Unit,
    onBlock: (String) -> Unit,
    onUnblock: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.tr("Klienci", "Clients")) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Lang.tr("Wymaga zatwierdzenia", "Require approval"), fontWeight = FontWeight.Medium)
                        Text(
                            Lang.tr(
                                "Każdy klient musi zostać zaakceptowany w aplikacji.",
                                "Every client must be approved in the app.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = requireApproval, onCheckedChange = onRequireApprovalChange)
                }

                if (pending.isNotEmpty()) {
                    SectionLabel(Lang.tr("Oczekujący (${pending.size})", "Pending (${pending.size})"))
                    pending.forEach { c ->
                        Column {
                            Text(c.nick, fontWeight = FontWeight.SemiBold)
                            Text(c.host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { onApprove(c.token) }) { Text(Lang.tr("Zatwierdź", "Approve")) }
                                TextButton(onClick = { onDeny(c.token) }) { Text(Lang.tr("Odrzuć", "Deny")) }
                                TextButton(onClick = { onBlock(c.host) }) { Text(Lang.tr("Zablokuj", "Block")) }
                            }
                        }
                    }
                }

                SectionLabel(Lang.tr("Połączeni (${active.size})", "Connected (${active.size})"))
                if (active.isEmpty()) {
                    Text(
                        Lang.tr("Brak połączonych klientów.", "No connected clients."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    active.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.nick, fontWeight = FontWeight.SemiBold)
                                Text(
                                    Lang.tr(
                                        "${c.host} • aktywny ${Formatting.clock(c.lastSeenEpoch)}",
                                        "${c.host} • active ${Formatting.clock(c.lastSeenEpoch)}",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { onBlock(c.host) }) { Text(Lang.tr("Zablokuj", "Block")) }
                        }
                    }
                }

                if (blocked.isNotEmpty()) {
                    SectionLabel(Lang.tr("Zablokowane (${blocked.size})", "Blocked (${blocked.size})"))
                    blocked.forEach { host ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(host, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { onUnblock(host) }) { Text(Lang.tr("Odblokuj", "Unblock")) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(Lang.tr("Zamknij", "Close")) } },
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
}
