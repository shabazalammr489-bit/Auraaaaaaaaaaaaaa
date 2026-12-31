package Shabaz.aura.ai.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.db.AppUserEntity
import Shabaz.aura.ai.ui.theme.LocalStatusColors
import Shabaz.aura.ai.ui.common.tokenResetCountdownText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Date

@Immutable
private data class AuraProfilePalette(
    val isDark: Boolean,
    val background: Color,
    val card: Color,
    val secondarySurface: Color,
    val primaryBlue: Color,
    val cyanAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val border: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val blueTint: Color,
    val activeGreen: Color,
    val activeGreenTint: Color,
    val danger: Color,
    val dangerTint: Color,
)

@Composable
private fun rememberAuraProfilePalette(): AuraProfilePalette {
    val tokens = Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens.current
    return remember(tokens) {
        if (tokens.isDark) {
            AuraProfilePalette(
                isDark = true,
                background = tokens.background,
                card = tokens.surface,
                secondarySurface = tokens.surfaceElevated,
                primaryBlue = tokens.accent,
                cyanAccent = tokens.cyanAccent,
                textPrimary = tokens.textPrimary,
                textSecondary = tokens.textSecondary,
                textMuted = tokens.textTertiary,
                border = tokens.border,
                heroStart = Color(0xFF13243C),
                heroEnd = tokens.surface,
                blueTint = tokens.accent.copy(alpha = 0.16f),
                activeGreen = tokens.success,
                activeGreenTint = tokens.success.copy(alpha = 0.16f),
                danger = tokens.error,
                dangerTint = tokens.error.copy(alpha = 0.14f),
            )
        } else {
            AuraProfilePalette(
                isDark = false,
                background = tokens.secondaryBackground,
                card = tokens.surface,
                secondarySurface = tokens.inputBackground,
                primaryBlue = tokens.accent,
                cyanAccent = tokens.cyanAccent,
                textPrimary = tokens.textPrimary,
                textSecondary = tokens.textSecondary,
                textMuted = tokens.textTertiary,
                border = tokens.border,
                heroStart = Color(0xFFEBF2FF),
                heroEnd = tokens.surface,
                blueTint = Color(0xFFEBF2FF),
                activeGreen = tokens.success,
                activeGreenTint = tokens.success.copy(alpha = 0.12f),
                danger = tokens.error,
                dangerTint = Color(0xFFFEE2E2),
            )
        }
    }
}

@Composable
internal fun AccountAvatar(
    photoUrl: String?,
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, photoUrl) {
        value = photoUrl?.let { loadAccountAvatar(it) }
    }
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(scheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = name.firstOrNull()?.uppercase() ?: "A",
                color = scheme.onPrimaryContainer,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
internal fun StartupLoadingScreen() {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painterResource(R.drawable.aura_logo),
            contentDescription = stringResource(R.string.about_aura_logo_description),
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.height(22.dp))
        CircularProgressIndicator(color = scheme.primary)
    }
}

