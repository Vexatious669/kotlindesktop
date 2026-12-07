# Interface localisation index

This is a working inventory of the Simplified Chinese preview, not a claim that any screen is completely translated. It is based on source inspection and targeted tests, not a complete manual tour of the running application. Update it as areas are translated and verified.

## How it works

- Interface strings use `UiText` and `uiText()` in `app\src\main\kotlin\me\enivzoy\anilife\app\ui\UiLanguage.kt`. The interface language is persisted independently of the English, Romaji or native anime-title preference.
- Chinese is experimental and enables local diagnostic logging under the existing experimental policy. The README describes the English recovery override.
- Keep stable identifiers, settings values, paths, filenames, titles, user data and provider data separate from translated display text. Do not translate arbitrary external messages by matching their English text. Dynamic app-generated messages should retain structured keys and arguments so they can be rendered again after a language switch.
- Preserve meaningful warnings, cancellation and destructive-operation wording. Check placeholders, singular/plural forms, accessible labels, empty/error states, narrow layouts and interactions in both languages.

## Finding and editing catalogue entries

`UiLanguage.kt` labels its groups in order: navigation and settings categories; command palette; Home; Browse and title preferences; shared controls; providers and inspectors; notifications; servers; player panels; Downloads; download configuration; upscale; Downloads feedback; Library; account list editor; profile connection and navigation; profile overview, statistics and activity; Accounts & sync settings; Schedule; and the language-preview warning. Search by key prefix (`SERVER_`, `PLAYER_`, `DOWNLOAD_`, `UPSCALE_`, `NOTICE_`, `PROVIDER_`, `LIBRARY_`, `ACCOUNT_` or `SCHEDULE_`) and check usages before changing shared wording. General keys such as `CANCEL`, `DONE`, `ALL`, `SUBTITLES` and `INSPECTOR_*` can be used in several places. Downloads feedback keys are a separate labelled block after upscale.

Each `UiText` entry contains the English baseline first and Simplified Chinese second. Keep an existing key and its intended meaning; add a distinct key when contexts require different wording. In Compose, use `uiText(UiText.KEY)` or `uiText(UiText.KEY, argument)`. These calls read the current interface language and recompose on change. For asynchronous results, keep a key and structured arguments in state, rather than a preformatted English string; `DownloadFeedback` in `DownloadsScreen.kt` is an example. External error details can remain verbatim.

Formatted keys use Java `String.format` syntax with `Locale.ROOT`: `%s` is an argument, `%1\$s` references the first argument explicitly (escape the dollar sign in Kotlin string literals), and `%%` represents a literal percent sign. Keep argument types and meaning consistent across both languages; positional placeholders permit word-order changes. Pass names and paths as arguments rather than treating them as format strings. Use separate keys for English singular/plural where necessary and test zero, one and multiple values. Never translate a saved enum value, filter key, URL, path or provider/anime name to change its display label.

## Coverage and remaining work

| Area | Source entry points | Known coverage and gaps |
| --- | --- | --- |
| Navigation and Home | `App.kt`, `HomeScreen.kt`, `HomeCategoryRow.kt` | Navigation and section headings are translated; inspect card metadata, dialogs and dynamic content. |
| Browse and detail | `BrowseScreen.kt`, `DetailScreen.kt`, `EpisodeSection.kt` | Browse headings and search are partly translated; detail, episode controls, mashup warnings and dialogs still contain English. |
| Watch and player | `AnimeWatchScreen.kt`, `PlayerScreen.kt`, `PlayerControlsScaffold.kt`, `PlayerPanels.kt`, `PipPlayerWindow.kt` | Player side panels are partly translated; watch selection, main playback controls, player messages and picture-in-picture require further work. Track names and source messages can come from external data. |
| Downloads and upscale | `DownloadsScreen.kt`, `DownloadConfigDialog.kt`, `UpscaleSelectionDialog.kt`, `UpscaleProgressTab.kt` | Downloads home, scan review, direct URL dialog, series views, download configuration and much of upscale UI are translated. Some queue and result/error messages, cover errors and process detail remain; server names and folder selection dialogs are externally supplied or platform-provided. |
| Providers and servers | `ProvidersScreen.kt`, `ProviderBrowser.kt`, `ProviderImport.kt`, `ServerBrowser.kt`, `SettingsScreen.kt` | Browsers, inspectors and server discovery are partly translated; review imports, dynamic errors and provider-supplied diagnostic reasons. |
| Notifications | `NotificationsScreen.kt` | History controls are translated; persisted notification bodies and external/generated messages may remain English. |
| Library and schedule | `LibraryScreen.kt`, `ScheduleScreen.kt` | Library headings, filters, empty states and the shared list editor are translated; account errors remain. Schedule overview, dates, relative times, episode cards, filters, calendar and app-generated list refresh warnings are translated; externally supplied text may remain English. |
| Accounts and profile | `SettingsScreen.kt`, `ProfileScreen.kt`, `AniListEntryEditor.kt`, `AniListEntryEditorSurface.kt` | The shared list editor and removal confirmation, Profile connection panel and Profile header/tabs are translated. Profile overview and statistics headings, empty states, status and known format labels, watching progress, joined date, heatmap summaries and dates, and generated activity labels and relative times are translated. The active Accounts & sync settings and interactive Discord preview controls are translated; Profile generated errors and sync text still need review. The unreferenced `AniListAccountSettings.kt` and `MyAnimeListScreen.kt` retain English if reintroduced. Unknown provider formats and Discord presence payload examples retain their existing display. Preserve credentials and remote data. |
| Settings | `SettingsScreen.kt` | Navigation, language/title preferences, Accounts & sync and server sections are partly translated; most options, backup, recap and appearance dialogs remain. |
| Setup and updates | `SetupScreen.kt`, `UpdateDialog.kt` | Setup progress, recovery, update and log-sharing prompts require review. |
| Shared surfaces | `CommandPalette.kt`, `app\ui`, native file dialogs | Command palette navigation, search states and prompt, and the shared error-panel heading and retry action are translated. Caller-provided error details, shared card metadata, other common components, accessibility descriptions, menus and platform-generated text need further review. |
| Cave | `CaveDownloadsScreen.kt` and other Cave UI | Requires a separate audit of user-visible text and data boundaries. |

## Verification

Existing tests include `UiLanguageTest`, `ServerLanguageRenderTest`, `PlayerPanelLanguageTest`, `DownloadsHomeLanguageTest`, `DownloadScanLanguageTest`, `DownloadEpisodeLanguageTest` and upscale localisation tests under `app\src\test`. Offscreen image comparisons show recomposition, not translation quality or lack of clipping. Use interaction and text assertions as well, and perform a manual visual/accessibility pass when an isolated desktop test environment is available. Scan literal and dynamically constructed text across screens, shared UI and platform integration; a simple search for `Text("...")` is not exhaustive.
