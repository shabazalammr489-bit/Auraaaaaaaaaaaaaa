package Shabaz.aura.ai.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.diagnostics.DeliveryStatus
import Shabaz.aura.ai.data.diagnostics.UserErrorEvent
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens

/**
 * Friendly Aura-branded error popup shown to normal users.
 *
 * Strictly hides raw Java/Kotlin exceptions, native stack traces, filesystem
 * paths, and internal service names. Shows only the clean Aura message, unique
 * report ID, honest server submission status, and safe actions.
 */
@Composable
fun AuraUserErrorPopup(
    event: UserErrorEvent,
    onRetry: (() -> Unit)? = event.onRetry,
    onCloseAura: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val context = LocalContext.current
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(event.reportId) { visible = true }

    val statusColor = when (event.deliveryStatus) {
        DeliveryStatus.SUBMITTED -> tokens.success
        DeliveryStatus.QUEUED_OFFLINE -> tokens.warning
        DeliveryStatus.FAILED -> tokens.error
        DeliveryStatus.PENDING -> tokens.accent
    }
    val statusText = when (event.deliveryStatus) {
        DeliveryStatus.SUBMITTED -> "Report submitted successfully."
        DeliveryStatus.QUEUED_OFFLINE -> "Saved safely — will submit when online."
        DeliveryStatus.FAILED -> "Saved safely on this device."
        DeliveryStatus.PENDING -> "Submitting report…"
    }

    Dialog(
        onDismissRequest = { if (!event.fatal) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !event.fatal,
            dismissOnClickOutside = !event.fatal,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn() + scaleIn(
                    initialScale = 0.92f,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                ),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .testTag("aura_user_error_popup"),
                    shape = RoundedCornerShape(26.dp),
                    color = tokens.surface,
                    tonalElevation = 0.dp,
                    shadowElevation = 18.dp,
                    border = BorderStroke(1.dp, tokens.border),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Official Aura logo in subtle blue/cyan frame
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF0C1838), Color(0xFF103468)),
                                    ),
                                )
                                .padding(3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(R.drawable.aura_logo),
                                contentDescription = "Aura AI",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(CircleShape),
                            )
                        }

                        Spacer(Modifier.height(18.dp))

                        Text(
                            text = event.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary,
                            textAlign = TextAlign.Center,
                        )

                        Spacer(Modifier.height(10.dp))

                        Text(
                            text = event.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                            textAlign = TextAlign.Center,
                            lineHeight = 21.sp,
                        )

                        Spacer(Modifier.height(18.dp))

                        // Unique report ID card (tap to copy)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                                        ClipData.newPlainText("Aura Report ID", event.reportId),
                                    )
                                    Toast.makeText(context, "Report ID copied", Toast.LENGTH_SHORT).show()
                                }
                                .testTag("aura_error_report_id_card"),
                            shape = RoundedCornerShape(14.dp),
                            color = tokens.inputBackground,
                            border = BorderStroke(1.dp, tokens.border),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "REPORT ID",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.textTertiary,
                                        letterSpacing = 0.8.sp,
                                    )
                                    Text(
                                        text = event.reportId,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.textPrimary,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy report ID",
                                    tint = tokens.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // Honest server submission status badge
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = statusColor.copy(alpha = if (tokens.isDark) 0.14f else 0.10f),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (event.deliveryStatus == DeliveryStatus.PENDING) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = statusColor,
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (event.deliveryStatus == DeliveryStatus.SUBMITTED) {
                                            Icons.Rounded.CheckCircle
                                        } else {
                                            Icons.Rounded.CloudQueue
                                        },
                                        contentDescription = null,
                                        tint = statusColor,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = statusColor,
                                )
                            }
                        }

                        Spacer(Modifier.height(22.dp))

                        if (event.canRetry && onRetry != null) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onRetry()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("aura_error_try_again_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = tokens.accent,
                                    contentColor = if (tokens.isDark) Color(0xFF081A33) else Color.White,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Try again", fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.height(10.dp))
                        }

                        OutlinedButton(
                            onClick = { if (event.fatal) onCloseAura() else onDismiss() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("aura_error_close_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, tokens.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = tokens.textPrimary,
                            ),
                        ) {
                            Text(
                                text = if (event.fatal) "Close Aura" else "Dismiss",
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}
