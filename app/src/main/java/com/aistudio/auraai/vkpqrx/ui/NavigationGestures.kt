package Shabaz.aura.ai.ui

/** Settings and editing surfaces own their swipes; normal workspace navigation stays available. */
internal fun drawerSwipeAllowed(route: String?): Boolean = route != null &&
    route !in setOf("settings", "providers", "skills", "stats", "setup", "legal/privacy", "legal/terms") &&
    !route.startsWith("viewer/") && !route.endsWith("/memory")

internal fun postLoginDestination(
    needsSetup: Boolean,
    sessionId: String?,
    kind: Shabaz.aura.ai.data.ConversationKind,
): String = when {
    needsSetup -> "setup"
    sessionId != null -> "chat/${java.net.URLEncoder.encode(sessionId, Charsets.UTF_8.name())}"
    else -> "chat?kind=${kind.name}"
}