@Composable
internal fun AccountProfileScreen(
    user: AppUserEntity,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    onOpenAdmin: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val palette = rememberAuraProfilePalette()
    val motionEnabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }.getOrDefault(true)
    }

    val name = user.displayName?.takeIf(String::isNotBlank)
        ?: user.email?.substringBefore('@')?.takeIf(String::isNotBlank)
        ?: "Aura user"
    val email = user.email?.takeIf(String::isNotBlank)
    val roleLabel = user.role.replaceFirstChar { it.uppercase() }
    val statusLabel = user.status.replaceFirstChar { it.uppercase() }
    val isActive = user.status.equals("active", ignoreCase = true)
    val isAdmin = user.role.equals("admin", ignoreCase = true)

    val createdText = remember(user.createdAt, context) {
        user.createdAt.takeIf { it > 0L }?.let {
            DateFormat.getMediumDateFormat(context).format(Date(it))
        }
    }
    val lastSignInText = remember(user.lastSignInAt, context) {
        user.lastSignInAt.takeIf { it > 0L }?.let { ts ->
            val date = DateFormat.getMediumDateFormat(context).format(Date(ts))
            val time = DateFormat.getTimeFormat(context).format(Date(ts))
            "$date · $time"
        }
    }
    val dailyLimitText = remember(user.dailyLimitTokens) {
        user.dailyLimitTokens?.takeIf { it >= 0L }?.let {
            NumberFormat.getIntegerInstance().format(it)
        }
    }
    val hasExtraDetails = createdText != null || lastSignInText != null || dailyLimitText != null

    var emailCopied by remember { mutableStateOf(false) }
    LaunchedEffect(emailCopied) {
        if (emailCopied) {
            delay(1500)
            emailCopied = false
        }
    }

    val entrance = remember { Animatable(if (motionEnabled) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (motionEnabled) {
            entrance.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
        }
    }

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Top navigation header
        ProfileTopBar(
            palette = palette,
            onBack = onBack,
        )
        HorizontalDivider(thickness = 1.dp, color = palette.border)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .padding(top = 20.dp, bottom = 32.dp)
                    .graphicsLayer {
                        val p = entrance.value
                        alpha = 0.2f + 0.8f * p
                        translationY = (1f - p) * 18.dp.toPx()
                    },
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Main profile hero card
                ProfileHeroCard(
                    photoUrl = user.photoUrl,
                    name = name,
                    email = email,
                    palette = palette,
                )

                // Live 3-Bucket Token Wallet Card (target for "View My Tokens" deep link)
                ProfileTokenWalletCard(
                    userId = user.userId,
                    palette = palette,
                )

                // Account Information section
                if (email != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ProfileSectionHeading(
                            text = stringResource(R.string.auth_account_info_heading),
                            palette = palette,
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.card,
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ProfileIconBadge(
                                    iconRes = R.drawable.ic_pf_mail,
                                    tint = palette.primaryBlue,
                                    container = palette.blueTint,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.auth_email_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.textMuted,
                                    )
                                    Text(
                                        text = email,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(email))
                                        emailCopied = true
                                    },
                                    modifier = Modifier.testTag("profile_copy_email_button"),
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            if (emailCopied) R.drawable.ic_cv_check_double
                                            else R.drawable.ic_cv_copy,
                                        ),
                                        contentDescription = stringResource(
                                            if (emailCopied) R.string.auth_email_copied
                                            else R.string.auth_copy_email,
                                        ),
                                        tint = if (emailCopied) palette.activeGreen else palette.textSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Account Role and Account Status cards (responsive 2-column / stacked)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val twoColumns = maxWidth >= 320.dp
                    val roleTint = if (isAdmin) palette.primaryBlue else palette.cyanAccent
                    val roleBg = if (isAdmin) palette.blueTint else palette.cyanAccent.copy(alpha = 0.12f)
                    val statusTint = if (isActive) palette.activeGreen else palette.danger
                    val statusBg = if (isActive) palette.activeGreenTint else palette.dangerTint

                    if (twoColumns) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ProfileMetricCard(
                                iconRes = R.drawable.ic_pf_badge_check,
                                label = stringResource(R.string.auth_role_label),
                                value = roleLabel,
                                accentTint = roleTint,
                                accentBackground = roleBg,
                                palette = palette,
                                showStatusDot = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                            ProfileMetricCard(
                                iconRes = R.drawable.ic_cv_shield,
                                label = stringResource(R.string.auth_status_label),
                                value = statusLabel,
                                accentTint = statusTint,
                                accentBackground = statusBg,
                                palette = palette,
                                showStatusDot = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ProfileMetricCard(
                                iconRes = R.drawable.ic_pf_badge_check,
                                label = stringResource(R.string.auth_role_label),
                                value = roleLabel,
                                accentTint = roleTint,
                                accentBackground = roleBg,
                                palette = palette,
                                showStatusDot = false,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ProfileMetricCard(
                                iconRes = R.drawable.ic_cv_shield,
                                label = stringResource(R.string.auth_status_label),
                                value = statusLabel,
                                accentTint = statusTint,
                                accentBackground = statusBg,
                                palette = palette,
                                showStatusDot = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // Additional real account details (shown only when real fields exist)
                if (hasExtraDetails) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ProfileSectionHeading(
                            text = stringResource(R.string.auth_account_details_heading),
                            palette = palette,
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.card,
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                var needsDivider = false
                                createdText?.let { value ->
                                    ProfileDetailRow(
                                        iconRes = R.drawable.ic_pf_calendar,
                                        label = stringResource(R.string.auth_member_since),
                                        value = value,
                                        palette = palette,
                                    )
                                    needsDivider = true
                                }
                                lastSignInText?.let { value ->
                                    if (needsDivider) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            thickness = 1.dp,
                                            color = palette.border,
                                        )
                                    }
                                    ProfileDetailRow(
                                        iconRes = R.drawable.ic_nav_clock,
                                        label = stringResource(R.string.auth_last_sign_in),
                                        value = value,
                                        palette = palette,
                                    )
                                    needsDivider = true
                                }
                                dailyLimitText?.let { value ->
                                    if (needsDivider) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            thickness = 1.dp,
                                            color = palette.border,
                                        )
                                    }
                                    ProfileDetailRow(
                                        iconRes = R.drawable.ic_cv_gauge,
                                        label = stringResource(R.string.auth_daily_limit),
                                        value = value,
                                        palette = palette,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAdmin),
                    color = palette.card,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, palette.border),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_cv_shield),
                            contentDescription = null,
                            tint = palette.primaryBlue,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Admin access", fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                            Text(
                                "Open the secure console or accept an invitation",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                // Sign-out button
                ProfileSignOutButton(
                    palette = palette,
                    motionEnabled = motionEnabled,
                    onClick = onSignOut,
                )
            }
        }
    }
}

