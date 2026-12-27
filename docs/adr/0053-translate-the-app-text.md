# 0053. The app's own text in 27 languages, following Android's

- Status: accepted (extends ADR 0022, 0042, 0052)
- Date: 2026-12-27

## Context and Problem Statement

The app's own text (the gear's editor, the About & licenses screen, the icon shortcut) was only in English. Players
should see it in their language. The game's text belongs to the game, which we never modify, so it is out of scope.

## Decision Outcome

Android string resources, one file per language. The choices below are the user's.

- **Languages**: English (default), ar, be, ca, cs, de, el, es, fr, hu, ia, in (Indonesian), it, ja, ko, lt, ms, nl, pl,
  pt (European), pt-BR, ru, th, tr, uk, zh (Simplified), zh-Hant (Traditional). Android 7+ doesn't show Simplified text
  to readers of Traditional Chinese, who would otherwise get English.
- **The language is Android's.** No picker in the app, and no list for Android 13's per-app languages.
- **Legal text stays in English**: the notice on the About screen, the license texts, and the project descriptions in
  `licenses.json`. The FSF doesn't approve translations of the GPL as legally binding.
- **A string without a translation shows in English**: Lint's `MissingTranslation` is off, so a new string doesn't need 26
  translations at once. Wrong placeholders and unknown strings still fail the build.
- **Right-to-left** (`supportsRtl`) mirrors the dialogs, the panel and the About screen in Arabic. The touch pad draws at
  absolute positions, so it stays as it is.
- **Key names** printed on keyboards (Enter, Shift, …) aren't translated; "Space", "(left)" and "(right)" are.

- **Checked once in all 26** at 360 dp wide, by screenshots. A long "Default (…)" label pushes the key picker's buttons out of
  view, so it must stay short. Arabic wraps inserted names in Unicode isolates (`\u2068…\u2069`), or the order breaks.

`GameActivity` handles language changes itself, so the game keeps running. It isn't recreated, so the editor builds its
panel each time it opens.

### Consequences

- Good: no new code to choose a language, and a new language is one file.
- Bad: a missing translation goes unnoticed by the build.
- Bad: Claude wrote the translations; native speakers haven't reviewed them.
- Note: "OK" and "Cancel" are Android's own strings. In a language Android itself lacks (Interlingua), they appear in
  another one, and Android's Settings may not offer that language at all.

## More Information

`tests/e2e/test_languages.py` covers pt-BR and Arabic, changing the language while the game runs. `SetLocale.java` calls
Android's own `LocalePicker`, which avoids restarting the emulator's Android.
