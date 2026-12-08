package kr.hulbo.deskterm.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.hulbo.deskterm.App
import kr.hulbo.deskterm.data.KeyEntry
import kr.hulbo.deskterm.data.KeyTools
import java.text.DateFormat
import java.util.Date

private class KeyKind(val label: String, val type: String, val bits: Int)

private val KEY_KINDS = listOf(
    KeyKind("Ed25519 (권장)", KeyTools.TYPE_ED25519, 256),
    KeyKind("RSA 3072", KeyTools.TYPE_RSA, 3072),
    KeyKind("RSA 4096", KeyTools.TYPE_RSA, 4096),
    KeyKind("ECDSA P-256", KeyTools.TYPE_ECDSA, 256),
)

/** 가져오는 중인 개인키(암호가 필요하면 다시 묻는다). */
private class PendingImport(val content: ByteArray, val suggestedName: String)

/** SSH 키 관리: 만들기 · 파일/붙여넣기로 가져오기(OpenSSH, PEM, PuTTY .ppk) · 공개키 복사/공유. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun KeysScreen(keys: List<KeyEntry>, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var showGenerate by remember { mutableStateOf(false) }
    var showPaste by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PendingImport?>(null) }
    var renaming by remember { mutableStateOf<KeyEntry?>(null) }
    var deleting by remember { mutableStateOf<KeyEntry?>(null) }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val r = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = ctx.contentResolver.openInputStream(uri)!!.use { s ->
                            val b = s.readBytes()
                            require(b.size <= 64 * 1024) { "파일이 너무 큽니다(개인키 파일이 맞는지 확인하세요)." }
                            b
                        }
                        PendingImport(bytes, displayName(ctx, uri)?.substringBeforeLast('.')?.ifBlank { null } ?: "가져온 키")
                    }
                }
                r.onSuccess { pending = it }
                    .onFailure { toast(ctx, "파일을 읽지 못했습니다: ${it.message}") }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SSH 키") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") } },
            )
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(360.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "공개키 인증을 쓰면 비밀번호 없이 접속할 수 있습니다. 키를 만든 뒤 '서버 등록 명령 복사' 를 눌러 " +
                            "비밀번호로 접속한 터미널에 붙여넣으면 서버의 ~/.ssh/authorized_keys 에 등록됩니다. " +
                            "그다음 호스트 편집에서 키를 고르세요.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { showGenerate = true }, enabled = busy == null) { Text("새 키 만들기") }
                        OutlinedButton(onClick = { openFile.launch(arrayOf("*/*")) }, enabled = busy == null) { Text("파일에서 가져오기") }
                        OutlinedButton(onClick = { showPaste = true }, enabled = busy == null) { Text("붙여넣어 가져오기") }
                    }
                    busy?.let {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(it)
                        }
                    }
                }
            }
            if (keys.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("등록된 키가 없습니다.", modifier = Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(keys, key = { it.id }) { k ->
                KeyCard(
                    k,
                    onCopy = { copy(ctx, "공개키", k.publicKey); toast(ctx, "공개키를 복사했습니다.") },
                    onCopyCommand = {
                        copy(ctx, "authorized_keys 등록", authorizeCommand(k.publicKey))
                        toast(ctx, "서버 등록 명령을 복사했습니다. 터미널에 붙여넣으세요.")
                    },
                    onShare = {
                        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_SUBJECT, "${k.name}.pub")
                            .putExtra(Intent.EXTRA_TEXT, k.publicKey)
                        ctx.startActivity(Intent.createChooser(i, "공개키 공유"))
                    },
                    onRename = { renaming = k },
                    onDelete = { deleting = k },
                )
            }
        }
    }

    if (showGenerate) {
        GenerateDialog(
            onDismiss = { showGenerate = false },
            onGenerate = { name, kind ->
                showGenerate = false
                busy = "키를 만드는 중… (RSA 는 몇 초 걸릴 수 있습니다)"
                scope.launch {
                    val r = withContext(Dispatchers.Default) { runCatching { App.keys.generate(name, kind.type, kind.bits) } }
                    busy = null
                    r.onSuccess { toast(ctx, "'${it.name}' 키를 만들었습니다.") }
                        .onFailure { toast(ctx, "키를 만들지 못했습니다: ${it.message}") }
                }
            },
        )
    }

    if (showPaste) {
        PasteKeyDialog(
            onDismiss = { showPaste = false },
            onNext = { text ->
                showPaste = false
                pending = PendingImport(text.trim().toByteArray(Charsets.UTF_8), "붙여넣은 키")
            },
        )
    }

    pending?.let { p ->
        ImportDialog(
            p,
            onDismiss = { pending = null },
            onDone = { pending = null },
        )
    }

    renaming?.let { k ->
        var name by remember(k.id) { mutableStateOf(k.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("이름 변경") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("이름") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = { App.keys.rename(k.id, name.trim().ifEmpty { k.name }); renaming = null }) { Text("변경") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("취소") } },
        )
    }

    deleting?.let { k ->
        val users = App.hosts.hosts.value.filter { it.keyId == k.id }
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("키 삭제") },
            text = {
                Text(
                    "'${k.name}' 키를 삭제할까요? 되돌릴 수 없습니다." +
                        if (users.isNotEmpty()) "\n\n이 키를 쓰는 호스트 ${users.size}개는 비밀번호 인증으로 바뀝니다." else "",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    App.hosts.detachKey(k.id)
                    App.keys.delete(k.id)
                    deleting = null
                }) { Text("삭제", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("취소") } },
        )
    }
}