@Composable
private fun ProfileTopBar(
    palette: AuraProfilePalette,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("profile_back_button"),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_pf_arrow_left),
                contentDescription = stringResource(R.string.settings_action_back),
                tint = palette.textPrimary,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = stringResource(R.string.auth_profile_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .padding(end = 8.dp)
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.blueTint)
                .border(1.dp, palette.primaryBlue.copy(alpha = 0.28f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_nav_profile),
                contentDescription = null,
                tint = palette.cyanAccent,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ProfileHeroCard(
    photoUrl: String?,
    name: String,
    email: String?,
    palette: AuraProfilePalette,
) {
    val heroShape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(heroShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(palette.heroStart, palette.heroEnd),
                ),
            )
            .border(
                width = 1.dp,
                color = palette.primaryBlue.copy(alpha = if (palette.isDark) 0.30f else 0.22f),
                shape = heroShape,
            ),
    ) {
        // Subtle ambient corner lighting
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 32.dp, y = (-32).dp)
                .size(140.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            palette.primaryBlue.copy(alpha = if (palette.isDark) 0.20f else 0.14f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Double-ring framed user avatar
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(palette.secondarySurface)
                    .border(2.dp, palette.primaryBlue.copy(alpha = 0.65f), CircleShape)
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                AccountAvatar(
                    photoUrl = photoUrl,
                    name = name,
                    size = 78.dp,
                )
            }

            Spacer(Modifier.width(18.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                // Compact Aura AI branding pill
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.blueTint)
                        .border(1.dp, palette.primaryBlue.copy(alpha = 0.28f), RoundedCornerShape(50))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.aura_logo),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape),
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.3.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = if (palette.isDark) palette.cyanAccent else palette.primaryBlue,
                        maxLines = 1,
                    )
                }

                Text(
                    text = name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                email?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileSectionHeading(
    text: String,
    palette: AuraProfilePalette,
) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp),
        fontWeight = FontWeight.SemiBold,
        color = palette.textMuted,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun ProfileIconBadge(
    @DrawableRes iconRes: Int,
    tint: Color,
    container: Color,
    size: Dp = 40.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun ProfileMetricCard(
    @DrawableRes iconRes: Int,
    label: String,
    value: String,
    accentTint: Color,
    accentBackground: Color,
    palette: AuraProfilePalette,
    showStatusDot: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProfileIconBadge(
                iconRes = iconRes,
                tint = accentTint,
                container = accentBackground,
                size = 38.dp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (showStatusDot) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(accentTint),
                        )
                    }
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileDetailRow(
    @DrawableRes iconRes: Int,
    label: String,
    value: String,
    palette: AuraProfilePalette,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.secondarySurface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProfileSignOutButton(
    palette: AuraProfilePalette,
    motionEnabled: Boolean,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && motionEnabled) 0.985f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "signOutPressScale",
    )
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(palette.dangerTint)
            .border(1.dp, palette.danger.copy(alpha = 0.38f), shape)
            .clickable(
                interactionSource = interactions,
                indication = ripple(color = palette.danger),
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("profile_sign_out_button"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_nav_logout),
                contentDescription = null,
                tint = palette.danger,
                modifier = Modifier.size(19.dp),
            )
            Text(
                text = stringResource(R.string.auth_sign_out),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = palette.danger,
            )
        }
    }
}

