# AniLife for desktop

Discover, watch and keep track of anime in one Windows desktop app.

[Get started](#install) · [Features](#highlights) · [Build from source](#build-from-source)

AniLife uses AniList for show information and libmpv for playback. Streams come from third-party providers; availability varies.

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

Get in-app episode notices while AniLife is running. Download notices and desktop pop-ups are optional; pop-ups depend on system support and permissions. An airing notice does not guarantee a stream is available.

### Recaps

Open a series recap for its synopsis and video search results. Searching sends the series title to YouTube; results may be unrelated or unavailable.

You can also create a local episode mashup after confirmation. Use only media you have permission to download and combine. Creation needs a known episode count, available episodes, FFmpeg, and substantial time, bandwidth and disk space. Finished videos are saved in the series' `Recaps` folder under your configured download location. Temporary files are cleaned up on completion or cancellation; after an unexpected shutdown, an unused `.anilife-recap-download-*` folder may need manual removal. Manage generated recaps under **Settings > Downloads**.

### Recommended settings

**Settings > Recommended** explains optional suggestions and lets you apply them individually or together. Smart downloads is experimental: it uses bandwidth and storage, can delete older smart-downloaded episodes according to your deletion setting, and enables diagnostic logging. Review its settings before enabling it.

Holiday and community presets can also be loaded here. They require an available preset index and confirmation; **Apply all** does not change your theme.

### Appearance

Choose themes, fonts and effects under **Settings > Appearance**. Save custom colours before loading a preset: most presets replace the current stylesheet. Seasonal and community presets require an available index; they never apply without confirmation. The Chinese New Year preset can temporarily enable the Simplified Chinese preview and diagnostic logging; previous theme and language settings are restored after the event unless you changed them manually.

Effects and reduced-motion controls can disable overlays; effects are not drawn over playback. Optional offline menu ambience is under **Settings > App > Experimental**. Music credits are in `app/src/main/resources/ambience/CREDITS.txt`.

### Interface language preview

The optional Simplified Chinese interface preview is incomplete and enables diagnostic logging. Interface language and anime title display are separate settings; content, audio and subtitle preferences are unchanged. See the [localisation index](LOCALISATION.md) for coverage.

If you cannot navigate the interface, close AniLife and launch it from PowerShell with `$env:ANILIFE_UI_FORCE_ENGLISH='1'; & "$env:LOCALAPPDATA\AniLifeApp\AniLife.exe"` (adjust for a custom install). Select English in settings, close AniLife, then run `Remove-Item Env:ANILIFE_UI_FORCE_ENGLISH`. The override does not change the saved preference itself. Developers can use `-Danilife.ui.forceEnglish=true` instead.

### Playback and providers

- Automatic playback tries the Sub or Dub preference in **Settings > Player > Playback**. Availability depends on provider metadata and actual tracks. Older downloads without a recorded variant can still be played directly.
- **Settings > Servers** lets you prioritise or disable discovered servers. Discovery is not exhaustive and does not guarantee playback. Disabled servers are excluded from playback and downloads.
- Subtitle and audio tracks depend on the source; burned-in text cannot be disabled or restyled.
- Import supported WebAssembly providers under **Settings > Providers**. **Only import providers you trust.** A Ready status does not guarantee a working stream. Modules are limited to 4 MiB; network and execution restrictions apply. See [provider development](creating-extension.md) for details.

### Diagnostic logging

- Logging is **off by default**. Enable **Settings > Diagnostics** and reproduce the issue to collect diagnostics. While any opt-in experimental feature under **Settings > App > Experimental** is enabled, diagnostics are forced on and the switch is locked; the saved preference is restored when the last experimental feature is turned off.
- App, updater, provider and server logs: `%LOCALAPPDATA%\AniLife\logs`. Discord log: `%LOCALAPPDATA%\AniLife\discord-presence.log`. Older logs remain in `%APPDATA%\AniLife\logs`.
- Review logs for private information before sharing; redaction is best-effort. Turning logging off retains existing logs; update status markers and JVM crash dumps may still be created.

## Install

Download a build from [Releases](../../releases):

- **Base MSI or EXE:** Per-user install, normally at `%LOCALAPPDATA%\AniLifeApp`. Choose a dedicated, writable folder.
- **Portable MSI:** Separate per-user install, normally at `%LOCALAPPDATA%\AniLifePortableApp`, without shortcuts.
- **Portable EXE:** Unpacks to a temporary folder and launches the app.
- **Beta builds:** Available as Actions artifacts; these are untested and require a GitHub sign-in.

**Upgrading an older version?** Back up `%LOCALAPPDATA%\AniLife` before uninstalling or upgrading: older uninstallers can delete it. Restore the backup before the first launch so the one-time migration can use it. Current uninstallers leave unrelated files, user data and downloads in place.

The in-app updater waits for installation and tries to restart AniLife. The first update to the restart fix may still need a manual reopen because it uses the older updater. Update checks use the app's configured release source, which may differ from this repository's releases.

## Data and first launch

Settings, history and provider data are stored in `%APPDATA%\AniLife`; credentials, runtimes, caches and logs are in `%LOCALAPPDATA%\AniLife`. Downloads default to `Videos\AniLife`. Update installers are staged separately in `%LOCALAPPDATA%\AniLifeUpdater`.

On first launch, AniLife migrates eligible data between Local and Roaming without replacing existing files. The migration runs once, so restore any old backup **before** launching. Saved paths may differ between computers.

A default MyAnimeList client ID is provided. You can override `MAL_CLIENT_ID` via an environment variable or `.env` file; keep credentials private.

## Build from source

Install JDK 21, then run these commands from the project folder on Windows:

```powershell
.\gradlew.bat :app:run
.\gradlew.bat test --no-configuration-cache
.\gradlew.bat :app:packageMsi --no-configuration-cache
.\gradlew.bat :app:packageExe --no-configuration-cache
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

## Automatic Home events

Seasonal Home rows use a remote event index and local dates. They disappear when unavailable or expired and do not change your settings. Optional Chinese titles are temporary display labels; normal titles are used if the lookup fails. See [Home event format](docs/home-events.md) for the index format and limits.

## Limitations

- Windows x86-64 is the supported desktop target; macOS is untested.
- The app does not host video. Streams come from third-party sites, and availability can change.
