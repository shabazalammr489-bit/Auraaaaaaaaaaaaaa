package Shabaz.aura.ai.ui.auth

import android.app.Activity
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.db.AppUserEntity
import Shabaz.aura.ai.ui.theme.LocalAuraPopupPalette
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class LoginVisualPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val cardBg: Color,
    val cardBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val pillBg: Color,
    val pillBorder: Color,
    val pillText: Color,
    val heroFrameTop: Color,
    val heroFrameBottom: Color,
    val primaryBlue: Color,
    val cyan: Color,
    val errorBg: Color,
    val errorBorder: Color,
    val errorText: Color,
)

private val LightLoginPalette = LoginVisualPalette(
    isDark = false,
    bgTop = Color(0xFFFFFFFF),
    bgBottom = Color(0xFFF7F9FC),
    cardBg = Color(0xFFFFFFFF),
    cardBorder = Color(0xFFCBD5E1),
    textPrimary = Color(0xFF05070A),
    textSecondary = Color(0xFF14181F),
    textMuted = Color(0xFF232933),
    pillBg = Color(0xFFEBF2FF),
    pillBorder = Color(0xFFBFDBFE),
    pillText = Color(0xFF1D4ED8),
    heroFrameTop = Color(0xFF0C1838),
    heroFrameBottom = Color(0xFF103468),
    primaryBlue = Color(0xFF2563EB),
    cyan = Color(0xFF0891B2),
    errorBg = Color(0xFFFEF2F2),
    errorBorder = Color(0xFFFECACA),
    errorText = Color(0xFFB91C1C),
)

private val DarkLoginPalette = LoginVisualPalette(
    isDark = true,
    bgTop = Color(0xFF0B0F14),
    bgBottom = Color(0xFF111820),
    cardBg = Color(0xFF151D27),
    cardBorder = Color(0xFF2B3746),
    textPrimary = Color(0xFFF5F7FB),
    textSecondary = Color(0xFFC1CBD8),
    textMuted = Color(0xFFA0AEC0),
    pillBg = Color(0xFF132540),
    pillBorder = Color(0xFF264770),
    pillText = Color(0xFF7DD3FC),
    heroFrameTop = Color(0xFF0D1D42),
    heroFrameBottom = Color(0xFF0E3A66),
    primaryBlue = Color(0xFF60A5FA),
    cyan = Color(0xFF22D3EE),
    errorBg = Color(0xFF2B1420),
    errorBorder = Color(0xFF7F1D1D),
    errorText = Color(0xFFFECACA),
)

private val FeatureCyan = Color(0xFF0891B2)
private val FeatureViolet = Color(0xFF7C3AED)
private val FeatureBlue = Color(0xFF2563EB)
private val FeatureEmerald = Color(0xFF059669)
private val FeatureAmber = Color(0xFFD97706)
private val FeatureRose = Color(0xFFE11D48)

private val FeatureCyanDark = Color(0xFF22D3EE)
private val FeatureVioletDark = Color(0xFFA78BFA)
private val FeatureBlueDark = Color(0xFF60A5FA)
private val FeatureEmeraldDark = Color(0xFF34D399)
private val FeatureAmberDark = Color(0xFFFBBF24)
private val FeatureRoseDark = Color(0xFFFB7185)

private data class LoginFeature(
    val title: String,
    val description: String,
    @DrawableRes val iconRes: Int,
    val lightAccent: Color,
    val darkAccent: Color,
)

private val loginFeatures = listOf(
    LoginFeature(
        title = "Smart Chat",
        description = "Natural AI conversations and helpful answers.",
        iconRes = R.drawable.ic_login_sparkles,
        lightAccent = FeatureCyan,
        darkAccent = FeatureCyanDark,
    ),
    LoginFeature(
        title = "Vision & Documents",
        description = "Understand images, PDFs and files.",
        iconRes = R.drawable.ic_login_vision,
        lightAccent = FeatureViolet,
        darkAccent = FeatureVioletDark,
    ),
    LoginFeature(
        title = "Code & Apps",
        description = "Write, understand and improve code.",
        iconRes = R.drawable.ic_login_code,
        lightAccent = FeatureBlue,
        darkAccent = FeatureBlueDark,
    ),
    LoginFeature(
        title = "Deep Thinking",
        description = "Solve complex problems with detailed reasoning.",
        iconRes = R.drawable.ic_login_brain,
        lightAccent = FeatureEmerald,
        darkAccent = FeatureEmeraldDark,
    ),
    LoginFeature(
        title = "Aura Flash",
        description = "Fast AI responses powered by the Aura Flash model.",
        iconRes = R.drawable.ic_login_bolt,
        lightAccent = FeatureAmber,
        darkAccent = FeatureAmberDark,
    ),
    LoginFeature(
        title = "Live Tools",
        description = "Access supported tools and connected capabilities.",
        iconRes = R.drawable.ic_login_tools,
        lightAccent = FeatureRose,
        darkAccent = FeatureRoseDark,
    ),
)

