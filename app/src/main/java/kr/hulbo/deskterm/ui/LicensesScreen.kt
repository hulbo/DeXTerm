package kr.hulbo.deskterm.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.hulbo.deskterm.data.AppLinks
import kr.hulbo.deskterm.data.OssLicenses

/** 오픈소스 라이선스 고지. 항목을 누르면 라이선스 원문이 펼쳐진다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var opened by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("오픈소스 라이선스") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") } },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Column(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                    Text(
                        "DeskTerm 은 MIT 라이선스로 공개된 오픈소스입니다. 아래 구성요소를 쓰며, 각 라이선스에 따라 저작권과 라이선스 문구를 싣습니다. 항목을 누르면 원문이 펼쳐집니다.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { openUrl(ctx, AppLinks.LICENSE) }) { Text("DeskTerm 라이선스 (MIT)") }
                }
            }
            items(OssLicenses.ALL, key = { it.name }) { c ->
                val expanded = opened == c.name
                Column(
                    Modifier.widthIn(max = 760.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { opened = if (expanded) null else c.name }
                        .padding(12.dp),
                ) {
                    Text(c.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${c.license} · ${c.url}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (expanded) {
                        val text = remember(c.file) { readLicense(ctx, c.file) }
                        SelectionContainer {
                            Text(
                                text,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun readLicense(ctx: Context, file: String): String =
    runCatching { ctx.assets.open("${OssLicenses.DIR}/$file").bufferedReader().use { it.readText().trim() } }
        .getOrElse { "(라이선스 파일을 읽지 못했습니다: $file)" }

internal fun openUrl(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
