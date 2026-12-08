package kr.hulbo.deskterm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kr.hulbo.deskterm.data.HostProfile
import kr.hulbo.deskterm.data.KeyEntry
import kr.hulbo.deskterm.ssh.SshSession

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostsScreen(
    hosts: List<HostProfile>,
    keys: List<KeyEntry>,
    sessions: List<SshSession>,
    revision: Int,
    onQuickConnect: (String) -> Boolean,
    onConnect: (HostProfile, Boolean) -> Unit,
    onEdit: (String?) -> Unit,
    onDuplicate: (HostProfile) -> Unit,
    onDelete: (HostProfile) -> Unit,
    onOpenSession: (SshSession) -> Unit,
    onCloseSession: (SshSession) -> Unit,
    onKeys: () -> Unit,
    onSettings: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf<HostProfile?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("DeskTerm") },
                actions = {
                    TextButton(onClick = onKeys) {
                        Icon(Icons.Default.Lock, null)
                        Spacer(Modifier.width(6.dp))
                        Text("SSH 키")
                    }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "설정") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onEdit(null) },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("호스트 추가") },
            )
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 320.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { QuickConnectCard(onQuickConnect) }

            if (sessions.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("열린 세션 (${sessions.size})") }
                items(sessions, key = { "s${it.id}" }) { s -> SessionCard(s, revision, onOpenSession, onCloseSession) }
            }

            item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("저장된 호스트") }
            if (hosts.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "저장된 호스트가 없습니다. 오른쪽 아래 '호스트 추가'로 서버를 등록하거나, 위의 빠른 접속을 쓰세요.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            items(hosts, key = { it.id }) { h ->
                HostCard(h, keys, onConnect, onEdit, onDuplicate) { confirmDelete = h }
            }
        }
    }

    confirmDelete?.let { h ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("호스트 삭제") },
            text = { Text("'${h.displayName}' 을(를) 삭제할까요?") },
            confirmButton = { TextButton(onClick = { onDelete(h); confirmDelete = null }) { Text("삭제") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("취소") } },
        )
    }
}

@Composable
private fun QuickConnectCard(onQuickConnect: (String) -> Boolean) {
    var text by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val go = {
        if (onQuickConnect(text)) text = "" else error = true
    }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("빠른 접속", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = false },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("user@host:port") },
                    isError = error,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                        autoCorrectEnabled = false,
                    ),
                    keyboardActions = KeyboardActions(onGo = { go() }),
                )
                Spacer(Modifier.width(12.dp))
                Button(onClick = { go() }) { Text("접속") }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (error) "형식을 확인하세요 — 예: user@192.168.0.10, user@host:2222, ssh -p 2222 user@host"
                else "PuTTY 처럼 주소만 넣고 접속합니다. 사용자명을 빼면 접속 후 터미널에서 묻습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 세션 상태·제목은 Compose 상태가 아니므로 [revision] 이 바뀔 때마다 다시 읽는다.
 * (쓰지 않는 매개변수는 Compose 가 비교하지 않으므로 반드시 remember 키로 써야 한다.)
 */
@Composable
private fun SessionCard(s: SshSession, revision: Int, onOpen: (SshSession) -> Unit, onClose: (SshSession) -> Unit) {
    val state = remember(s, revision) { s.state }
    val title = remember(s, revision) { s.title }
    val (color, label) = when (state) {
        SshSession.State.CONNECTED -> Color(0xFF8AE234) to "연결됨"
        SshSession.State.CONNECTING -> Color(0xFFFCE94F) to "연결 중…"
        SshSession.State.DISCONNECTED -> Color(0xFFEF2929) to "끊김 — 열어서 Enter 로 재연결"
    }
    Card(
        onClick = { onOpen(s) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(color, CircleShape))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (title != s.profile.displayName) "${s.profile.displayName} · $label" else label,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { onClose(s) }) { Icon(Icons.Default.Close, "세션 닫기") }
        }
    }
}

@Composable
private fun HostCard(
    h: HostProfile,
    keys: List<KeyEntry>,
    onConnect: (HostProfile, Boolean) -> Unit,
    onEdit: (String?) -> Unit,
    onDuplicate: (HostProfile) -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(
        onClick = { onConnect(h, false) },
        modifier = Modifier
            .fillMaxWidth()
            // 덱스에서 마우스 오른쪽 클릭 = 메뉴
            .pointerInput(h.id) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) {
                            menu = true
                            e.changes.forEach { it.consume() }
                        }
                    }
                }
            },
    ) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(h.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (h.name.isNotBlank()) {
                    Text(h.address, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                val key = keys.firstOrNull { it.id == h.keyId }
                val details = listOfNotNull(
                    key?.let { "키: ${it.name}" },
                    if (h.encryptedPassword != null) "비밀번호 저장됨" else null,
                    if (h.charset != "UTF-8") h.charset else null,
                    if (h.portForwards.isNotBlank()) "터널" else null,
                )
                if (details.isNotEmpty()) {
                    Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "메뉴") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("연결") }, onClick = { menu = false; onConnect(h, false) })
                    DropdownMenuItem(text = { Text("새 창에서 연결") }, onClick = { menu = false; onConnect(h, true) })
                    DropdownMenuItem(text = { Text("편집") }, onClick = { menu = false; onEdit(h.id) })
                    DropdownMenuItem(text = { Text("복제") }, onClick = { menu = false; onDuplicate(h) })
                    DropdownMenuItem(text = { Text("삭제") }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}