@Composable
fun LoginScreen(onSignedIn: (AppUserEntity) -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as Shabaz.aura.ai.HarnessApp
    val auth = app.container.auth
    val scope = rememberCoroutineScope()
    val popupPalette = LocalAuraPopupPalette.current
    val palette = if (popupPalette.isDark) DarkLoginPalette else LightLoginPalette

    val motionEnabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }.getOrDefault(true)
    }

    var signInError by remember { mutableStateOf<String?>(null) }
    var signingIn by remember { mutableStateOf(false) }

    val gsc = remember {
        GoogleSignIn.getClient(
            context,
            GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(context.getString(R.string.default_web_client_id))
                .requestEmail()
                .build(),
        )
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.data == null) {
            showLoginError(
                if (result.resultCode == Activity.RESULT_CANCELED) {
                    googleSignInMessage(12501, wasCancelled = true)
                } else {
                    "Sign-in was interrupted. Please try again."
                },
                onError,
            ) { signInError = it }
            return@rememberLauncherForActivityResult
        }
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            val account = task.getResult(ApiException::class.java)
            val token = account.idToken
            if (token.isNullOrBlank()) {
                showLoginError(
                    "Unable to complete Google sign-in right now. Please try again.",
                    onError,
                ) { signInError = it }
                return@rememberLauncherForActivityResult
            }
            scope.launch {
                signingIn = true
                signInError = null
                try {
                    onSignedIn(auth.signInWithGoogleIdToken(token))
                } catch (e: Exception) {
                    val message = friendlyAuthError(e.message)
                    showLoginError(message, onError) { signInError = it }
                } finally {
                    signingIn = false
                }
            }
        } catch (e: ApiException) {
            val message = googleSignInMessage(e.statusCode, result.resultCode == Activity.RESULT_CANCELED)
            showLoginError(message, onError) { signInError = it }
        } catch (e: Exception) {
            showLoginError(
                "Google sign-in could not start. Please make sure Google Play services is up to date.",
                onError,
            ) { signInError = it }
        }
    }

    // Subtle entrance & ambient animations
    val heroEntrance = remember { Animatable(if (motionEnabled) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (motionEnabled) {
            heroEntrance.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
            )
        }
    }

    val motion = rememberInfiniteTransition(label = "aura-login-ambient")
    val glowPulse by motion.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(tween(2800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "logo-glow-pulse",
    )
    val glowAlpha by motion.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.42f,
        animationSpec = infiniteRepeatable(tween(2800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "logo-glow-alpha",
    )
    val ringRotation by motion.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(16_000, easing = LinearEasing), RepeatMode.Restart),
        label = "logo-ring-rotation",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to palette.bgTop,
                    0.52f to palette.bgTop,
                    1f to palette.bgBottom,
                ),
            ),
    ) {
        // Subtle atmospheric accents in top corners (airy in Light, moody in Dark)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val orbOpacity = if (palette.isDark) 0.26f else 0.11f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.primaryBlue.copy(alpha = orbOpacity), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.08f),
                    radius = w * 0.85f,
                ),
                radius = w * 0.85f,
                center = Offset(w * 0.5f, h * 0.08f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.cyan.copy(alpha = orbOpacity * 0.85f), Color.Transparent),
                    center = Offset(w * 0.90f, h * 0.30f),
                    radius = w * 0.55f,
                ),
                radius = w * 0.55f,
                center = Offset(w * 0.90f, h * 0.30f),
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            val minScreenHeight = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = minScreenHeight)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // ---------------- Top Hero Section ----------------
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .graphicsLayer {
                            val p = heroEntrance.value
                            alpha = 0.25f + 0.75f * p
                            translationY = (1f - p) * 18.dp.toPx()
                        },
                ) {
                    // Branding Pill
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = palette.pillBg,
                        border = BorderStroke(1.dp, palette.pillBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(palette.cyan.copy(alpha = if (motionEnabled) glowAlpha else 0.3f)),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(6.5.dp)
                                        .clip(CircleShape)
                                        .background(palette.cyan),
                                )
                            }
                            Text(
                                text = "AURA AI WORKSPACE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.pillText,
                                letterSpacing = 1.2.sp,
                            )
                        }
                    }

                    Spacer(Modifier.height(22.dp))

                    // Dark navy/blue showcase halo with actual official Aura logo asset
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(128.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(122.dp)
                                .graphicsLayer {
                                    if (motionEnabled) {
                                        scaleX = glowPulse
                                        scaleY = glowPulse
                                        alpha = glowAlpha + 0.14f
                                    } else {
                                        alpha = 0.35f
                                    }
                                }
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            palette.primaryBlue.copy(alpha = 0.55f),
                                            palette.cyan.copy(alpha = 0.25f),
                                            Color.Transparent,
                                        ),
                                    ),
                                    CircleShape,
                                ),
                        )
                        // Outer rotating blue/cyan ring
                        Canvas(
                            modifier = Modifier
                                .size(110.dp)
                                .graphicsLayer { if (motionEnabled) rotationZ = ringRotation },
                        ) {
                            drawArc(
                                brush = Brush.sweepGradient(
                                    listOf(
                                        Color.Transparent,
                                        palette.cyan.copy(alpha = 0.9f),
                                        palette.primaryBlue.copy(alpha = 0.95f),
                                        Color.Transparent,
                                    ),
                                ),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                            )
                        }
                        // Navy gradient frame around official Aura logo
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .shadow(
                                    elevation = if (palette.isDark) 20.dp else 16.dp,
                                    shape = CircleShape,
                                    ambientColor = palette.primaryBlue,
                                    spotColor = palette.cyan.copy(alpha = 0.65f),
                                )
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(palette.heroFrameTop, palette.heroFrameBottom),
                                    ),
                                )
                                .border(
                                    width = 1.5.dp,
                                    brush = Brush.linearGradient(
                                        listOf(palette.cyan.copy(alpha = 0.65f), palette.primaryBlue.copy(alpha = 0.55f)),
                                    ),
                                    shape = CircleShape,
                                )
                                .padding(4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(R.drawable.aura_logo),
                                contentDescription = "Aura AI logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape),
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    Text(
                        text = "Aura AI",
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 36.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.8).sp,
                        ),
                        color = palette.textPrimary,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(Modifier.height(6.dp))

                    Text(
                        text = "Think it. Build it. Ship it.",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryBlue,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        text = "Your intelligent workspace for chat, vision, documents, coding and productivity.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                        lineHeight = 21.sp,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }

                // ---------------- Feature Showcase (2x3 Grid) ----------------
                FeatureGrid(
                    palette = palette,
                    motionEnabled = motionEnabled,
                    modifier = Modifier.padding(vertical = 22.dp),
                )

                // ---------------- Bottom Sign-In Dock ----------------
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AnimatedVisibility(
                        visible = signInError != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = palette.errorBg,
                            contentColor = palette.errorText,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, palette.errorBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = palette.errorText,
                                    modifier = Modifier.size(18.dp).padding(top = 1.dp),
                                )
                                Text(
                                    text = signInError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    lineHeight = 18.sp,
                                )
                            }
                        }
                    }

                    // Official Google Sign-In button — always crisp white in both themes
                    val interactionSource = remember { MutableInteractionSource() }
                    val pressed by interactionSource.collectIsPressedAsState()
                    val btnScale by animateFloatAsState(
                        targetValue = if (pressed && !signingIn) 0.985f else 1f,
                        animationSpec = tween(durationMillis = 120),
                        label = "google-btn-scale",
                    )

                    Button(
                        onClick = {
                            if (!signingIn) {
                                signInError = null
                                try {
                                    launcher.launch(gsc.signInIntent)
                                } catch (e: Exception) {
                                    showLoginError(
                                        "Google sign-in could not start. Please try again shortly.",
                                        onError,
                                    ) { signInError = it }
                                }
                            }
                        },
                        enabled = !signingIn,
                        interactionSource = interactionSource,
                        shape = RoundedCornerShape(16.dp),
                        elevation = ButtonDefaults.buttonElevation(
                            defaultElevation = if (palette.isDark) 2.dp else 4.dp,
                            pressedElevation = 1.dp,
                        ),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF05070A),
                            disabledContainerColor = Color(0xFFF1F5F9),
                            disabledContentColor = Color(0xFF2B3442),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .graphicsLayer {
                                scaleX = btnScale
                                scaleY = btnScale
                            }
                            .border(
                                width = 1.dp,
                                color = if (palette.isDark) Color.White.copy(alpha = 0.18f) else Color(0xFFDDE5EF),
                                shape = RoundedCornerShape(16.dp),
                            )
                            .testTag("login_google_button"),
                    ) {
                        if (signingIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.2.dp,
                                color = Color(0xFF2563EB),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "Signing in…",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        } else {
                            Image(
                                painter = painterResource(R.drawable.google_mark),
                                contentDescription = "Google",
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "Continue with Google",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_login_shield),
                            contentDescription = null,
                            tint = if (palette.isDark) FeatureEmeraldDark else FeatureEmerald,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "Secure Google sign-in",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = palette.textSecondary,
                        )
                    }

                    Text(
                        text = "Built by Shabaz Alam",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                        letterSpacing = 0.3.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureGrid(
    palette: LoginVisualPalette,
    motionEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        loginFeatures.chunked(2).forEachIndexed { rowIndex, pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEachIndexed { colIndex, feature ->
                    val index = rowIndex * 2 + colIndex
                    val cardReveal = remember { Animatable(if (motionEnabled) 0f else 1f) }
                    LaunchedEffect(Unit) {
                        if (motionEnabled) {
                            delay(55L * index)
                            cardReveal.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
                        }
                    }
                    FeatureCard(
                        feature = feature,
                        palette = palette,
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer {
                                val p = cardReveal.value
                                alpha = p
                                translationY = (1f - p) * 14.dp.toPx()
                            },
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FeatureCard(
    feature: LoginFeature,
    palette: LoginVisualPalette,
    modifier: Modifier = Modifier,
) {
    val accent = if (palette.isDark) feature.darkAccent else feature.lightAccent
    val tintAlpha = if (palette.isDark) 0.16f else 0.10f
    val borderAlpha = if (palette.isDark) 0.28f else 0.22f

    Surface(
        modifier = modifier,
        color = palette.cardBg,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = if (palette.isDark) 0.dp else 1.5.dp,
        border = BorderStroke(
            width = 1.dp,
            color = palette.cardBorder,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accent.copy(alpha = if (palette.isDark) 0.08f else 0.04f),
                            Color.Transparent,
                        ),
                    ),
                )
                .padding(horizontal = 13.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accent.copy(alpha = tintAlpha))
                    .border(1.dp, accent.copy(alpha = borderAlpha), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(feature.iconRes),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(19.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = feature.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = feature.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun googleSignInMessage(statusCode: Int, wasCancelled: Boolean): String = when (statusCode) {
    12501 -> "Sign-in was cancelled. Tap Continue with Google when you're ready."
    7 -> "Connection temporarily unavailable. Please check your internet and try again."
    else -> if (wasCancelled) {
        "Sign-in was cancelled. Please try again."
    } else {
        "Something went wrong while signing in with Google. Please try again."
    }
}

private fun friendlyAuthError(raw: String?): String {
    val msg = raw.orEmpty()
    return when {
        msg.contains("registration is currently closed", ignoreCase = true) -> msg
        msg.contains("network", ignoreCase = true) || msg.contains("connection", ignoreCase = true) ->
            "Connection temporarily unavailable. Please check your internet and try again."
        msg.contains("firebase", ignoreCase = true) || msg.contains("oauth", ignoreCase = true) ||
            msg.contains("token", ignoreCase = true) || msg.contains("api", ignoreCase = true) ->
            "Aura couldn't complete sign-in right now. Please try again."
        msg.isNotBlank() -> msg
        else -> "Aura couldn't complete sign-in right now. Please try again."
    }
}

private inline fun showLoginError(message: String, onError: (String) -> Unit, setError: (String) -> Unit) {
    setError(message)
    onError(message)
}
