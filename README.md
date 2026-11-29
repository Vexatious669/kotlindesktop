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

### Homepage and servers

- Homepage categories offer up to three pages of 21 titles where available. Enable **Infinite homepage rows** under **Settings > App > Experimental** for continuous scrolling.
- Drag homepage or server handles near the panel edges to scroll while reordering. **Arrange Home** also lets you hide rows.
- In **Settings > Servers**, the first three enabled servers are primary, secondary and tertiary. Disabled servers are excluded from playback and downloads, including manual selection.
- Server discovery samples episodes and adds more as you watch; the list is not exhaustive. Changing priorities does not interrupt an active stream, and playback does not automatically retry another server after failure.

### Providers and safety

- Streams use the built-in Miruro integration and nine bundled WebAssembly providers: animeheaven, animeonsen, animepahe, anipm, anizone, megaplay, rift, uniquestream and zoko.
- The Providers page supports imported modules and reports initialization failures. Successful initialization does not guarantee a working stream.
- Bundled modules and imports without WASI HTTP have fuel, memory and execution-time limits. Other provider HTTP requests are restricted to declared hosts.
- **Only import providers you trust.** WASI HTTP compatibility providers have no execution limits or HTTP host restrictions and can contact local network services. A faulty or malicious provider can hang the app or exhaust memory.
- Providers are not directly granted filesystem or process execution access, but a network service they contact could access files or run commands. Provider calls are serialized, so concurrent lookups may wait.

### Diagnostic logging

- Logging is **off by default**. Enable **Settings > App > Experimental > Diagnostic logging** and reproduce the issue to collect diagnostics.
- App, updater, provider and server logs: `%USERPROFILE%\AppData\Roaming\AniLife\logs`. Discord log: `%LOCALAPPDATA%\AniLife\discord-presence.log`.
- Review logs for private information before sharing; redaction is best-effort. Turning logging off retains existing logs; update status markers and JVM crash dumps may still be created.

## Install

Download a build from [Releases](../../releases):

- **Base MSI or EXE:** Normal installer with Start Menu and desktop shortcuts; uninstall through Windows Settings.
- **Portable MSI:** Per-user installation in a folder you choose, without shortcuts.
- **Portable EXE:** A single file that unpacks to a temporary folder and launches the app.
- **Beta builds:** Download artifacts from the latest successful Build workflow on `main`. These builds are untested and require a GitHub sign-in to download.

## First launch

- AniLife manages its dependencies in `%APPDATA%\AniLife\runtime`, migrating known files from `%APPDATA%\bin` and downloading anything missing.
- The managed runtime does not search `PATH`, `JAVA_HOME` or other system locations.
- To use your own libmpv, launch with `-DAniLife.mpv.library=<path to libmpv>`. **Settings > About** shows the loaded library.

## MyAnimeList sign-in

- A default MAL client ID is provided. You can override it with the `MAL_CLIENT_ID` environment variable or in a `.env` file in the launch directory.
- To use a `.env` file, copy `.env.example` to `.env` and set `MAL_CLIENT_ID`.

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

## Layout

| Module | Contents |
| --- | --- |
| `core` | Data models and the AniList and AniSkip clients |
| `mpv` | A JNA binding to the libmpv client and render API |
| `app` | The Compose UI, providers, downloads, MAL sync and Discord presence |

The bundled provider modules are in `app/src/main/resources/providers`. They all implement one WIT interface and run as WASI Preview 2 components.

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

## Limitations

- Windows x86-64 is the supported desktop target; macOS is untested.
- The app does not host video. Streams come from third-party sites, and availability can change.
