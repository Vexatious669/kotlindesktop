# AniLife for desktop

[![Build](https://github.com/anilifecommunity/kotlindesktop/actions/workflows/build.yml/badge.svg)](https://github.com/anilifecommunity/kotlindesktop/actions/workflows/build.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.20-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Platform](https://img.shields.io/badge/platform-Windows-0078D4?logo=windows&logoColor=white)](#install)

[![Latest release](https://img.shields.io/github/v/release/anilifecommunity/kotlindesktop?label=latest%20release&color=2ea44f)](https://github.com/anilifecommunity/kotlindesktop/releases/latest)
[![Latest beta](https://img.shields.io/badge/latest%20beta-Actions%20build-f0883e)](https://github.com/anilifecommunity/kotlindesktop/actions/workflows/build.yml?query=branch%3Amain+is%3Asuccess)

A Windows desktop client for watching anime, written in Kotlin with Compose Multiplatform. It is a port of AniLife to the JVM. Show data comes from AniList, and playback goes through libmpv.

## Highlights

- **Discover anime:** Search AniList, browse seasonal and trending titles, and follow the weekly airing schedule.
- **Make the homepage yours:** Reorder or hide rows, browse paginated categories, or try experimental infinite scrolling.
- **Watch your way:** Play streams and local episodes with libmpv, picture-in-picture, configurable subtitles, speed controls and shortcuts.
- **Skip and resume:** Use AniSkip timestamps where available and pick up episodes from your saved progress.
- **Choose your servers:** Prioritise or disable discovered servers, and optionally choose one before playback.
- **Download and upscale:** Queue episodes, detect existing downloads, and upscale to 4K with Fast 4K or AI Quality modes.
- **Stay connected:** Manage AniList and MyAnimeList lists, show Discord Rich Presence, and receive episode notifications.
- **Personalise and navigate:** Customise themes and fonts, use the command palette, and import or export backups and MAL XML.

### Notifications

The Notifications page shows in-app notices for library titles and lets you manage their read status and history. Episode checks use AniList airing data; an airing notice does not mean a stream is already available. Checks look back up to 48 hours and require an internet connection. The default retains page-only checks every 15 minutes; **Settings > Notifications** can opt in to checks throughout the running app at a 15, 30 or 60 minute interval. Checks do not run after AniLife exits, and may be delayed while the computer sleeps. The settings page shows the last successful check in the current session and reports failures.

Episode notices can be disabled. Download notices and desktop pop-ups are separately opt-in. Desktop pop-ups depend on system tray and operating-system notification support and permissions; they can hide titles or be suppressed during playback without removing in-app notices. Normal library checks and notices are kept separate from the private area.

### Recaps

The recap button on a series opens a scrollable side panel with the AniList synopsis and YouTube search results. The synopsis is not an episode-by-episode recap. Select a result to play it, or skip up to three groups of five; results may be unrelated or unavailable and fewer than five may be found. Search sends the series title to YouTube. AniLife validates its machine-local yt-dlp and checks for an official release on first use and periodically thereafter. Downloads use a platform-specific binary and are checksum-verified; if an automatic update fails, a valid existing copy can still be used. To update manually, use **Update yt-dlp** under **Settings > Downloads**, or **Update yt-dlp and retry search** in the recap panel. Search and playback failures are shown in the panel. With diagnostics enabled, yt-dlp process failures are recorded in `anilife.log` with the operation, exit code and a coarse category; titles, URLs and raw subprocess output are not included.

The panel can also create a local episode mashup after confirmation. Only use media you have permission to download and combine. It downloads episodes 1 through the known AniList episode count (up to 50) from enabled providers using the configured audio preference and the quality selected in the confirmation dialog, then removes the first and last 90 seconds of each episode, plays the remainder at 3.5× with bundled CC0 music and includes four normal-speed moments per episode with original audio. Creation requires the managed FFmpeg runtime, checks available disk space using a rough estimate, and can take considerable time, bandwidth and disk space. It fails if an episode or a known count is unavailable. Temporary downloads are stored under the configured download folder and removed when the task completes or is cancelled; after an unexpected shutdown, an abandoned `.anilife-recap-download-*` folder may need manual removal once no creation job is using it. The finished video is saved under the series' `Recaps` folder in the configured download folder, and its path is shown in the panel. **Settings > Downloads** lists the generated recap count and offers a confirmation before clearing tracked recaps, including older recaps. Closing the panel cancels creation after confirmation. Mashups are unavailable in The Cave.

### Recommended settings

**Settings > Recommended** explains optional suggestions, links to their original pages, and lets you change them individually or apply them all. Applying them enables Smart downloads, High Refresh Rate UI, resume playback, update checks on launch, and debounced search; other preferences are left unchanged. Smart downloads is experimental: it uses bandwidth and storage, can delete older smart-downloaded episodes according to your existing deletion setting, and forces local diagnostic logging while enabled. It does not run in the Cave. Review logs before sharing and adjust the deletion policy under **Settings > App > Experimental**.

The **Recommended presets** section can load holiday and community suggestions from the extension index or open their controls in Appearance. The current theme is replaced only after confirmation, and Apply all does not apply a preset. If a file is missing, invalid or unavailable, an error is shown; the existing theme remains unchanged. Suggested effects apply only when the appearance overlay is set to **Follow preset**. The index maintainer must publish `themes/holidays/schedule.json`, its referenced files, and `themes/community/recommended.json` before loading works.

### Appearance effects

Under **Settings > Appearance > Holiday preset**, Load chooses the first matching holiday or season in the index schedule using the computer's local date. The nearby **Community preset** control loads the current community recommendation. Load again to check for a new recommendation; neither changes the current theme automatically. The schedule and seasonal colors are maintained in the index. Holiday presets work with any of the three theme modes. Most presets replace the current stylesheet permanently; save custom colors as a preset first if you want to restore them later.

When the selected schedule entry names `chinese-new-year.json` and specifies a year, confirming it temporarily applies the stylesheet and enables the Simplified Chinese interface preview. It also enables local diagnostic logging while that preview is active. The app saves the previous stylesheet and interface language in its normal settings file, and restores them after the inclusive end date, on startup or within about a minute while running, even offline. Repeated loads retain the original snapshot. If you manually change either the stylesheet or language during the event, that particular choice is kept instead of restored; reapplying the holiday starts a new temporary change for any manually changed setting. Your prior language is restored (normally English). Theme mode, Effects preferences, video, audio and subtitle settings are unchanged. The English recovery override still takes priority. The index maintainer must publish the existing schedule and add verified year-specific dates for future years; no new JSON fields are needed.

Below the preset controls, **Effects** lets you choose one overlay: snow, rain, clouds, lanterns, birds, insects, leaves, petals, stars, bubbles or fireflies. **Follow preset** uses the preset's effect comment while present in the stylesheet; another preset or reset replaces it. Explicit selections stay active when changing presets. **None** disables the selected overlay; disco is controlled separately in The Cave. The **Effects** switch in that section and Reduced motion disable all overlays without changing your selection, colors or music. Effects are not drawn over playback.

### Menu ambience

**Settings > App > Experimental > Menu Ambience** is off by default. When enabled it plays bundled calming music offline, picking a different random track after each song. Music stops before video selection or playback and fades back in 15 seconds after leaving the player. Cave music takes priority when enabled. The setting follows the experimental diagnostics policy described below. Track credits and CC0 licensing are in `app/src/main/resources/ambience/CREDITS.txt`.

### Interface language preview

**Settings > App > Experimental > Interface language (preview)** defaults to English and can switch navigation, homepage headings and parts of browsing, downloads, providers, servers, player panels, notifications and settings to Simplified Chinese. This is an incomplete translation: many screens, descriptions, dialogs and messages remain English. **Settings > Content > Anime title display** separately selects English, Romaji or native AniList titles; missing preferred titles fall back to another available title. For example, Chinese interface text can be used with Romaji titles. Provider data, video, subtitle and audio preferences are not changed by the interface language. The preview enables local diagnostic logging under the experimental policy below. The Chinese New Year preset can temporarily select this preview as described above.

If the interface cannot be navigated, force English for the process with JVM property `-Danilife.ui.forceEnglish=true`; the saved preference is not changed. For the installed Windows app, close AniLife fully and launch it from PowerShell with `$env:ANILIFE_UI_FORCE_ENGLISH='1'; & "$env:LOCALAPPDATA\AniLifeApp\AniLife.exe"` (adjust the path for a custom installation). Select English in settings to save it, then close AniLife and remove the environment variable with `Remove-Item Env:ANILIFE_UI_FORCE_ENGLISH`. The override also survives the managed JVM relaunch. Translatable preview text is in `app\src\main\kotlin\me\enivzoy\anilife\app\ui\UiLanguage.kt`; use explicit keys rather than translating user or server data. See [the localisation index](LOCALISATION.md) for known coverage and remaining work.

### Homepage and servers

- Homepage categories offer up to three pages of 21 titles where available. Enable **Infinite homepage rows** under **Settings > App > Experimental** for continuous scrolling. **Arrange Home** lets you reorder or hide rows.
- Automatic playback tries the Sub or Dub variant selected under **Settings > Player > Playback**. It skips downloads explicitly marked as the other variant and older 4K entries whose audio variant was not recorded, then searches enabled online providers. Those local files can still be played directly from Downloads. Availability depends on provider metadata and actual tracks; a stream without the requested variant will not be chosen automatically when its metadata identifies the opposite variant.
- In **Settings > Servers**, the first three enabled servers are primary, secondary and tertiary. Use the inspector to enable, disable, pin, move or assign servers; search, filters and grid density help navigate larger lists. Disabled servers are excluded from playback and downloads, including manual selection.
- Optional automatic priority uses audio previously observed across episodes, not guaranteed availability. Pins hold their position in the full list, including disabled servers; switching back to manual restores the saved manual order.
- Server discovery samples episodes and adds more as you watch; the list is not exhaustive. Changing priorities does not interrupt an active stream. **Find more servers** in the experimental Watch Now selector or player Sources panel checks the remaining providers in bounded batches, showing results as each batch finishes. Press **Cancel search** to stop; already discovered results remain available. Automatic playback fallback uses at most one extra batch. Discovery does not guarantee a stream will play.
- The player lists tracks in the video and subtitle files supplied by compatible providers. Other languages load when selected; if subtitles are enabled and the video has no track, the preferred provider track is loaded. If a stream supplies playback headers, the initial subtitle URL must use the same origin; cross-origin subtitle URLs are excluded. Some providers or servers may not supply usable tracks. Burned-in text cannot be disabled or restyled.

### Providers and safety

- Streams use the built-in Miruro integration. Additional WebAssembly providers can be imported from **Settings > Providers**.
- The Providers page checks imported modules without running guest code and reports Ready, Unsupported or Invalid. Search or filter installed modules and use the information icon to inspect validation details or remove one. Ready does not guarantee a working stream; providers do not have server priority controls.
- Both Providers and the Servers fallback grid let you choose 1–5 columns and 1–6 rows per page independently. Layouts are saved separately. Narrow windows automatically show fewer columns and adjust the page size; server priority cards remain above the grid.
- Imported modules must be at most **4 MiB** and must not import `wasi:http/` or `wasi:sockets/`. JavaScript bundles from `componentize-js` are unsupported; build providers in Rust.
- Bundled and supported imported providers use fuel, memory and execution-time limits. Provider HTTP requests are restricted to declared hosts; filesystem and process execution access are not directly granted.
- **Only import providers you trust.** Calls are serialized to keep callbacks isolated, so concurrent lookups may wait.

### Diagnostic logging

- Logging is **off by default**. Enable **Settings > Diagnostics** and reproduce the issue to collect diagnostics. While any opt-in experimental feature under **Settings > App > Experimental** is enabled, diagnostics are forced on and the switch is locked; the saved preference is restored when the last experimental feature is turned off.
- App, updater, provider and server logs: `%LOCALAPPDATA%\AniLife\logs`. Discord log: `%LOCALAPPDATA%\AniLife\discord-presence.log`. Older logs remain in `%APPDATA%\AniLife\logs`.
- Review logs for private information before sharing; redaction is best-effort. Turning logging off retains existing logs; update status markers and JVM crash dumps may still be created.

## Install

Download a build from [Releases](../../releases):

- **Base MSI or EXE:** Per-user installation defaults to `%LOCALAPPDATA%\AniLifeApp`; administrator approval is not normally required. You can choose a different installation folder, choose shortcuts, and use the checked **Launch AniLife** option on Finish. Choose a dedicated, writable folder: an existing folder may already contain files with names used by AniLife.
- **Portable MSI:** Per-user installation defaults to `%LOCALAPPDATA%\AniLifePortableApp`, without shortcuts; its location can also be changed.
- **Portable EXE:** A single file that unpacks to a temporary folder and launches the app.
- **Beta builds:** Download artifacts from the latest successful Build workflow on `main`. These builds are untested and require a GitHub sign-in to download.
- The installer remembers the selected folder in the current user's registry and suggests it on later installs and upgrades. Normal and portable MSI installations remember separate locations. The in-app updater waits for installation and restarts the installed launcher, including when a managed Java runtime is in use. If installation fails, it attempts to restart the existing app and reports the failure.
- The update that first installs this restart fix is still handled by the previous version's updater, so it may need to be reopened manually once.
- Uninstall removes files installed by the MSI and empty application folders, but leaves unrelated files, user data and downloads in place. The remembered installation location remains in the registry after uninstall.
- **Moving from an older installation:** Back up `%LOCALAPPDATA%\AniLife` somewhere else before uninstalling or upgrading: older uninstallers can delete it. Uninstall the older version, restore the backup to its original location, and then install and launch the new version. Restore before the first launch, when the one-time migration runs. If an update does not restart AniLife automatically, open it from the Start Menu.

## First launch

- User settings, history and provider data are stored under `%APPDATA%\AniLife`. Machine-specific data, credentials, managed runtimes, caches and logs are stored under `%LOCALAPPDATA%\AniLife`; downloaded videos remain in `Videos\AniLife` by default. Update installers are staged separately under `%LOCALAPPDATA%\AniLifeUpdater`.
- On first launch, AniLife copies eligible settings and provider files from Local to Roaming, and managed runtimes from Roaming to Local. It keeps the original copies and does not replace existing destination files. The migration runs once; restore an old backup before that first launch. Known dependencies from `%APPDATA%\bin` are also migrated and anything missing is downloaded.
- Roaming profiles must be enabled by Windows or an administrator to follow a user between computers. Saved absolute paths, including custom download folders, may not exist on another computer.
- The managed runtime does not search `PATH`, `JAVA_HOME` or other system locations.
- To use your own libmpv, launch with `-DAniLife.mpv.library=<path to libmpv>`. **Settings > About** shows the loaded library.

## MyAnimeList sign-in

- A default MAL client ID is provided. You can override it with the `MAL_CLIENT_ID` environment variable or in a `.env` file in the launch directory. On Windows, `%LOCALAPPDATA%\AniLife\.env` is also checked if the launch-directory file does not specify the ID.
- To use a `.env` file, copy `.env.example` to `.env` and set `MAL_CLIENT_ID`. Keep this file private if it contains secrets.

## Build from source

You need JDK 21. Gradle downloads everything else.

```
./gradlew :app:run                 # run the app
./gradlew test                     # run the tests
./gradlew :app:packageMsi          # build the MSI installer
./gradlew :app:packageExe          # build the EXE installer
```

- Build installers on Windows. Tests requiring libmpv skip when it is not installed.
- CI in `.github/workflows/build.yml` builds Windows installers on `main` and version tags; tags also create a GitHub release.
- Use `v<major>.<minor>.<patch>-<suffix>`, for example `v1.2.0-RELEASE`. Suffixes must be uppercase: `HOTFIX` and `RELEASE` are stable; `PRE` and `TESTING` are prereleases.
- The app version includes the suffix; the MSI/EXE package version uses the numeric part.

## Keyboard shortcuts in the player

| Key | Action |
| --- | --- |
| Space, K | Play or pause |
| Left, Right | Seek 5 seconds |
| J, L | Seek 10 seconds |
| Up, Down | Volume |
| M | Mute |
| F | Fullscreen |
| Z, X | Subtitle delay, earlier or later |
| [ and ] | Playback speed |
| I | Picture in picture |
| A, D | Previous or next frame |
| S | Save screenshot |

Change bindings under **Settings > Player**. Bindings use single keys; Escape cancels editing, and Tab, modifier keys or Ctrl, Alt and Meta combinations cannot be assigned. When a player control has keyboard focus, Space, Enter, Tab and arrow keys operate or navigate controls; click the video to return focus to playback shortcuts. Picture-in-picture shortcuts work while its window is focused.

## Layout

| Module | Contents |
| --- | --- |
| `core` | Data models and the AniList and AniSkip clients |
| `mpv` | A JNA binding to the libmpv client and render API |
| `app` | The Compose UI, providers, downloads, MAL sync and Discord presence |

AniLife ships without bundled provider modules. Imported providers implement one WIT interface and run as WASI Preview 2 components; see **Settings > Providers**.

## How playback works

AniList supplies show metadata. Episodes and streams come from the providers, keyed by the AniList ID, and AniSkip supplies the intro, outro and recap ranges.

```mermaid
sequenceDiagram
    actor You
    participant UI as Compose UI
    participant AL as AniList
    participant P as Providers
    participant AS as AniSkip
    participant M as libmpv

    You->>UI: Open a show
    UI->>AL: Fetch show details
    AL-->>UI: Metadata
    UI->>P: List episodes by AniList ID
    P-->>UI: Episodes
    You->>UI: Pick an episode
    UI->>P: Look up streams
    P-->>UI: Sources and subtitles
    UI->>AS: Look up skip times
    AS-->>UI: Intro, outro, recap ranges
    UI->>M: Load the chosen stream
    M-->>You: Video and audio
```

## Automatic Home events

Normal Home checks `https://raw.githubusercontent.com/Enivzoy/extindex/refs/heads/main/home/events.json` on entry and every 15 minutes. The first enabled event whose inclusive ISO dates contain the current local date appears above the other Home content; dates are checked every minute. It never appears in Cave, changes no Home or theme settings, and is removed when unavailable, expired, disabled or empty. Network and validation errors are logged without breaking Home. A failed Chinese-title lookup uses the normal title instead.

The index is a JSON object with an `events` array (up to 50 entries), optionally `enabled: false` to disable the whole index. Each event has a unique lowercase kebab-case `id` (1–64 characters), a nonblank `title` (1–120 UTF-16 code units, no leading/trailing whitespace or control characters), exact `YYYY-MM-DD` dates with `start <= end`, and `mode`. Optional `enabled` and `chineseTitles` are booleans, defaulting to true and false respectively. Country mode requires an uppercase two-letter `country` and integer `limit` from 1 through 50; AniList returns non-adult anime sorted by popularity. IDs mode requires `ids`, an array of 0–50 distinct positive AniList integer IDs (maximum 2147483647), and preserves their order; an empty array shows no row. Both modes remove adult titles and respect Strict Filter. Invalid required or recognized fields cause the index to be rejected; unrecognized fields are ignored.

```json
{
  "events": [
    {"id":"chinese-new-year","title":"Chinese New Year","start":"2027-01-30","end":"2027-02-13","mode":"country","country":"CN","limit":21,"chineseTitles":true},
    {"id":"chinese-new-year-2028","title":"Chinese New Year","start":"2028-01-19","end":"2028-02-02","mode":"ids","ids":[126403,114121],"chineseTitles":true}
  ]
}
```

Index downloads are capped at 64 KiB, translations at 4 MiB, and requests time out. Chinese titles are fetched on demand from [soruly/anilist-chinese](https://github.com/soruly/anilist-chinese) (MIT); they are transient display labels only and are not persisted or distributed with the app. No provider-matching titles are overwritten. Results are limited to one AniList page, so filtering may leave fewer cards than requested.

## Limitations

- Windows x86-64 is the supported desktop target; macOS is untested.
- The app does not host video. Streams come from third-party sites, and availability can change.
