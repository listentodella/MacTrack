# Interface languages

DroidPad uses Android's built-in resource localization. No additional i18n
library is required. The interface follows the system language by default.
English is the fallback; Simplified Chinese uses the `zh-Hans` script qualifier,
including Chinese configurations for mainland China and Singapore.

On Android 13 or later, **Settings → Language → Choose app language** opens
Android's per-app language settings. Older Android versions follow the system
language. Android handles activity recreation when the language changes.
The help page initially follows the app language and also offers its own
language selector. Its English and Simplified Chinese articles share the same
resource-backed structure; the pre-existing additional help translations remain
available from that selector.

Localized areas include connection and pairing screens, onboarding, settings,
touch-area controls, shortcuts, keyboard explanations, mouse-mode instructions,
recent-device UI, notifications, common Bluetooth errors and help. Product
names, standard key symbols, HID key codes, preference keys, Bluetooth device
names and diagnostic logs are not translated. Changing the UI language does
not change the Mac input source or provide a Chinese input method.

## Resource layout

- `app/src/main/res/values/`: default English strings and help step arrays.
- `app/src/main/res/values-b+zh+Hans/`: Simplified Chinese equivalents.
- `app/src/main/res/xml/locales_config.xml`: languages shown by Android's app
  language selector.

Use `stringResource(R.string.name)` in Compose UI and `context.getString(...)`
in callbacks or services. Resolve accessibility text before entering a
non-composable semantics callback. Use numbered placeholders such as `%1$s`
and `%2$d` for dynamic text, rather than concatenating translated fragments.
Keep the same placeholder types and array lengths in every translation.
Keep preference/enum identifiers stable and translate only their labels.

To add a language, create a resource directory for that language, translate the
resource files, and add the supported locale to `locales_config.xml`. Android
falls back to `values` for missing translations. Translate the help strings and
arrays together; do not substitute only the help title.

Before shipping, build the app, compare resource keys/placeholders/array lengths,
and check English and the new language on both narrow and wide screens. Check
the app-language selector on Android 13+ and the system-language behavior on
earlier versions. Verify pairing messages, notification text, formatted device
names, the settings page, region editing and help. Device Bluetooth names and
stored preferences should remain unchanged.
