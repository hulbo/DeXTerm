package kr.hulbo.deskterm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kr.hulbo.deskterm.data.HostProfile
import kr.hulbo.deskterm.data.KeyEntry
import kr.hulbo.deskterm.data.QuickConnect
import kr.hulbo.deskterm.data.SecretBox
import java.nio.charset.Charset

/** 한국 서버에서 자주 쓰는 문자셋. 기기에서 지원하지 않는 것은 목록에서 뺀다. */
private val CHARSETS = listOf("UTF-8", "EUC-KR", "x-windows-949", "ISO-8859-1", "Shift_JIS", "EUC-JP", "GB18030", "Big5")
    .filter { runCatching { Charset.isSupported(it) }.getOrDefault(false) }

private fun charsetLabel(c: String) = when (c) {
    "x-windows-949" -> "CP949 (확장 완성형)"
    "EUC-KR" -> "EUC-KR (완성형)"
    else -> c
}

private val TERM_TYPES = listOf("xterm-256color", "xterm", "screen-256color", "vt100", "linux")

/** 호스트 추가·편집 화면(PuTTY 의 Session/Connection 설정에 해당). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostEditScreen(
    original: HostProfile?,
    isNew: Boolean,
    keys: List<KeyEntry>,
    onSave: (HostProfile) -> Unit,
    onSaveAndConnect: (HostProfile) -> Unit,
    onBack: () -> Unit,
) {
    val base = original ?: HostProfile()
    var name by rememberSaveable { mutableStateOf(base.name) }
    var host by rememberSaveable { mutableStateOf(base.host) }
    var port by rememberSaveable { mutableStateOf(base.port.toString()) }
    var user by rememberSaveable { mutableStateOf(base.username) }
    var keyId by rememberSaveable { mutableStateOf(base.keyId?.takeIf { id -> keys.any { it.id == id } }) }
    var savePassword by rememberSaveable { mutableStateOf(base.encryptedPassword != null) }
    var password by rememberSaveable { mutableStateOf("") }
    var charset by rememberSaveable { mutableStateOf(base.charset) }
    var term by rememberSaveable { mutableStateOf(base.termType) }
    var keepAlive by rememberSaveable { mutableStateOf(base.keepAliveSec.toString()) }
    var startup by rememberSaveable { mutableStateOf(base.startupCommand) }
    var forwards by rememberSaveable { mutableStateOf(base.portForwards) }
    var compression by rememberSaveable { mutableStateOf(base.compression) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    val hadPassword = base.encryptedPassword != null

    fun build(): HostProfile? {
        var h = host.trim()
        var u = user.trim()
        var p = port.trim().toIntOrNull()
        // "user@host:port" 를 호스트 칸에 통째로 넣어도 알아듣는다.
        if (h.contains('@') || h.contains(' ') || (h.count { it == ':' } == 1 && !h.startsWith("["))) {
            QuickConnect.parse(h)?.let { t ->
                h = t.host
                if (t.user.isNotBlank()) u = t.user
                if (t.port != 22) p = t.port
            }
        }
        if (h.isEmpty()) { error = "호스트를 입력하세요."; return null }
        if (p == null || p !in 1..65535) { error = "포트는 1~65535 사이의 숫자여야 합니다."; return null }
        val ka = keepAlive.trim().ifEmpty { "0" }.toIntOrNull()
        if (ka == null || ka < 0) { error = "Keepalive 는 0 이상의 숫자(초)여야 합니다."; return null }
        val badForward = forwards.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
            .firstOrNull { !FORWARD_RE.matches(it) }
        if (badForward != null) { error = "포트 포워딩 형식이 잘못되었습니다: $badForward"; return null }

        val encPw = when {
            !savePassword -> null
            password.isNotEmpty() -> SecretBox.encryptString(password)
            else -> base.encryptedPassword
        }
        error = null
        return base.copy(
            name = name.trim(),
            host = h,
            port = p,
            username = u,
            keyId = keyId,
            encryptedPassword = encPw,
            charset = charset,
            termType = term.trim().ifEmpty { "xterm-256color" },
            keepAliveSec = ka,
            startupCommand = startup.trimEnd(),
            portForwards = forwards.trim(),
            compression = compression,
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "호스트 추가" else "호스트 편집") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("접속")
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("이름 (선택)") }, placeholder = { Text("예: 회사 개발서버") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host, onValueChange = { host = it; error = null },
                        label = { Text("호스트") }, placeholder = { Text("example.com 또는 192.168.0.10") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                        modifier = Modifier.weight(3f),
                    )
                    OutlinedTextField(
                        value = port, onValueChange = { v -> port = v.filter { it.isDigit() }.take(5); error = null },
                        label = { Text("포트") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = user, onValueChange = { user = it },
                    label = { Text("사용자명") }, placeholder = { Text("비워 두면 접속할 때 묻습니다 (login as:)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )

                SectionTitle("인증")
                Dropdown(
                    label = "SSH 키",
                    options = listOf<String?>(null) + keys.map { it.id },
                    selected = keyId,
                    labelOf = { id -> keys.firstOrNull { it.id == id }?.let { "${it.name} (${it.type})" } ?: "없음 (비밀번호 사용)" },
                    onSelect = { keyId = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (keys.isEmpty()) {
                    Text(
                        "키 인증을 쓰려면 첫 화면의 'SSH 키' 에서 키를 만들거나 가져오세요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SwitchRow(
                    title = "비밀번호 저장",
                    subtitle = "기기의 안드로이드 키스토어로 암호화해 보관합니다. 끄면 접속할 때마다 터미널에서 묻습니다.",
                    checked = savePassword,
                    onChange = { savePassword = it },
                )
                if (savePassword) {
                    OutlinedTextField(
                        value = password, onValueChange = { password = it },
                        label = { Text("비밀번호") },
                        placeholder = { if (hadPassword) Text("비워 두면 저장된 비밀번호를 유지합니다") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                SectionTitle("터미널")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dropdown(
                        label = "문자 인코딩",
                        options = (CHARSETS + charset).distinct(),
                        selected = charset,
                        labelOf = ::charsetLabel,
                        onSelect = { charset = it },
                        modifier = Modifier.weight(1f),
                    )
                    Dropdown(
                        label = "터미널 종류 (TERM)",
                        options = (TERM_TYPES + term).distinct(),
                        selected = term,
                        labelOf = { it },
                        onSelect = { term = it },
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = startup, onValueChange = { startup = it },
                    label = { Text("접속 후 실행할 명령 (선택)") }, placeholder = { Text("예: tmux attach || tmux") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )

                SectionTitle("연결")
                OutlinedTextField(
                    value = keepAlive, onValueChange = { v -> keepAlive = v.filter { it.isDigit() }.take(5); error = null },
                    label = { Text("Keepalive 간격 (초, 0 = 끔)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                SwitchRow(
                    title = "압축 사용",
                    subtitle = "느린 회선에서 도움이 됩니다(zlib).",
                    checked = compression,
                    onChange = { compression = it },
                )
                OutlinedTextField(
                    value = forwards, onValueChange = { forwards = it; error = null },
                    label = { Text("포트 포워딩 (터널)") },
                    placeholder = { Text("L 8080:localhost:80\nR 9000:localhost:9000") },
                    supportingText = { Text("한 줄에 하나. L = 로컬 포트를 원격으로, R = 원격 포트를 이 기기로.") },
                    minLines = 2,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )

                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    OutlinedButton(onClick = { build()?.let(onSave) }) { Text("저장") }
                    Button(onClick = { build()?.let(onSaveAndConnect) }) { Text("저장 후 접속") }
                }
                Spacer(Modifier.padding(bottom = 24.dp))
            }
        }
    }
}

/** `L [bind:]port:host:port` 또는 `R [bind:]port:host:port` */
internal val FORWARD_RE = Regex("""^[LlRr]\s+(?:[\w.\-*]+:)?\d{1,5}:[\w.\-\[\]:]+:\d{1,5}$""")

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
