package Shabaz.aura.ai.ui

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import Shabaz.aura.ai.AppNotifications
import Shabaz.aura.ai.MainActivity
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.cloud.AuraCloudRepository
import Shabaz.aura.ai.data.cloud.AuraNotificationType
import Shabaz.aura.ai.data.cloud.AuraTokenCloudRepository
import Shabaz.aura.ai.data.cloud.AuraTokenPolicy
import Shabaz.aura.ai.data.cloud.UserNotificationRecord
import Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette
import Shabaz.aura.ai.ui.theme.auraContrastOn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * In-process deep-link signal used when tapping token reward notifications
 * so the app routes cleanly to the user's Profile Token Wallet section.
 */
object AuraDeepLinks {
    const val EXTRA_DEEP_LINK = "aura_deep_link"
    const val EXTRA_SUPPORT_CID = "aura_support_cid"
    const val TARGET_PROFILE_TOKENS = "open_profile_tokens"
    const val TARGET_SUPPORT_CHAT = "open_support_chat"
    const val TARGET_ADMIN_CHATS = "open_admin_chats"
    const val TARGET_APP_UPDATE = "open_app_update"
    val openProfileTokens = MutableStateFlow(false)
    val openSupportChat = MutableStateFlow(false)
    val openAdminSupportConversationId = MutableStateFlow<String?>(null)
    val openAppUpdateCheck = MutableStateFlow(false)
}

