package Shabaz.aura.ai.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import Shabaz.aura.ai.R
import Shabaz.aura.ai.ui.common.RadioButton

@Composable
internal fun LanguageSection() {
    val locales = AppCompatDelegate.getApplicationLocales()
    val selected = selectedAppLanguageTag(locales[0])
    val languages = listOf(
        "" to R.string.settings_language_system,
        "en" to R.string.settings_language_english,
        "zh-CN" to R.string.settings_language_chinese,
        "zh-Hant" to R.string.settings_language_traditional_chinese,
        "ru" to R.string.settings_language_russian,
        "ar" to R.string.settings_language_arabic,
        "fa" to R.string.settings_language_persian,
        "pt-BR" to R.string.settings_language_portuguese,
        "de" to R.string.settings_language_german,
        "es" to R.string.settings_language_spanish,
        "ja" to R.string.settings_language_japanese,
        "id" to R.string.settings_language_indonesian,
        "si" to R.string.settings_language_sinhala,
        "vi" to R.string.settings_language_vietnamese,
        "tr" to R.string.settings_language_turkish,
        "ms" to R.string.settings_language_malay,
        "th" to R.string.settings_language_thai,
        "fr" to R.string.settings_language_french,
        "hi" to R.string.settings_language_hindi,
        "ko" to R.string.settings_language_korean,
        "ta" to R.string.settings_language_tamil,
        "bn" to R.string.settings_language_bengali,
        "fil" to R.string.settings_language_filipino,
    )

    SettingsPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.selectableGroup()) {
            languages.forEachIndexed { index, (tag, title) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        .selectable(
                            selected = tag == selected,
                            role = Role.RadioButton,
                            onClick = {
                                if (tag != selected) {
                                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                                }
                            },
                        ).padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                        if (tag.isEmpty()) {
                            Text(
                                stringResource(R.string.settings_language_system_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    RadioButton(selected = tag == selected, onClick = null)
                }
                if (index < languages.lastIndex) HorizontalDivider(
                    Modifier.padding(horizontal = 16.dp),
                    color = Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens.current.divider,
                )
            }
        }
    }
}
