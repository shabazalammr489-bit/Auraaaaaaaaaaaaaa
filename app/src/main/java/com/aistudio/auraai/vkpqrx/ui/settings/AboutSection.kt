package Shabaz.aura.ai.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import Shabaz.aura.ai.R

private const val AURA_COMMUNITY_URL = "https://t.me/AuraOfficiaI"

@Composable
internal fun AboutSection(
    onOpenPrivacyPolicy: () -> Unit,
    onOpenTermsOfService: () -> Unit,
) {
    val context = LocalContext.current
    val version = remember(context) { appVersionLabel(context) }
    val packageName = remember(context) { context.packageName }
    val colors = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AnimatedVisibility(
            visible = true,
            enter = fadeIn() + expandVertically() + slideInVertically { it / 12 },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(8.dp, RoundedCornerShape(28.dp))
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    colors.primaryContainer,
                                    colors.tertiaryContainer,
                                    colors.secondaryContainer,
                                ),
                            ),
                        )
                        .padding(22.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.aura_logo),
                            contentDescription = stringResource(R.string.about_aura_logo_description),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(76.dp)
                                .shadow(6.dp, RoundedCornerShape(24.dp))
                                .clip(RoundedCornerShape(24.dp)),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.onPrimaryContainer,
                            )
                            Text(
                                stringResource(R.string.about_tagline),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onPrimaryContainer,
                            )
                            Text(
                                stringResource(R.string.about_description),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onPrimaryContainer,
                            )
                        }
                    }
                }

                AboutInfoCard(
                    icon = Icons.Rounded.AutoAwesome,
                    title = stringResource(R.string.about_about_aura_title),
                    body = stringResource(R.string.about_about_aura_body),
                )
                AboutInfoCard(
                    icon = Icons.Rounded.Person,
                    title = stringResource(R.string.about_founder_title),
                    subtitle = stringResource(R.string.about_founder_role),
                    body = stringResource(R.string.about_founder_body),
                )
                AboutInfoCard(
                    icon = Icons.Rounded.Flag,
                    title = stringResource(R.string.about_mission_title),
                    body = stringResource(R.string.about_mission_body),
                )
                AboutInfoCard(
                    icon = Icons.Rounded.Visibility,
                    title = stringResource(R.string.about_vision_title),
                    body = stringResource(R.string.about_vision_body),
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surfaceContainerLow,
                    tonalElevation = 2.dp,
                    shadowElevation = 3.dp,
                    border = BorderStroke(1.dp, Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens.current.border),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = colors.primaryContainer,
                                modifier = Modifier.size(42.dp),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    tint = colors.onPrimaryContainer,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    stringResource(R.string.about_community_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    stringResource(R.string.about_community_description),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        Button(
                            onClick = {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AURA_COMMUNITY_URL)))
                                } catch (_: ActivityNotFoundException) {
                                    android.widget.Toast.makeText(
                                        context,
                                        R.string.about_community_unavailable,
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.about_join_community))
                        }
                    }
                }

                AboutInfoCard(
                    icon = Icons.Outlined.PrivacyTip,
                    title = stringResource(R.string.about_privacy_title),
                    body = stringResource(R.string.about_privacy_description),
                    onClick = onOpenPrivacyPolicy,
                )
                AboutInfoCard(
                    icon = Icons.Outlined.Description,
                    title = stringResource(R.string.about_terms_title),
                    body = stringResource(R.string.about_terms_description),
                    onClick = onOpenTermsOfService,
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    border = BorderStroke(1.dp, Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens.current.border),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            stringResource(R.string.about_app_information),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        AppInfoRow(stringResource(R.string.about_app_name), stringResource(R.string.app_name))
                        AppInfoRow(stringResource(R.string.about_version), version)
                        AppInfoRow(stringResource(R.string.about_package_name), packageName)
                        AppInfoRow(stringResource(R.string.about_developer), stringResource(R.string.about_founder_name))
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutInfoCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .animateContentSize(),
        shape = shape,
        color = colors.surfaceContainerLow,
        tonalElevation = 2.dp,
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens.current.border),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.secondaryContainer,
                modifier = Modifier.size(42.dp),
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = colors.onSecondaryContainer,
                    modifier = Modifier.padding(10.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                subtitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                    )
                }
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AppInfoRow(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.weight(0.9f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
            modifier = Modifier.weight(1.1f),
        )
    }
}
