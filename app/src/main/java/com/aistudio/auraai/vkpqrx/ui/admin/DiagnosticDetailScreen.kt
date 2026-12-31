package Shabaz.aura.ai.ui.admin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import Shabaz.aura.ai.HarnessApp
import Shabaz.aura.ai.data.auth.ADMIN_EMAIL
import Shabaz.aura.ai.data.cloud.AuraCloudRepository
import Shabaz.aura.ai.data.diagnostics.AiInvestigationResult
import Shabaz.aura.ai.data.diagnostics.AuraDiagnosticAnalyzer
import Shabaz.aura.ai.data.diagnostics.AuraDiagnosticRepository
import Shabaz.aura.ai.data.diagnostics.AuraErrorSanitizer
import Shabaz.aura.ai.data.diagnostics.BugStatus
import Shabaz.aura.ai.data.diagnostics.DiagnosticReport
import Shabaz.aura.ai.data.diagnostics.SupportMessageRecord
import Shabaz.aura.ai.ui.theme.HarnessMono
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import Shabaz.aura.ai.ui.theme.auraContrastOn
import kotlinx.coroutines.launch

@Composable
internal fun DiagnosticDetailScreen(
    initialReport: DiagnosticReport,
    diagnosticRepo: AuraDiagnosticRepository,
    cloud: AuraCloudRepository,
    onOpenUserManagement: (AuraCloudRepository.UserProfile) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val app = context.applicationContext as HarnessApp
    val tokens = LocalAuraThemeTokens.current
    val scope = rememberCoroutineScope()

    var report by remember(initialReport.reportId) { mutableStateOf(initialReport) }
    var selectedTab by remember { mutableStateOf(0) }
    var statusNote by remember { mutableStateOf("") }
    var statusBusy by remember { mutableStateOf(false) }

    // AI investigation state
    var analyzingAi by remember { mutableStateOf(false) }
    var aiError by remember { mutableStateOf<String?>(null) }

    // Support messaging state
    var supportMessages by remember { mutableStateOf<List<SupportMessageRecord>>(emptyList()) }
    var supportTitle by remember { mutableStateOf("Aura Support Update") }
    var supportBody by remember { mutableStateOf("") }
    var supportChannel by remember { mutableStateOf("both") }
    var sendingSupport by remember { mutableStateOf(false) }

    // Stack trace viewer state
    var traceExpanded by remember { mutableStateOf(true) }
    var traceSearch by remember { mutableStateOf("") }

    LaunchedEffect(report.reportId) {
        supportMessages = runCatching { diagnosticRepo.supportMessagesForReport(report.reportId) }
            .getOrDefault(emptyList())
    }

    fun copyText(label: String, text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
            ClipData.newPlainText(label, text),
        )
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    fun shareReport() {
        val full = AuraErrorSanitizer.buildDownloadableReport(report)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Aura Diagnostic Report ${report.reportId}")
            putExtra(Intent.EXTRA_TEXT, full)
        }
        runCatching {
            context.startActivity(Intent.createChooser(send, "Export diagnostic report"))
        }
    }

    val tabs = listOf("Overview", "User Info", "Original Error", "Stack Trace", "Environment", "Event History")

    Scaffold(
        containerColor = tokens.secondaryBackground,
        topBar = {
            Surface(color = tokens.surface, border = BorderStroke(0.dp, Color.Transparent)) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("diag_detail_back")) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = tokens.textPrimary)
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = report.reportId,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary,
                                )
                                AdminStatusPill(report.severityEnum.label.uppercase(), severityColor(report.severityEnum))
                            }
                            Text(
                                text = report.errorTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { shareReport() }) {
                            Icon(Icons.Rounded.Download, contentDescription = "Download report", tint = tokens.accent)
                        }
                    }

                    // Prominent Analyze with AI bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                if (analyzingAi) return@Button
                                analyzingAi = true
                                aiError = null
                                scope.launch {
                                    AuraDiagnosticAnalyzer.analyze(app.container, report, ADMIN_EMAIL)
                                        .onSuccess { result ->
                                            report = report.copy(aiDiagnosis = result)
                                            runCatching { diagnosticRepo.saveAiDiagnosis(report.reportId, result) }
                                            Toast.makeText(context, "AI investigation complete", Toast.LENGTH_SHORT).show()
                                        }
                                        .onFailure { err ->
                                            aiError = err.message ?: "AI analysis failed."
                                        }
                                    analyzingAi = false
                                }
                            },
                            enabled = !analyzingAi,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("diag_analyze_ai_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.accent,
                                contentColor = auraContrastOn(tokens.accent),
                            ),
                        ) {
                            if (analyzingAi) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = auraContrastOn(tokens.accent),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Analyzing…", fontWeight = FontWeight.SemiBold)
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Analyze with AI", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        OutlinedButton(
                            onClick = { copyText("Full report", AuraErrorSanitizer.buildDownloadableReport(report)) },
                            modifier = Modifier.height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, tokens.border),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy full report", modifier = Modifier.size(18.dp), tint = tokens.textPrimary)
                        }
                    }

                    // Tabs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tabs.forEachIndexed { idx, label ->
                            val selected = selectedTab == idx
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedTab = idx }
                                    .testTag("diag_tab_$idx"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) tokens.accent else tokens.inputBackground,
                                border = BorderStroke(1.dp, if (selected) tokens.accent else tokens.border),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) auraContrastOn(tokens.accent) else tokens.textPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                )
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.divider))
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(14.dp, 12.dp, 14.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Always show AI error/result right below tabs when triggered
            aiError?.let { msg ->
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = tokens.error.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, tokens.error.copy(alpha = 0.4f)),
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.error,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }
            report.aiDiagnosis?.let { ai ->
                item {
                    AiInvestigationPanel(
                        report = report,
                        result = ai,
                        onCopyDiagnosis = { copyText("AI Diagnosis", ai.exactCause) },
                        onCopyFix = { copyText("Suggested Fix", ai.suggestedChanges) },
                        onCopyFull = { copyText("Full Diagnostic Report", AuraErrorSanitizer.buildDownloadableReport(report)) },
                    )
                }
            }

            when (selectedTab) {
                0 -> {
                    item {
                        DetailCard("Overview") {
                            DetailRow("Report ID", report.reportId, mono = true)
                            DetailRow("Title", report.errorTitle)
                            DetailRow("Severity", report.severityEnum.label)
                            DetailRow("Current Status", report.statusEnum.label)
                            DetailRow("Delivery", report.deliveryEnum.label)
                            DetailRow("First Occurrence", fmtDate(report.firstSeen))
                            DetailRow("Latest Occurrence", fmtDate(report.lastSeen))
                            DetailRow("Occurrences", report.occurrenceCount.toString())
                            DetailRow("Affected Users", report.affectedUsers.size.coerceAtLeast(1).toString())
                            DetailRow("Fatal Crash", if (report.fatal) "Yes" else "No (Recoverable)")
                        }
                    }
                    item {
                        DetailCard("Issue Status Workflow") {
                            OutlinedTextField(
                                value = statusNote,
                                onValueChange = { statusNote = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("Optional internal note…", color = tokens.placeholder) },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = tokens.inputBackground,
                                    unfocusedContainerColor = tokens.inputBackground,
                                    focusedBorderColor = tokens.accent,
                                    unfocusedBorderColor = tokens.border,
                                    focusedTextColor = tokens.textPrimary,
                                    unfocusedTextColor = tokens.textPrimary,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                maxLines = 2,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BugStatus.entries.forEach { st ->
                                    val selected = report.statusEnum == st
                                    val color = bugStatusColor(st)
                                    Surface(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(enabled = !statusBusy && !selected) {
                                                statusBusy = true
                                                scope.launch {
                                                    runCatching {
                                                        diagnosticRepo.updateReportStatus(report, st, ADMIN_EMAIL, statusNote)
                                                    }.onSuccess { updated ->
                                                        report = updated
                                                        statusNote = ""
                                                        Toast.makeText(context, "Status set to ${st.label}", Toast.LENGTH_SHORT).show()
                                                    }.onFailure { err ->
                                                        Toast.makeText(context, err.message ?: "Update failed", Toast.LENGTH_LONG).show()
                                                    }
                                                    statusBusy = false
                                                }
                                            },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) color else color.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, if (selected) color else color.copy(alpha = 0.4f)),
                                    ) {
                                        Text(
                                            text = st.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selected) auraContrastOn(color) else color,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }
                            if (report.statusHistory.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Text("Audit History", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tokens.textPrimary)
                                report.statusHistory.asReversed().forEach { h ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        color = tokens.inputBackground,
                                        border = BorderStroke(1.dp, tokens.divider),
                                    ) {
                                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                "${BugStatus.fromKey(h.previousStatus).label} → ${BugStatus.fromKey(h.newStatus).label}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = tokens.textPrimary,
                                            )
                                            Text("${h.adminEmail} · ${fmtDate(h.timestampMs)}", style = MaterialTheme.typography.labelSmall, color = tokens.textTertiary)
                                            if (h.note.isNotBlank()) {
                                                Text(h.note, style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // Support Communication Panel right in Overview for fast admin workflow
                    item {
                        SupportPanel(
                            report = report,
                            title = supportTitle,
                            body = supportBody,
                            channel = supportChannel,
                            sending = sendingSupport,
                            history = supportMessages,
                            onTitleChange = { supportTitle = it },
                            onBodyChange = { supportBody = it },
                            onChannelChange = { supportChannel = it },
                            onSend = {
                                if (supportBody.isBlank() || sendingSupport) return@SupportPanel
                                sendingSupport = true
                                scope.launch {
                                    runCatching {
                                        diagnosticRepo.sendSupportMessage(report, supportTitle, supportBody, supportChannel, ADMIN_EMAIL)
                                    }.onSuccess { sent ->
                                        supportMessages = listOf(sent) + supportMessages
                                        supportBody = ""
                                        Toast.makeText(context, "Support message delivered", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, err.message ?: "Delivery failed", Toast.LENGTH_LONG).show()
                                    }
                                    sendingSupport = false
                                }
                            },
                        )
                    }
                }

                1 -> {
                    item {
                        DetailCard("User Information") {
                            DetailRow("Registered Name", report.userName.ifBlank { "Anonymous User" })
                            DetailRow("Registered Gmail", report.userEmail.ifBlank { "Not signed in" })
                            DetailRow("User Account ID", report.userId.ifBlank { "anonymous" }, mono = true)
                            DetailRow("Installation ID", report.installationId.ifBlank { "—" }, mono = true)
                            DetailRow("App Version", "v${report.appVersion} (${report.buildNumber})")
                            DetailRow("Device Model", "${report.manufacturer} ${report.deviceModel}".trim())
                            if (report.userId.isNotBlank()) {
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val profile = runCatching { cloud.profile(report.userId) }.getOrNull()
                                            if (profile != null) {
                                                onOpenUserManagement(profile)
                                            } else {
                                                Toast.makeText(context, "User profile not found in database.", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("diag_open_user_mgmt"),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.ManageAccounts, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Open User Management", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                2 -> {
                    item {
                        DetailCard("Original Technical Exception") {
                            Text(
                                "Exact raw exception preserved for developer debugging (only API keys, tokens, and secrets are redacted).",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            SelectionContainer {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = tokens.error.copy(alpha = if (tokens.isDark) 0.14f else 0.08f),
                                    border = BorderStroke(1.dp, tokens.error.copy(alpha = 0.4f)),
                                ) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = report.exceptionClass,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontFamily = HarnessMono,
                                            fontWeight = FontWeight.Bold,
                                            color = tokens.error,
                                        )
                                        Text(
                                            text = report.originalMessage,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontFamily = HarnessMono,
                                            color = tokens.textPrimary,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            DetailRow("Component", report.component)
                            DetailRow("Module", report.module)
                            DetailRow("Source File", report.sourceFile.ifBlank { "—" }, mono = true)
                            DetailRow("Class", report.className.ifBlank { "—" }, mono = true)
                            DetailRow("Method", report.methodName.ifBlank { "—" }, mono = true)
                            DetailRow("Line Number", if (report.lineNumber >= 0) report.lineNumber.toString() else "—", mono = true)
                            if (report.missingLibrary.isNotBlank()) DetailRow("Missing Library", report.missingLibrary, mono = true)
                            if (report.jniError.isNotBlank()) DetailRow("JNI Error", report.jniError, mono = true)
                            if (report.nativeSignal.isNotBlank()) DetailRow("Native Signal", report.nativeSignal, mono = true)
                        }
                    }
                    if (report.causeChain.isNotBlank()) {
                        item {
                            DetailCard("Cause & Exception Chain") {
                                SelectionContainer {
                                    Text(
                                        text = report.causeChain,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = HarnessMono,
                                        color = tokens.textPrimary,
                                    )
                                }
                            }
                        }
                    }
                    if (report.internalContext.isNotEmpty()) {
                        item {
                            DetailCard("Internal Technical Context") {
                                report.internalContext.forEach { (k, v) ->
                                    DetailRow(k, v, mono = true)
                                }
                            }
                        }
                    }
                }

                3 -> {
                    item {
                        DetailCard("Full Stack Trace") {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(
                                    onClick = { traceExpanded = !traceExpanded },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, tokens.border),
                                ) {
                                    Icon(
                                        if (traceExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (traceExpanded) "Collapse" else "Expand")
                                }
                                OutlinedButton(
                                    onClick = { copyText("Stack trace", report.originalStackTrace) },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, tokens.border),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy all")
                                }
                            }
                            if (traceExpanded) {
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = traceSearch,
                                    onValueChange = { traceSearch = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = tokens.iconColor) },
                                    placeholder = { Text("Filter stack frames…", color = tokens.placeholder) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = tokens.inputBackground,
                                        unfocusedContainerColor = tokens.inputBackground,
                                        focusedBorderColor = tokens.accent,
                                        unfocusedBorderColor = tokens.border,
                                        focusedTextColor = tokens.textPrimary,
                                        unfocusedTextColor = tokens.textPrimary,
                                    ),
                                )
                                Spacer(Modifier.height(10.dp))
                                val lines = remember(report.originalStackTrace, traceSearch) {
                                    val all = report.originalStackTrace.lines()
                                    val q = traceSearch.trim().lowercase()
                                    if (q.isEmpty()) all else all.filter { it.lowercase().contains(q) }
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (tokens.isDark) Color(0xFF0A0F15) else Color(0xFFF3F6FA),
                                    border = BorderStroke(1.dp, tokens.border),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .horizontalScroll(rememberScrollState())
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        lines.forEachIndexed { idx, line ->
                                            val annotated = buildAnnotatedString {
                                                val trimmed = line.trimStart()
                                                when {
                                                    trimmed.startsWith("Caused by") -> withStyle(SpanStyle(color = tokens.warning, fontWeight = FontWeight.Bold)) { append(line) }
                                                    line.contains("Shabaz.aura.ai") -> withStyle(SpanStyle(color = tokens.accent, fontWeight = FontWeight.SemiBold)) { append(line) }
                                                    idx == 0 -> withStyle(SpanStyle(color = tokens.error, fontWeight = FontWeight.Bold)) { append(line) }
                                                    else -> withStyle(SpanStyle(color = tokens.textPrimary)) { append(line) }
                                                }
                                            }
                                            Text(
                                                text = annotated,
                                                fontFamily = HarnessMono,
                                                fontSize = 11.sp,
                                                lineHeight = 16.sp,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .clickable { copyText("Stack frame", line.trim()) }
                                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    "Tap any frame to copy it.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textTertiary,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    }
                    if (report.nativeBacktrace.isNotBlank()) {
                        item {
                            DetailCard("Native Backtrace") {
                                SelectionContainer {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (tokens.isDark) Color(0xFF0A0F15) else Color(0xFFF3F6FA),
                                        border = BorderStroke(1.dp, tokens.border),
                                    ) {
                                        Text(
                                            text = report.nativeBacktrace,
                                            fontFamily = HarnessMono,
                                            fontSize = 11.sp,
                                            color = tokens.textPrimary,
                                            modifier = Modifier
                                                .horizontalScroll(rememberScrollState())
                                                .padding(10.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                4 -> {
                    item {
                        DetailCard("Device & Runtime Environment") {
                            DetailRow("Android Version", report.androidVersion)
                            DetailRow("Manufacturer", report.manufacturer)
                            DetailRow("Device Model", report.deviceModel)
                            DetailRow("CPU Architecture", report.architecture, mono = true)
                            DetailRow("App Version", report.appVersion)
                            DetailRow("Build Number", report.buildNumber.toString())
                            DetailRow("Installation ID", report.installationId, mono = true)
                            DetailRow("App State", report.appState)
                            DetailRow("Thread", report.threadName, mono = true)
                            DetailRow("Timestamp", fmtDate(report.createdAt))
                        }
                    }
                }

                5 -> {
                    item {
                        DetailCard("Event History (No Private Content)") {
                            if (report.breadcrumbs.isEmpty()) {
                                Text("No breadcrumbs captured for this report.", style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                            } else {
                                report.breadcrumbs.forEach { crumb ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        color = tokens.inputBackground,
                                        border = BorderStroke(1.dp, tokens.divider),
                                    ) {
                                        Column(Modifier.padding(10.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(crumb.component, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = tokens.accent)
                                                Text(fmtTime(crumb.timestampMs), style = MaterialTheme.typography.labelSmall, color = tokens.textTertiary)
                                            }
                                            Text(crumb.event, style = MaterialTheme.typography.bodySmall, color = tokens.textPrimary)
                                            if (crumb.detail.isNotBlank()) {
                                                Text(crumb.detail, style = MaterialTheme.typography.labelSmall, fontFamily = HarnessMono, color = tokens.textSecondary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiInvestigationPanel(
    report: DiagnosticReport,
    result: AiInvestigationResult,
    onCopyDiagnosis: () -> Unit,
    onCopyFix: () -> Unit,
    onCopyFull: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = tokens.surface,
        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.45f)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(20.dp))
                Text("AI Investigation", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = tokens.textPrimary)
            }
            DetailRow("AI Diagnosis", result.exactCause)
            if (result.likelyLocation.isNotBlank()) DetailRow("Likely Location", result.likelyLocation)
            if (result.sourceFile.isNotBlank()) DetailRow("Source File", result.sourceFile, mono = true)
            if (result.methodName.isNotBlank()) DetailRow("Method", result.methodName, mono = true)
            if (result.dependencyRelated.isNotBlank()) DetailRow("Dependency Related", result.dependencyRelated)
            if (result.nativeCompatIssue.isNotBlank()) DetailRow("Native Compatibility", result.nativeCompatIssue)
            if (result.initializationIssue.isNotBlank()) DetailRow("Initialization", result.initializationIssue)
            if (result.suggestedChanges.isNotBlank()) DetailRow("Suggested Fix", result.suggestedChanges)
            if (result.recommendedTests.isNotBlank()) DetailRow("Recommended Tests", result.recommendedTests)
            if (result.potentialRegressions.isNotBlank()) DetailRow("Potential Regressions", result.potentialRegressions)
            Text(
                "Admin verification required — AI analysis never auto-modifies or deploys code.",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textTertiary,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = onCopyDiagnosis, border = BorderStroke(1.dp, tokens.border)) { Text("Copy diagnosis") }
                OutlinedButton(onClick = onCopyFix, border = BorderStroke(1.dp, tokens.border)) { Text("Copy fix") }
                OutlinedButton(onClick = onCopyFull, border = BorderStroke(1.dp, tokens.border)) { Text("Copy full") }
            }
        }
    }
}

@Composable
private fun SupportPanel(
    report: DiagnosticReport,
    title: String,
    body: String,
    channel: String,
    sending: Boolean,
    history: List<SupportMessageRecord>,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onChannelChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val presets = listOf(
        Triple(
            "Investigation started",
            "Aura Support Update",
            "We've received your error report. Our team is investigating the issue and working to improve your experience. Thank you for your patience.",
        ),
        Triple(
            "Fix in progress",
            "Aura Support Update",
            "We've identified an issue affecting your experience and are working on a fix. We'll keep you updated.",
        ),
        Triple(
            "Fixed",
            "Your Aura Issue Has Been Resolved",
            "We've addressed the issue you reported. Please try Aura again. Thank you for helping us improve!",
        ),
    )

    DetailCard("Contact Affected User") {
        if (report.userId.isBlank()) {
            Text(
                "This report was captured from an anonymous session without a registered user account.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
            )
            return@DetailCard
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            presets.forEach { (label, presetTitle, presetBody) ->
                Surface(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            onTitleChange(presetTitle)
                            onBodyChange(presetBody)
                        },
                    shape = RoundedCornerShape(10.dp),
                    color = tokens.inputBackground,
                    border = BorderStroke(1.dp, tokens.border),
                ) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = tokens.accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("in_app" to "In-App", "push" to "Push", "both" to "Both").forEach { (key, label) ->
                val selected = channel == key
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onChannelChange(key) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) tokens.accent else tokens.inputBackground,
                    border = BorderStroke(1.dp, if (selected) tokens.accent else tokens.border),
                ) {
                    Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = if (selected) auraContrastOn(tokens.accent) else tokens.textPrimary)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Title") },
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = tokens.inputBackground,
                unfocusedContainerColor = tokens.inputBackground,
                focusedBorderColor = tokens.accent,
                unfocusedBorderColor = tokens.border,
                focusedTextColor = tokens.textPrimary,
                unfocusedTextColor = tokens.textPrimary,
            ),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = body,
            onValueChange = onBodyChange,
            modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp),
            label = { Text("Message") },
            shape = RoundedCornerShape(12.dp),
            maxLines = 4,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = tokens.inputBackground,
                unfocusedContainerColor = tokens.inputBackground,
                focusedBorderColor = tokens.accent,
                unfocusedBorderColor = tokens.border,
                focusedTextColor = tokens.textPrimary,
                unfocusedTextColor = tokens.textPrimary,
            ),
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onSend,
            enabled = body.isNotBlank() && !sending,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (sending) "Sending…" else "Send Support Update", fontWeight = FontWeight.SemiBold)
        }
        if (history.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            history.forEach { msg ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = tokens.inputBackground,
                    border = BorderStroke(1.dp, tokens.divider),
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(msg.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = tokens.textPrimary)
                        Text(msg.message, style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                        Text("${msg.channel.uppercase()} · ${msg.deliveryStatus.uppercase()} · ${fmtDate(msg.createdAt)}", style = MaterialTheme.typography.labelSmall, color = tokens.success)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailCard(
    title: String,
    content: @Composable () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = tokens.surface,
        border = BorderStroke(1.dp, tokens.border),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary,
            )
            Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.divider))
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, mono: Boolean = false) {
    val tokens = LocalAuraThemeTokens.current
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tokens.textTertiary,
        )
        SelectionContainer {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = if (mono) HarnessMono else FontFamily.Default,
                color = tokens.textPrimary,
            )
        }
    }
}
