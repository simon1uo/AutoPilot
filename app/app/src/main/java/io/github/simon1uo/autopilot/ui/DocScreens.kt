package io.github.simon1uo.autopilot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.ui.theme.*

/** 通用纯文本阅读页（隐私政策 / 开源许可） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextDocScreen(title: String, body: String, onBack: () -> Unit) {
    val c = LocalAutoColors.current
    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, stringResource(R.string.doc_back), tint = c.textPrimary) }
                Text(title, color = c.textPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
            Hairline()
            Text(
                body,
                color = c.textSecondary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            )
        }
    }
}
