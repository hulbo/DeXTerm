package kr.hulbo.deskterm.ui

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.PowerManager
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.hulbo.deskterm.App
import kr.hulbo.deskterm.BuildConfig
import kr.hulbo.deskterm.data.AppLinks
import kr.hulbo.deskterm.data.KeyTools
import kr.hulbo.deskterm.data.KnownHostsStore
import kr.hulbo.deskterm.data.Settings
import kr.hulbo.deskterm.terminal.ColorScheme
import kr.hulbo.deskterm.terminal.ColorSchemes
import kr.hulbo.deskterm.terminal.TextStyle
import java.io.File
import java.util.Base64
import kotlin.math.roundToInt

private val SCROLLBACK_OPTIONS = listOf(1000, 2000, 5000, 10000, 20000, 50000)

/** 앱 설정(글꼴·색·키보드·마우스·클립보드·알려진 호스트). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenLicenses: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = App.settings
    val version by st.version.collectAsState()

    // version 이 바뀔 때마다 아래 값을 새로 읽는다.
    val fontSize = remember(version) { st.fontSize }
    val schemeId = remember(version) { st.colorScheme }
    val fontName = remember(version) { st.fontName }
    val scrollback = remember(version) { st.scrollback }
    val copyOnSelect = remember(version) { st.copyOnSelect }
    val rightClick = remember(version) { st.rightClick }
    val extraKeys = remember(version) { st.extraKeys }
    val keepScreenOn = remember(version) { st.keepScreenOn }
    val vibrate = remember(version) { st.vibrateOnBell }
    val confirmPaste = remember(version) { st.confirmMultilinePaste }
    val remoteClip = remember(version) { st.allowRemoteClipboard }
    val imeMode = remember(version) { st.imeMode }
    val boldBright = remember(version) { st.boldIsBright }

    var sliderFont by remember(version) { mutableFloatStateOf(fontSize) }
    var known by remember { mutableStateOf(App.knownHosts.all()) }
    var confirmClearKnown by remember { mutableStateOf(false) }
    var ignoringBattery by remember { mutableStateOf(isIgnoringBattery(ctx)) }

    LifecycleResumeEffect(Unit) {
        ignoringBattery = isIgnoringBattery(ctx)
        onPauseOrDispose { }
    }

    val pickFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val msg = withContext(Dispatchers.IO) { importFont(ctx, uri) }
            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("설정") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {

                SectionTitle("화면")
                SchemePreview(ColorSchemes.byId(schemeId), sliderFont, fontName)
                Text("글자 크기: ${"%.1f".format(sliderFont)}sp  (터미널에서 Ctrl+휠 · 두 손가락 확대로도 바꿀 수 있습니다)", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = sliderFont,
                    onValueChange = { sliderFont = (it * 2).roundToInt() / 2f },
                    onValueChangeFinished = { st.fontSize = sliderFont },
                    valueRange = Settings.MIN_FONT..Settings.MAX_FONT,
                )
                Dropdown(
                    label = "색 구성",
                    options = ColorSchemes.ALL,
                    selected = ColorSchemes.byId(schemeId),
                    labelOf = { it.label },
                    onSelect = { st.colorScheme = it.id },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("글꼴", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            fontName ?: "시스템 고정폭 글꼴 (한글은 시스템 글꼴로 표시)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(onClick = { pickFont.launch(arrayOf("*/*")) }) { Text("TTF/OTF 불러오기") }
                    if (fontName != null) TextButton(onClick = { resetFont(ctx) }) { Text("기본값") }
                }
                Text(
                    "D2Coding 같은 한글 고정폭 글꼴을 불러오면 한글과 영문 폭이 깔끔하게 맞습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SwitchRow("굵은 글자를 밝은 색으로", "PuTTY 기본 동작과 같습니다.", boldBright, { st.boldIsBright = it })
                SwitchRow("터미널을 보는 동안 화면 켜두기", null, keepScreenOn, { st.keepScreenOn = it })

                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                SectionTitle("마우스 · 클립보드")
                SwitchRow(
                    "선택하면 바로 복사",
                    "PuTTY 처럼 마우스로 끌거나, 손가락으로 길게 누른 채 끌어 선택을 마치면 바로 클립보드에 복사합니다. 더블클릭 = 단어, 세 번 클릭 = 줄.",
                    copyOnSelect, { st.copyOnSelect = it },
                )
                Dropdown(
                    label = "마우스 오른쪽 클릭 · 두 손가락 탭",
                    options = listOf(Settings.RIGHT_PASTE, Settings.RIGHT_MENU),
                    selected = rightClick,
                    labelOf = { if (it == Settings.RIGHT_PASTE) "붙여넣기 (PuTTY 방식)" else "메뉴 열기 (복사/붙여넣기/…)" },
                    onSelect = { st.rightClick = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                SwitchRow("여러 줄 붙여넣기 전에 확인", "실수로 여러 명령이 한꺼번에 실행되는 것을 막습니다.", confirmPaste, { st.confirmMultilinePaste = it })
                SwitchRow(
                    "원격 프로그램의 클립보드 쓰기 허용 (OSC 52)",
                    "tmux·vim 등에서 복사한 내용이 기기 클립보드로 들어옵니다.",
                    remoteClip, { st.allowRemoteClipboard = it },
                )

                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                SectionTitle("키보드")
                Dropdown(
                    label = "화면 아래 특수키 줄 (ESC · Ctrl · Alt · 방향키 · F1~F12)",
                    options = listOf(Settings.EXTRA_AUTO, Settings.EXTRA_ALWAYS, Settings.EXTRA_NEVER),
                    selected = extraKeys,
                    labelOf = {
                        when (it) {
                            Settings.EXTRA_ALWAYS -> "항상 표시"
                            Settings.EXTRA_NEVER -> "표시 안 함"
                            else -> "자동 (휴대폰 터치에서만 · 덱스와 물리 키보드에서는 숨김)"
                        }
                    },
                    onSelect = { st.extraKeys = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                Dropdown(
                    label = "화면 키보드 입력 방식",
                    options = listOf(Settings.IME_NORMAL, Settings.IME_ASCII),
                    selected = imeMode,
                    labelOf = { if (it == Settings.IME_ASCII) "영문 전용 (자동완성·자동수정 없음)" else "일반 (한글 입력 가능)" },
                    onSelect = { st.imeMode = it },
                    modifier = Modifier.fillMaxWidth(),
                )

                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                SectionTitle("세션")
                Dropdown(
                    label = "스크롤백 (지난 출력 보관 줄 수, 새 세션부터 적용)",
                    options = (SCROLLBACK_OPTIONS + scrollback).distinct().sorted(),
                    selected = scrollback,
                    labelOf = { "%,d줄".format(it) },
                    onSelect = { st.scrollback = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                SwitchRow("벨(BEL) 울리면 진동", null, vibrate, { st.vibrateOnBell = it })
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("백그라운드에서 연결 유지", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (ignoringBattery) "배터리 최적화에서 제외되어 있습니다."
                            else "다른 앱으로 오래 전환해도 끊기지 않게 하려면 [설정 열기] → 배터리에서 '제한 없음'(또는 '최적화 안 함')을 고르세요.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!ignoringBattery) OutlinedButton(onClick = { openBatterySettings(ctx) }) { Text("설정 열기") }
                }

                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                SectionTitle("알려진 호스트 (서버 호스트 키)")
                Text(
                    "처음 접속할 때 승인한 서버 키입니다. 서버를 다시 설치해 키가 바뀌었다면 여기서 지우고 다시 접속하세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (known.isEmpty()) {
                    Text("저장된 호스트 키가 없습니다.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
                } else {
                    known.forEach { e ->
                        KnownHostRow(e) {
                            App.knownHosts.remove(e.host, e.type)
                            known = App.knownHosts.all()
                        }
                    }
                    TextButton(onClick = { confirmClearKnown = true }) { Text("모두 지우기", color = MaterialTheme.colorScheme.error) }
                }

                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                SectionTitle("정보")
                Text("DeskTerm ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "휴대폰과 삼성 덱스에서 쓰는 무료 SSH 터미널. 광고가 없고, 개인정보를 모으지 않습니다.\n" +
                        "삼성전자, PuTTY 와 관련이 없는 개인 프로젝트입니다. Samsung DeX 는 삼성전자의 상표입니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onOpenLicenses) { Text("오픈소스 라이선스") }
                    TextButton(onClick = { openUrl(ctx, AppLinks.PRIVACY) }) { Text("개인정보처리방침") }
                }
                TextButton(onClick = { openUrl(ctx, AppLinks.REPO) }) { Text(AppLinks.REPO.removePrefix("https://")) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (confirmClearKnown) {
        AlertDialog(
            onDismissRequest = { confirmClearKnown = false },
            title = { Text("호스트 키 모두 지우기") },
            text = { Text("저장된 서버 키를 모두 지웁니다. 다음 접속 때 각 서버의 키를 다시 확인합니다.") },
            confirmButton = {
                TextButton(onClick = {
                    App.knownHosts.clear(); known = emptyList(); confirmClearKnown = false
                }) { Text("지우기", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClearKnown = false }) { Text("취소") } },
        )
    }

    LaunchedEffect(Unit) { known = App.knownHosts.all() }
}

@Composable
private fun SchemePreview(scheme: ColorScheme, fontSp: Float, fontName: String?) {
    val pal = scheme.palette
    fun c(i: Int) = Color(0xFF000000 or (pal[i].toLong() and 0xFFFFFF))
    val bg = c(TextStyle.COLOR_BG)
    val fg = c(TextStyle.COLOR_FG)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bg).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val size = fontSp.coerceIn(8f, 22f).sp
        Row {
            Text("user@server", color = c(10), fontFamily = FontFamily.Monospace, fontSize = size)
            Text(":", color = fg, fontFamily = FontFamily.Monospace, fontSize = size)
            Text("~/프로젝트", color = c(12), fontFamily = FontFamily.Monospace, fontSize = size)
            Text("$ ls -l", color = fg, fontFamily = FontFamily.Monospace, fontSize = size)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0 until 16) Box(Modifier.size(16.dp).clip(RoundedCornerShape(3.dp)).background(c(i)))
        }
        if (fontName != null) {
            Text("미리보기는 시스템 글꼴로 표시됩니다 (터미널에는 $fontName 사용).", color = fg.copy(alpha = 0.6f), fontSize = 11.sp)
        }
    }
}

@Composable
private fun KnownHostRow(e: KnownHostsStore.Entry, onRemove: () -> Unit) {
    val fp = remember(e) {
        runCatching { KeyTools.fingerprint(Base64.getDecoder().decode(e.key)) }.getOrDefault("?")
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(e.host, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${e.type}  $fp",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onRemove) { Text("삭제") }
    }
}

/** 고른 글꼴 파일을 앱 저장소로 복사하고 쓸 수 있는지 확인한다. 결과 메시지를 돌려준다. */
private fun importFont(ctx: Context, uri: Uri): String {
    val name = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: "font.ttf"
    val ext = name.substringAfterLast('.', "ttf").lowercase().takeIf { it == "ttf" || it == "otf" || it == "ttc" } ?: "ttf"
    val dir = File(ctx.filesDir, "fonts").apply { mkdirs() }
    val out = File(dir, "font_${System.currentTimeMillis()}.$ext")
    return try {
        ctx.contentResolver.openInputStream(uri)!!.use { input ->
            out.outputStream().use { o ->
                val copied = input.copyTo(o)
                require(copied in 1..(64L shl 20)) { "파일 크기가 올바르지 않습니다." }
            }
        }
        val tf: Typeface? = Typeface.Builder(out).build()
        if (tf == null) {
            out.delete()
            return "글꼴 파일을 읽을 수 없습니다(TTF/OTF 인지 확인하세요)."
        }
        val old = App.settings.fontPath
        App.settings.fontName = name.substringBeforeLast('.')
        App.settings.fontPath = out.absolutePath
        if (old != null && old != out.absolutePath) File(old).delete()
        "글꼴을 적용했습니다: ${name.substringBeforeLast('.')}"
    } catch (e: Exception) {
        out.delete()
        "글꼴을 불러오지 못했습니다: ${e.message ?: e.javaClass.simpleName}"
    }
}

private fun resetFont(ctx: Context) {
    val old = App.settings.fontPath
    App.settings.fontName = null
    App.settings.fontPath = null
    if (old != null) File(old).delete()
    Toast.makeText(ctx, "기본 글꼴로 되돌렸습니다.", Toast.LENGTH_SHORT).show()
}

private fun isIgnoringBattery(ctx: Context): Boolean =
    ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true

/**
 * 앱 정보 화면을 연다. 사용자가 배터리 → '제한 없음' 을 직접 고른다.
 * (바로 묻는 ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS 는 Google Play 가 제한하는 권한이 필요해 쓰지 않는다.)
 */
private fun openBatterySettings(ctx: Context) {
    val details = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
    val list = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    runCatching { ctx.startActivity(details) }.onFailure { runCatching { ctx.startActivity(list) } }
}