@Composable
private fun KeyCard(
    k: KeyEntry,
    onCopy: () -> Unit,
    onCopyCommand: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(k.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(k.type)
                    if (k.encrypted) append(" · 암호로 보호됨")
                    if (k.encryptedPassphrase != null) append(" (암호 기억)")
                    append(" · ").append(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(k.created)))
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SelectionContainer {
                Text(k.fingerprint, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onCopyCommand) { Text("서버 등록 명령 복사") }
                TextButton(onClick = onCopy) { Text("공개키 복사") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onShare) { Text("공유") }
                TextButton(onClick = onRename) { Text("이름 변경") }
                TextButton(onClick = onDelete) { Text("삭제", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun GenerateDialog(onDismiss: () -> Unit, onGenerate: (String, KeyKind) -> Unit) {
    var name by remember { mutableStateOf("deskterm-" + android.os.Build.MODEL.replace(' ', '-').lowercase()) }
    var kind by remember { mutableStateOf(KEY_KINDS[0]) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("새 키 만들기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("이름 (공개키 주석)") }, modifier = Modifier.fillMaxWidth())
                Dropdown("종류", KEY_KINDS, kind, { it.label }, { kind = it }, Modifier.fillMaxWidth())
                Text(
                    "Ed25519 는 짧고 빠르며 최신 서버에서 모두 지원합니다. 아주 오래된 서버라면 RSA 를 고르세요.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onGenerate(name.trim().ifEmpty { "deskterm" }, kind) }) { Text("만들기") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

@Composable
private fun PasteKeyDialog(onDismiss: () -> Unit, onNext: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("개인키 붙여넣기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "-----BEGIN ... PRIVATE KEY----- 로 시작하는 OpenSSH/PEM 키나 PuTTY .ppk 내용 전체를 붙여넣으세요.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    text, { text = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 320.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onNext(text) }, enabled = text.isNotBlank()) { Text("다음") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

/** 이름을 정하고, 키가 암호로 잠겨 있으면 암호를 받아 가져온다. */
@Composable
private fun ImportDialog(p: PendingImport, onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(p) { mutableStateOf(p.suggestedName) }
    var needPass by remember(p) { mutableStateOf(false) }
    var pass by remember(p) { mutableStateOf("") }
    var keepPass by remember(p) { mutableStateOf(true) }
    var error by remember(p) { mutableStateOf<String?>(null) }
    var working by remember(p) { mutableStateOf(false) }

    fun run() {
        working = true
        error = null
        scope.launch {
            val r = withContext(Dispatchers.Default) {
                App.keys.import(name.trim().ifEmpty { p.suggestedName }, p.content, pass.ifEmpty { null }, keepPass)
            }
            working = false
            when (r) {
                is KeyTools.ParseResult.Ok -> { toast(ctx, "키를 가져왔습니다."); onDone() }
                KeyTools.ParseResult.NeedPassphrase -> { needPass = true; error = "이 키는 암호로 보호되어 있습니다. 암호를 입력하세요." }
                KeyTools.ParseResult.WrongPassphrase -> { needPass = true; error = "암호가 틀렸습니다." }
                is KeyTools.ParseResult.Error -> error = r.message
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text("키 가져오기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("이름") }, modifier = Modifier.fillMaxWidth())
                if (needPass) {
                    OutlinedTextField(
                        pass, { pass = it }, singleLine = true, label = { Text("키 암호 (passphrase)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(keepPass, { keepPass = it })
                        Text("암호 기억 (접속할 때 묻지 않음)", style = MaterialTheme.typography.bodySmall)
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (working) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        },
        confirmButton = { TextButton(onClick = { run() }, enabled = !working) { Text("가져오기") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !working) { Text("취소") } },
    )
}

/** 서버에 붙여넣으면 authorized_keys 에 공개키를 (중복 없이) 추가하는 한 줄 명령. */
internal fun authorizeCommand(publicKey: String): String {
    val k = publicKey.replace("'", "")
    return "mkdir -p ~/.ssh && chmod 700 ~/.ssh && touch ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys && " +
        "(grep -qxF '$k' ~/.ssh/authorized_keys || echo '$k' >> ~/.ssh/authorized_keys)"
}

private fun copy(ctx: Context, label: String, text: String) {
    ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun toast(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()

private fun displayName(ctx: Context, uri: Uri): String? = runCatching {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()
