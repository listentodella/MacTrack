package com.dps.droidpadmacos.help

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import com.dps.droidpadmacos.R
import java.util.Locale

/** Resolve the same help structure with Android resources in the selected language. */
internal object LocalizedHelp {
    fun content(context: Context, language: HelpStrings.Language): HelpStrings.HelpContent {
        val locale =
            Locale.forLanguageTag(if (language == HelpStrings.Language.CHINESE) "zh-Hans" else "en")
        val configuration =
            Configuration(context.resources.configuration).apply { setLocale(locale) }
        val localized = context.createConfigurationContext(configuration)
        fun s(@StringRes id: Int) = localized.getString(id)
        fun item(@StringRes title: Int, @StringRes description: Int, @ArrayRes steps: Int) =
            HelpStrings.HelpItem(
                s(title),
                s(description),
                localized.resources.getStringArray(steps).toList(),
            )
        return HelpStrings.HelpContent(
            s(R.string.help_title),
            listOf(
                HelpStrings.HelpSection(
                    s(R.string.help_start),
                    "🚀",
                    listOf(
                        item(
                            R.string.help_requirements_title,
                            R.string.help_requirements_description,
                            R.array.help_requirements_steps,
                        ),
                        item(
                            R.string.help_pair_title,
                            R.string.help_pair_description,
                            R.array.help_pair_steps,
                        ),
                    ),
                ),
                HelpStrings.HelpSection(
                    s(R.string.help_area),
                    "▣",
                    listOf(
                        item(
                            R.string.help_placement_title,
                            R.string.help_placement_description,
                            R.array.help_placement_steps,
                        ),
                        item(
                            R.string.help_palm_title,
                            R.string.help_palm_description,
                            R.array.help_palm_steps,
                        ),
                    ),
                ),
                HelpStrings.HelpSection(
                    s(R.string.help_gestures),
                    "🖐️",
                    listOf(
                        item(
                            R.string.help_basic_title,
                            R.string.help_basic_description,
                            R.array.help_basic_steps,
                        ),
                        item(
                            R.string.help_browser_title,
                            R.string.help_browser_description,
                            R.array.help_browser_steps,
                        ),
                    ),
                ),
                HelpStrings.HelpSection(
                    s(R.string.help_power),
                    "⚡",
                    listOf(
                        item(
                            R.string.help_idle_title,
                            R.string.help_idle_description,
                            R.array.help_idle_steps,
                        ),
                        item(
                            R.string.help_brightness_title,
                            R.string.help_brightness_description,
                            R.array.help_brightness_steps,
                        ),
                    ),
                ),
                HelpStrings.HelpSection(
                    s(R.string.help_keyboard),
                    "⌨️",
                    listOf(
                        item(
                            R.string.help_shortcuts_title,
                            R.string.help_shortcuts_description,
                            R.array.help_shortcuts_steps,
                        )
                    ),
                ),
                HelpStrings.HelpSection(
                    s(R.string.help_mouse),
                    "📱",
                    listOf(
                        item(
                            R.string.help_sensor_title,
                            R.string.help_sensor_description,
                            R.array.help_sensor_steps,
                        )
                    ),
                ),
                HelpStrings.HelpSection(
                    s(R.string.help_troubleshoot),
                    "🔧",
                    listOf(
                        item(
                            R.string.help_connection_title,
                            R.string.help_connection_description,
                            R.array.help_connection_steps,
                        ),
                        item(
                            R.string.help_touch_title,
                            R.string.help_touch_description,
                            R.array.help_touch_steps,
                        ),
                    ),
                ),
                HelpStrings.HelpSection(
                    s(R.string.help_language),
                    "🌐",
                    listOf(
                        item(
                            R.string.help_locale_title,
                            R.string.help_locale_description,
                            R.array.help_locale_steps,
                        )
                    ),
                ),
            ),
        )
    }
}