private suspend fun loadAccountAvatar(photoUrl: String): Bitmap? = withContext(Dispatchers.IO) {
    if (!photoUrl.startsWith("https://", ignoreCase = true)) return@withContext null
    val connection = try {
        URL(photoUrl).openConnection() as? HttpURLConnection
    } catch (_: Exception) {
        null
    } ?: return@withContext null
    try {
        connection.connectTimeout = 4_000
        connection.readTimeout = 4_000
        connection.instanceFollowRedirects = false
        if (connection.responseCode != HttpURLConnection.HTTP_OK ||
            !connection.url.protocol.equals("https", ignoreCase = true) ||
            connection.contentLengthLong > MAX_AVATAR_BYTES
        ) return@withContext null
        val bytes = ByteArrayOutputStream().use { output ->
            connection.inputStream.use { input ->
                val buffer = ByteArray(8_192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_AVATAR_BYTES) return@withContext null
                    output.write(buffer, 0, count)
                }
            }
            output.toByteArray()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 512) sample *= 2
        BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
            },
        )
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } finally {
        connection.disconnect()
    }
}

private const val MAX_AVATAR_BYTES = 4 * 1024 * 1024

@Composable
private fun ProfileTokenWalletCard(
    userId: String,
    palette: AuraProfilePalette,
) {
    val tokenRepo = remember { Shabaz.aura.ai.data.cloud.AuraTokenCloudRepository() }
    val wallet by remember(userId) { tokenRepo.observeWallet(userId) }
        .collectAsStateWithLifecycle(initialValue = Shabaz.aura.ai.data.cloud.TokenWallet())

    val effectiveBonus = wallet.effectiveBonus()
    val totalAvailable = wallet.totalAvailable()
    val freeBlue = palette.primaryBlue
    val bonusAmber = LocalStatusColors.current.warning
    val paidGreen = palette.activeGreen
    val resetCountdown = tokenResetCountdownText(wallet.nextResetAt)
    val resetText = if (resetCountdown == "Ready to reset") {
        "$resetCountdown (${Shabaz.aura.ai.data.cloud.AuraTokenPolicy.format(wallet.freeAllowance)} / 24h)"
    } else {
        resetCountdown
    }
    val bonusExpiryText = wallet.bonusExpiresAt?.takeIf { it > 0L }?.let { exp ->
        "Exp. ${java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(Date(exp))}"
    } ?: "Promotional"

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ProfileSectionHeading(
            text = "Token Wallet",
            palette = palette,
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.card,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("profile_token_wallet_card"),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "TOTAL AVAILABLE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.textMuted,
                        )
                        Text(
                            text = "${Shabaz.aura.ai.data.cloud.AuraTokenPolicy.format(totalAvailable)} tokens",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.textPrimary,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = paidGreen.copy(alpha = 0.14f),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_token_gift),
                            contentDescription = "Token wallet",
                            tint = paidGreen,
                            modifier = Modifier.padding(10.dp).size(20.dp),
                        )
                    }
                }

                // Daily Free Progress Section
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Daily Free",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = freeBlue,
                        )
                        Text(
                            text = "${Shabaz.aura.ai.data.cloud.AuraTokenPolicy.format(wallet.freeRemaining)} / ${Shabaz.aura.ai.data.cloud.AuraTokenPolicy.format(wallet.freeAllowance)}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                        )
                    }
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { wallet.freeFractionRemaining },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = freeBlue,
                        trackColor = freeBlue.copy(alpha = 0.16f),
                    )
                    Text(
                        text = resetText,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                    )
                }

                // Bonus & Paid Buckets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ProfileWalletBucketTile(
                        label = "Bonus Tokens",
                        amount = Shabaz.aura.ai.data.cloud.AuraTokenPolicy.format(effectiveBonus),
                        hint = bonusExpiryText,
                        accent = bonusAmber,
                        palette = palette,
                        modifier = Modifier.weight(1f),
                    )
                    ProfileWalletBucketTile(
                        label = "Paid Tokens",
                        amount = Shabaz.aura.ai.data.cloud.AuraTokenPolicy.format(wallet.paidBalance),
                        hint = "Never expires",
                        accent = paidGreen,
                        palette = palette,
                        modifier = Modifier.weight(1f),
                    )
                }
                ProfileWalletBucketTile(
                    label = "Referral Tokens",
                    amount = Shabaz.aura.ai.data.cloud.AuraTokenPolicy.format(wallet.referralBalance),
                    hint = "Never expires · Earned ${Shabaz.aura.ai.data.cloud.AuraTokenPolicy.format(wallet.totalReferralGranted)}",
                    accent = palette.cyanAccent,
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "Used in order: Daily Free → Referral → Bonus → Paid",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted,
                )
            }
        }
    }
}

@Composable
private fun ProfileWalletBucketTile(
    label: String,
    amount: String,
    hint: String,
    accent: Color,
    palette: AuraProfilePalette,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
            Text(
                text = amount,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

