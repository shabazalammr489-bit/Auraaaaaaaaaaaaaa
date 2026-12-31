package Shabaz.aura.ai.data.support

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import Shabaz.aura.ai.AppContainer
import Shabaz.aura.ai.AppNotifications
import Shabaz.aura.ai.MainActivity
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.auth.ADMIN_EMAIL
import Shabaz.aura.ai.ui.AuraDeepLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val CHANNEL_SUPPORT_CHAT = "aura_support_chat"
private const val PREFS_SUPPORT_NOTIF = "support-notifications"

/**
 * Observes Support Chat updates for the signed-in user (or Admin for all support
 * conversations), posting deduplicated OS notifications when new messages arrive
 * while the user/admin is not viewing that active conversation, and clearing stale
 * notifications once read.
 */
@Composable
internal fun RealtimeSupportNotificationObserver(
    container: AppContainer,
    userId: String?,
    userEmail: String?,
) {
    val context = LocalContext.current
    val isAdmin = userEmail == ADMIN_EMAIL

    LaunchedEffect(userId, isAdmin) {
        val uid = userId ?: return@LaunchedEffect
        val prefs = context.getSharedPreferences(PREFS_SUPPORT_NOTIF, Context.MODE_PRIVATE)
        val notifFlow = container.settings.settings
            .map { it.notificationsEnabled to it.supportHideNotificationPreview }
            .distinctUntilChanged()

        if (!isAdmin) {
            try {
                combine(
                    container.support.observeConversation(uid),
                    container.activeSupportConversationId,
                    notifFlow,
                ) { conv, activeCid, (enabled, hidePreview) ->
                    Triple(conv, activeCid, enabled to hidePreview)
                }.collect { (conv, activeCid, settingsPair) ->
                    val (enabled, hidePreview) = settingsPair
                    val notifId = ("support_user_$uid").hashCode()
                    if (conv == null || conv.unreadForUser <= 0) {
                        NotificationManagerCompat.from(context).cancel(notifId)
                        return@collect
                    }
                    if (!enabled || activeCid == uid) return@collect

                    val dedupKey = "user:${uid}:${conv.updatedAt}:${conv.lastMessage.hashCode()}"
                    if (markSupportPushSentOnce(prefs, dedupKey)) {
                        val body = if (hidePreview) {
                            "New reply from Aura Support (${conv.unreadForUser} unread)"
                        } else {
                            conv.lastMessage.ifBlank { "New reply from Aura Support" }
                        }
                        postSupportNotification(
                            context = context,
                            notificationId = notifId,
                            title = "Aura Support",
                            message = body,
                            deepLink = AuraDeepLinks.TARGET_SUPPORT_CHAT,
                            conversationId = uid,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Silent resilience if offline or listener disconnected
            }
        } else {
            try {
                combine(
                    container.support.observeAllConversations(),
                    container.activeSupportConversationId,
                    notifFlow,
                ) { conversations, activeCid, (enabled, hidePreview) ->
                    Triple(conversations, activeCid, enabled to hidePreview)
                }.collect { (conversations, activeCid, settingsPair) ->
                    val (enabled, hidePreview) = settingsPair
                    conversations.forEach { conv ->
                        val notifId = ("support_admin_${conv.id}").hashCode()
                        if (conv.unreadForAdmin <= 0) {
                            NotificationManagerCompat.from(context).cancel(notifId)
                            return@forEach
                        }
                        if (!enabled || activeCid == conv.id) return@forEach

                        val dedupKey = "admin:${conv.id}:${conv.updatedAt}:${conv.lastMessage.hashCode()}"
                        if (markSupportPushSentOnce(prefs, dedupKey)) {
                            val senderLabel = conv.userName.ifBlank { conv.userEmail.ifBlank { conv.userId.take(10) } }
                            val body = if (hidePreview) {
                                "New support message (${conv.unreadForAdmin} unread)"
                            } else {
                                conv.lastMessage.ifBlank { "Sent an attachment" }
                            }
                            postSupportNotification(
                                context = context,
                                notificationId = notifId,
                                title = "Support · $senderLabel",
                                message = body,
                                deepLink = AuraDeepLinks.TARGET_ADMIN_CHATS,
                                conversationId = conv.id,
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Silent resilience
            }
        }
    }
}

private fun markSupportPushSentOnce(prefs: android.content.SharedPreferences, key: String): Boolean {
    val existing = prefs.getStringSet("sent_keys", emptySet()).orEmpty().toMutableSet()
    if (!existing.add(key)) return false
    // Keep bounded history so SharedPreferences never grows unbounded
    val trimmed = if (existing.size > 200) existing.drop(existing.size - 200).toSet() else existing
    prefs.edit().putStringSet("sent_keys", trimmed).apply()
    return true
}

private fun postSupportNotification(
    context: Context,
    notificationId: Int,
    title: String,
    message: String,
    deepLink: String,
    conversationId: String,
) {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return

    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(CHANNEL_SUPPORT_CHAT) == null) {
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SUPPORT_CHAT,
                "Support Messages",
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
    }

    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(AuraDeepLinks.EXTRA_DEEP_LINK, deepLink)
        putExtra(AuraDeepLinks.EXTRA_SUPPORT_CID, conversationId)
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

    val builder = NotificationCompat.Builder(context, CHANNEL_SUPPORT_CHAT)
        .setSmallIcon(R.drawable.ic_notification_aura)
        .setContentTitle(title)
        .setContentText(message.take(140))
        .setStyle(NotificationCompat.BigTextStyle().bigText(message))
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
    if (largeIcon != null) builder.setLargeIcon(largeIcon)

    AppNotifications.post(context, notificationId, builder.build())
}