@Composable
internal fun AuraBroadcastPopupCard(
    title: String,
    body: String,
    level: String,
    ctaLabel: String = "",
    ctaUrl: String = "",
    dismissible: Boolean = true,
    primaryLabel: String = if (dismissible) "Got it" else "Acknowledge",
    isPreview: Boolean = false,
    onDismiss: () -> Unit = {},
    onActionClick: (() -> Unit)? = null,
) {
    val palette = LocalAuraPopupPalette.current
    val accent = when (level.lowercase()) {
        "critical", "error" -> palette.error
        "warning", "warn" -> palette.warning
        "success" -> palette.success
        else -> palette.primaryBlue
    }
    val icon = when (level.lowercase()) {
        "critical", "error" -> Icons.Rounded.GppBad
        "warning", "warn" -> Icons.Rounded.Warning
        "success" -> Icons.Rounded.CheckCircle
        else -> Icons.Rounded.Campaign
    }
    val badgeLabel = when (level.lowercase()) {
        "critical", "error" -> "CRITICAL"
        "warning", "warn" -> "WARNING"
        "success" -> "RESOLVED"
        else -> "ANNOUNCEMENT"
    }
    val displayTitle = title.trim().ifEmpty { "Broadcast Headline" }
    val displayBody = body.trim().ifEmpty { "Your real-time broadcast message appears here." }
    val safeUrl = ctaUrl.trim().takeIf {
        it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
    }

    Surface(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        tonalElevation = 0.dp,
        shadowElevation = 14.dp,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.40f)),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(accent, accent.copy(alpha = 0.30f)),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = accent.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = if (isPreview) "$badgeLabel · PREVIEW" else badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (dismissible && !isPreview) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = palette.textSecondary,
                            )
                        }
                    }
                }

                Text(
                    text = displayBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (safeUrl != null && ctaLabel.isNotBlank() && onActionClick != null) {
                        OutlinedButton(
                            onClick = onActionClick,
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = ctaLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = auraContrastOn(accent),
                        ),
                    ) {
                        Text(
                            text = primaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Premium green reward popup displayed strictly once per user when an admin
 * grants Paid Tokens (or gold/amber for Bonus Tokens).
 */
@Composable
internal fun TokenRewardPopup(
    notification: UserNotificationRecord,
    onViewTokens: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalAuraPopupPalette.current
    val isPaid = notification.type == AuraNotificationType.PAID_TOKEN_REWARD
    val accent = if (isPaid) palette.success else palette.warning
    var appeared by remember(notification.id) { mutableStateOf(false) }
    LaunchedEffect(notification.id) { appeared = true }
    val scale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.88f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "rewardPopupScale",
    )

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.padding(horizontal = 20.dp)) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 400.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        alpha = if (appeared) 1f else 0f
                    }
                    .testTag("token_reward_popup"),
                shape = RoundedCornerShape(28.dp),
                color = palette.surface,
                shadowElevation = 18.dp,
                border = BorderStroke(1.2.dp, accent.copy(alpha = 0.45f)),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(accent, accent.copy(alpha = 0.35f), accent),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.aura_logo),
                                    contentDescription = "Aura AI logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(28.dp).clip(CircleShape),
                                )
                                Text(
                                    text = "Aura AI",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary,
                                )
                            }
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier.testTag("token_reward_close_icon"),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_dialog_close),
                                    contentDescription = "Close reward popup",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_token_gift),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(36.dp),
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = accent.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = if (isPaid) "PAID TOKENS ADDED" else "BONUS TOKENS ADDED",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }

                        if (notification.tokenAmount > 0L) {
                            Text(
                                text = "+${AuraTokenPolicy.format(notification.tokenAmount)}",
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = accent,
                            )
                        }

                        Text(
                            text = notification.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            textAlign = TextAlign.Center,
                        )

                        Text(
                            text = notification.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center,
                        )

                        Spacer(Modifier.height(4.dp))

                        Button(
                            onClick = onViewTokens,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("token_reward_view_tokens_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = auraContrastOn(accent),
                            ),
                        ) {
                            Text(
                                text = "View My Tokens",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        OutlinedButton(
                            onClick = onClose,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, palette.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                        ) {
                            Text(
                                text = "Close",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class PendingNotice(
    val key: String,
    val message: String,
    val isAdminNotice: Boolean,
    val adminNoticeAt: Long,
)

private fun broadcastKeyFor(announcement: AuraCloudRepository.Announcement): String {
    val safeId = announcement.id.replace(Regex("[^A-Za-z0-9_:-]"), "_").ifBlank { "global" }
    val contentHash = (
        31 * announcement.title.trim().hashCode() +
            17 * announcement.body.trim().hashCode() +
            announcement.level.trim().lowercase().hashCode()
        ).toUInt().toString(36)
    return "ann_${safeId}_$contentHash"
}

private fun seenBroadcastKeys(prefs: android.content.SharedPreferences, uid: String): Set<String> =
    prefs.getStringSet("seen_broadcast_keys:$uid", emptySet()).orEmpty()

private fun addSeenBroadcastKey(prefs: android.content.SharedPreferences, uid: String, key: String) {
    val next = prefs.getStringSet("seen_broadcast_keys:$uid", emptySet()).orEmpty().toMutableSet()
    if (next.add(key)) {
        prefs.edit().putStringSet("seen_broadcast_keys:$uid", next).apply()
    }
}

private fun markPushSentOnce(prefs: android.content.SharedPreferences, uid: String, key: String): Boolean {
    val current = prefs.getStringSet("pushed_broadcast_keys:$uid", emptySet()).orEmpty().toMutableSet()
    if (!current.add(key)) return false
    prefs.edit().putStringSet("pushed_broadcast_keys:$uid", current).apply()
    return true
}

@Composable
internal fun RealtimeUserNotice(
    userId: String?,
    onViewTokens: () -> Unit = {},
    onRestricted: suspend () -> Unit,
) {
    val context = LocalContext.current
    val cloud = remember { AuraCloudRepository() }
    val tokenCloud = remember { AuraTokenCloudRepository() }
    val scope = rememberCoroutineScope()

    var pending by remember(userId) { mutableStateOf<PendingNotice?>(null) }
    var pendingAnnouncement by remember(userId) { mutableStateOf<AuraCloudRepository.Announcement?>(null) }
    var pendingAnnouncementKey by remember(userId) { mutableStateOf<String?>(null) }
    var pendingUserNotif by remember(userId) { mutableStateOf<UserNotificationRecord?>(null) }

    // 1. Strict server-tracked one-time per-user notifications (rewards, notices, appeal updates)
    LaunchedEffect(userId) {
        val uid = userId ?: return@LaunchedEffect
        val preferences = context.getSharedPreferences("admin-notices", 0)
        val locallyShownIds = mutableSetOf<String>()
        launch { tokenCloud.cleanupShownNotifications(uid) }
        try {
            tokenCloud.observePendingNotifications(uid).collect { list ->
                val next = list.firstOrNull { it.id !in locallyShownIds } ?: return@collect
                // Atomically claim display on server so another device/restart cannot re-show it
                val claimed = tokenCloud.markNotificationShown(uid, next.id)
                if (claimed) {
                    locallyShownIds.add(next.id)
                    pendingUserNotif = next
                    if (markPushSentOnce(preferences, uid, "notif_${next.id}")) {
                        postAuraSystemNotification(
                            context = context,
                            notificationId = next.id.hashCode(),
                            title = next.title.ifBlank { "Aura AI Update" },
                            message = next.message,
                            channelId = if (next.type == AuraNotificationType.PAID_TOKEN_REWARD ||
                                next.type == AuraNotificationType.BONUS_TOKEN_REWARD
                            ) {
                                "paid_token_rewards"
                            } else {
                                "admin_account_notices"
                            },
                            channelName = if (next.type == AuraNotificationType.PAID_TOKEN_REWARD ||
                                next.type == AuraNotificationType.BONUS_TOKEN_REWARD
                            ) {
                                "Token Rewards"
                            } else {
                                "Account Notices"
                            },
                            deepLink = next.deepLink.ifBlank {
                                if (next.type == AuraNotificationType.PAID_TOKEN_REWARD ||
                                    next.type == AuraNotificationType.BONUS_TOKEN_REWARD
                                ) {
                                    AuraDeepLinks.TARGET_PROFILE_TOKENS
                                } else {
                                    ""
                                }
                            },
                        )
                    }
                } else {
                    locallyShownIds.add(next.id)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("AuraAccountNotice", "Per-user notification stream failed for $uid", e)
        }
    }

    // 2. Account restrictions, platform status, and global broadcasts
    LaunchedEffect(userId) {
        val uid = userId ?: return@LaunchedEffect
        val preferences = context.getSharedPreferences("admin-notices", 0)
        var previousRestriction: String? = null
        var clearedNoticeKey: String? = null
        try {
            combine(
                cloud.userControlFlow(uid),
                cloud.platformSettingsFlow(),
                cloud.activeAnnouncementFlow(),
            ) { controls, platform, announcement ->
                Triple(controls, platform, announcement)
            }.collect { (controls, platform, announcement) ->
                val storedNoticeAt = preferences.getLong("seen:$uid", 0L)
                val localSeen = seenBroadcastKeys(preferences, uid)
                val allSeenKeys = localSeen + controls.seenBroadcastKeys

                val adminNoticeText = controls.adminNotice.trim()
                val adminNoticeKey = if (adminNoticeText.isNotEmpty()) {
                    "notice_${controls.adminNoticeAt}_${adminNoticeText.hashCode().toUInt().toString(36)}"
                } else {
                    null
                }
                val adminNoticeAlreadySeen = adminNoticeKey != null && (
                    adminNoticeKey in allSeenKeys ||
                        (controls.adminNoticeAt > 0L && controls.adminNoticeAt <= storedNoticeAt)
                    )
                if (adminNoticeAlreadySeen && pending?.key != adminNoticeKey && clearedNoticeKey != adminNoticeKey) {
                    clearedNoticeKey = adminNoticeKey
                    launch { cloud.clearAdminNoticeForUser(uid) }
                }

                val candidateNotice: PendingNotice? = when {
                    adminNoticeKey != null && !adminNoticeAlreadySeen -> PendingNotice(
                        key = adminNoticeKey,
                        message = adminNoticeText,
                        isAdminNotice = true,
                        adminNoticeAt = controls.adminNoticeAt,
                    )
                    // Full-screen BlockedAccountScreen handles blocked/frozen states cleanly
                    controls.status == "frozen" || controls.status == "blocked" -> null
                    controls.status == "ai_restricted" || !controls.aiEnabled -> {
                        val msg = controls.aiNotice.ifBlank {
                            "AI access has been temporarily restricted by an administrator."
                        }
                        PendingNotice(
                            key = "ai_restricted_${msg.trim().hashCode().toUInt().toString(36)}",
                            message = msg,
                            isAdminNotice = false,
                            adminNoticeAt = 0L,
                        )
                    }
                    !platform.aiEnabled || platform.maintenanceMode -> {
                        val msg = platform.freeLimitMessage.ifBlank {
                            "AI is temporarily unavailable. Please try again later."
                        }
                        PendingNotice(
                            key = "platform_paused_${msg.trim().hashCode().toUInt().toString(36)}",
                            message = msg,
                            isAdminNotice = false,
                            adminNoticeAt = 0L,
                        )
                    }
                    platform.welcomeMessage.isNotBlank() -> {
                        val msg = platform.welcomeMessage.trim()
                        PendingNotice(
                            key = "welcome_${msg.hashCode().toUInt().toString(36)}",
                            message = msg,
                            isAdminNotice = false,
                            adminNoticeAt = 0L,
                        )
                    }
                    else -> null
                }

                val restriction = when {
                    controls.status == "frozen" || controls.status == "blocked" ->
                        "account:${controls.status}:${controls.freezeReason}"
                    controls.status == "ai_restricted" || !controls.aiEnabled ->
                        "user-ai-disabled:${controls.aiNotice}"
                    !platform.aiEnabled || platform.maintenanceMode ->
                        "platform-ai-disabled:${platform.maintenanceMode}"
                    else -> null
                }
                if (restriction != null && restriction != previousRestriction) onRestricted()
                previousRestriction = restriction

                if (candidateNotice != null &&
                    candidateNotice.key !in allSeenKeys &&
                    pending?.key != candidateNotice.key
                ) {
                    pending = candidateNotice
                    addSeenBroadcastKey(preferences, uid, candidateNotice.key)
                    if (candidateNotice.adminNoticeAt > 0L) {
                        preferences.edit().putLong("seen:$uid", candidateNotice.adminNoticeAt).apply()
                    }
                    launch { cloud.markBroadcastSeen(uid, candidateNotice.key) }
                    if (markPushSentOnce(preferences, uid, "push_${candidateNotice.key}")) {
                        postAuraSystemNotification(
                            context = context,
                            notificationId = 7401,
                            title = "Aura AI Account Notice",
                            message = candidateNotice.message,
                            channelId = "admin_account_notices",
                            channelName = "Account Notices",
                        )
                    }
                }

                val globalTitle = platform.announcementTitle.trim()
                val globalBody = platform.announcementBody.trim()
                val globalAnnouncement = if (globalTitle.isNotEmpty() && globalBody.isNotEmpty()) {
                    AuraCloudRepository.Announcement(
                        id = "platform",
                        title = globalTitle,
                        body = globalBody,
                        level = platform.announcementLevel,
                        published = true,
                        createdAt = 0L,
                        isPopup = true,
                    )
                } else {
                    null
                }
                val visibleAnnouncement = announcement ?: globalAnnouncement
                val announcementKey = visibleAnnouncement?.let(::broadcastKeyFor)
                if (announcementKey != null &&
                    announcementKey !in allSeenKeys &&
                    announcementKey != pendingAnnouncementKey
                ) {
                    pendingAnnouncement = visibleAnnouncement
                    pendingAnnouncementKey = announcementKey
                    addSeenBroadcastKey(preferences, uid, announcementKey)
                    launch { cloud.markBroadcastSeen(uid, announcementKey) }
                    if (markPushSentOnce(preferences, uid, "push_$announcementKey")) {
                        postAuraSystemNotification(
                            context = context,
                            notificationId = 7402,
                            title = visibleAnnouncement.title.ifBlank { "Aura AI Announcement" },
                            message = visibleAnnouncement.body,
                            channelId = "admin_account_notices",
                            channelName = "Account Notices",
                        )
                    }
                } else if (visibleAnnouncement == null) {
                    pendingAnnouncement = null
                    pendingAnnouncementKey = null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("AuraAccountNotice", "Failed to receive realtime account updates for $uid", e)
        }
    }

    // Priority 1: Token Reward Popup or targeted notification
    pendingUserNotif?.let { notif ->
        val uid = userId
        val isReward = notif.type == AuraNotificationType.PAID_TOKEN_REWARD ||
            notif.type == AuraNotificationType.BONUS_TOKEN_REWARD
        if (isReward) {
            TokenRewardPopup(
                notification = notif,
                onViewTokens = {
                    pendingUserNotif = null
                    NotificationManagerCompat.from(context).cancel(notif.id.hashCode())
                    if (uid != null) scope.launch { tokenCloud.markNotificationRead(uid, notif.id) }
                    onViewTokens()
                },
                onClose = {
                    pendingUserNotif = null
                    NotificationManagerCompat.from(context).cancel(notif.id.hashCode())
                    if (uid != null) scope.launch { tokenCloud.markNotificationDismissed(uid, notif.id) }
                },
            )
        } else {
            val level = when (notif.type) {
                AuraNotificationType.ACCOUNT_STATUS -> "warning"
                AuraNotificationType.APPEAL_UPDATE -> "success"
                else -> "info"
            }
            Dialog(
                onDismissRequest = {
                    pendingUserNotif = null
                    NotificationManagerCompat.from(context).cancel(notif.id.hashCode())
                    if (uid != null) scope.launch { tokenCloud.markNotificationDismissed(uid, notif.id) }
                },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    AuraBroadcastPopupCard(
                        title = notif.title.ifBlank { "Aura AI Notice" },
                        body = notif.message,
                        level = level,
                        dismissible = true,
                        primaryLabel = "OK",
                        onDismiss = {
                            pendingUserNotif = null
                            NotificationManagerCompat.from(context).cancel(notif.id.hashCode())
                            if (uid != null) scope.launch { tokenCloud.markNotificationRead(uid, notif.id) }
                        },
                    )
                }
            }
        }
        return
    }

    // Priority 2: Admin restriction/account notice
    pending?.let { notice ->
        val uid = userId
        val dismissNotice = {
            if (uid != null) {
                val prefs = context.getSharedPreferences("admin-notices", 0)
                addSeenBroadcastKey(prefs, uid, notice.key)
                if (notice.adminNoticeAt > 0L) {
                    prefs.edit().putLong("seen:$uid", notice.adminNoticeAt).apply()
                }
                scope.launch {
                    cloud.markBroadcastSeen(uid, notice.key)
                    if (notice.isAdminNotice) {
                        cloud.clearAdminNoticeForUser(uid)
                    }
                }
            }
            NotificationManagerCompat.from(context).cancel(7401)
            pending = null
        }
        Dialog(
            onDismissRequest = dismissNotice,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(Modifier.padding(horizontal = 20.dp)) {
                AuraBroadcastPopupCard(
                    title = if (notice.message.contains("restricted", ignoreCase = true) ||
                        notice.message.contains("paused", ignoreCase = true)
                    ) {
                        "AI Access Restricted"
                    } else {
                        "Aura AI Account Notice"
                    },
                    body = notice.message,
                    level = if (notice.message.contains("restricted", ignoreCase = true) ||
                        notice.message.contains("paused", ignoreCase = true)
                    ) {
                        "warning"
                    } else {
                        "info"
                    },
                    dismissible = true,
                    primaryLabel = "OK",
                    onDismiss = dismissNotice,
                )
            }
        }
        return
    }

    // Priority 3: Global broadcasts
    pendingAnnouncement?.let { announcement ->
        val uid = userId
        val key = broadcastKeyFor(announcement)
        val markSeen = {
            if (uid != null) {
                val prefs = context.getSharedPreferences("admin-notices", 0)
                addSeenBroadcastKey(prefs, uid, key)
                scope.launch { cloud.markBroadcastSeen(uid, key) }
            }
            NotificationManagerCompat.from(context).cancel(7402)
            pendingAnnouncement = null
            pendingAnnouncementKey = null
        }
        val safeUrl = announcement.ctaUrl.trim().takeIf {
            it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
        }
        Dialog(
            onDismissRequest = { if (announcement.dismissible) markSeen() },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = announcement.dismissible,
                dismissOnClickOutside = announcement.dismissible,
            ),
        ) {
            Box(Modifier.padding(horizontal = 20.dp)) {
                AuraBroadcastPopupCard(
                    title = announcement.title.ifBlank { "Aura AI Announcement" },
                    body = announcement.body,
                    level = announcement.level,
                    ctaLabel = if (safeUrl != null) announcement.ctaLabel.ifBlank { "Open Link" } else "",
                    ctaUrl = safeUrl.orEmpty(),
                    dismissible = announcement.dismissible,
                    primaryLabel = if (announcement.dismissible) "Got it" else "Acknowledge",
                    onDismiss = markSeen,
                    onActionClick = safeUrl?.let { url ->
                        {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                            markSeen()
                        }
                    },
                )
            }
        }
    }
}

private fun postAuraSystemNotification(
    context: Context,
    notificationId: Int,
    title: String,
    message: String,
    channelId: String,
    channelName: String,
    deepLink: String = "",
) {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
        val importance = if (channelId == "paid_token_rewards") {
            NotificationManager.IMPORTANCE_HIGH
        } else {
            NotificationManager.IMPORTANCE_DEFAULT
        }
        manager.createNotificationChannel(NotificationChannel(channelId, channelName, importance))
    }

    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        if (deepLink.isNotBlank()) putExtra(AuraDeepLinks.EXTRA_DEEP_LINK, deepLink)
    }
    val pendingIntent = PendingIntent.getActivity(
        context,
        notificationId,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val largeIcon = runCatching {
        BitmapFactory.decodeResource(context.resources, R.drawable.aura_logo)
    }.getOrNull()

    val builder = NotificationCompat.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_notification_aura)
        .setContentTitle(title)
        .setContentText(message.take(140))
        .setStyle(NotificationCompat.BigTextStyle().bigText(message))
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)
    if (largeIcon != null) builder.setLargeIcon(largeIcon)

    AppNotifications.post(context, notificationId, builder.build())
}
