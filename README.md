# AniLife for desktop

[![Build](https://github.com/anilifecommunity/kotlindesktop/actions/workflows/build.yml/badge.svg)](https://github.com/anilifecommunity/kotlindesktop/actions/workflows/build.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.20-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Platform](https://img.shields.io/badge/platform-Windows-0078D4?logo=windows&logoColor=white)](#install)

[![Latest release](https://img.shields.io/github/v/release/anilifecommunity/kotlindesktop?label=latest%20release&color=2ea44f)](https://github.com/anilifecommunity/kotlindesktop/releases/latest)
[![Latest beta](https://img.shields.io/badge/latest%20beta-Actions%20build-f0883e)](https://github.com/anilifecommunity/kotlindesktop/actions/workflows/build.yml?query=branch%3Amain+is%3Asuccess)

A Windows desktop client for watching anime, written in Kotlin with Compose Multiplatform. It is a port of AniLife to the JVM. Show data comes from AniList, and playback goes through libmpv.

## What it does

- Browses and searches AniList, with a weekly airing schedule and a library of what you are watching.
- Finds streams through the built-in Kotlin Miruro catalog integration and nine bundled WebAssembly modules: animeheaven, animeonsen, animepahe, anipm, anizone, megaplay, rift, uniquestream and zoko. The modules run in wasmtime when they initialize successfully; the Providers page reports initialization failures.
- Plays video with libmpv, with subtitle tracks, subtitle delay, speed control and keyboard shortcuts.
- Skips intros, outros and recaps using AniSkip data when it exists for an episode.
- Syncs your list with MyAnimeList.
- Shows what you are watching in Discord, if the Discord desktop client is running.
- Queues episode downloads, plays local files, and posts a notification when a new episode of a show in your library has aired.
- Has a command palette for jumping between screens.

Homepage rows show up to three pages of 21 titles where available. Click an arrow to move a screenful, or hold it to scroll smoothly. In **Settings > App > Experimental**, enable **Infinite homepage rows** to load more as you scroll instead of using numbered pages. Local and recommendation rows can have fewer items; online results depend on AniList availability.

Drag the handle beside a homepage row title onto another row to save a new order. A translucent copy follows the pointer, and a line marks the insertion point. Hold near the top or bottom to scroll while dragging. **Arrange Home** also lets you reorder or hide rows.

In **Settings > Servers**, drag server handles (or use the arrow buttons) to change their order, and click a server to enable or disable it. Hold a dragged handle near the top or bottom of the settings panel to scroll the list. The first three active servers are primary, secondary and tertiary; the remaining active servers follow. Disabled servers are excluded from playback and downloads, including manual choices. Already playing streams and local playback are not interrupted. The app discovers server names from sample episodes and adds more as episodes are resolved, retaining the list and choices across restarts. Providers do not expose a complete catalogue, so the list may not include every server. A server that becomes unavailable is skipped, but playback does not automatically retry after a stream fails.

The Providers page checks whether imported modules initialize and displays the result; initialization alone does not guarantee that a site or stream is working. Bundled modules and imports without WASI HTTP use fuel, memory and execution-time limits. Imported modules requiring WASI HTTP use a compatibility mode without those limits, and their WASI HTTP requests can access arbitrary hosts, including local network services. A faulty or malicious provider can hang the app or exhaust memory. Only import providers you trust. No filesystem directories or process execution capabilities are directly granted to these modules, but network services they contact could themselves access files or run commands. Other provider HTTP requests remain restricted to declared hosts. Calls are serialized to keep provider callbacks isolated, so concurrent lookups may wait for one another.

Diagnostic logging is off by default. To troubleshoot, enable **Settings > App > Experimental > Diagnostic logging**, then reproduce the issue. App, updater, provider and server logs are in `%USERPROFILE%\AppData\Roaming\AniLife\logs`; Discord diagnostics are in `%LOCALAPPDATA%\AniLife\discord-presence.log`. Logs may include private information; redaction is best-effort, so review them before sharing. Turning logging off stops new diagnostic entries but does not delete existing files. Update status markers and JVM crash dumps may still be created independently.

## Install

Builds are on the [Releases](../../releases) page. There are two kinds, each as an `.msi` and an `.exe`:

- The base build is a normal installer. It adds a Start Menu entry and a desktop shortcut, and you remove it from Windows Settings.
- The portable build installs nothing system-wide. The portable `.msi` installs per user, with no shortcuts, into a folder you pick. The portable `.exe` is one file that unpacks to a temporary folder and starts the app.

The latest release is the stable build. The latest beta is the newest successful run of the Build workflow on `main`. Open the run and scroll to Artifacts. Beta builds are untested, and GitHub asks you to sign in before it lets you download from Actions. The files download as plain files, not zips.

## First launch

AniLife checks only its managed runtime under `%APPDATA%\AniLife\runtime`. It migrates its known dependencies and markers from the previous `%APPDATA%\bin` location into the managed runtime when present, then downloads any missing dependencies from the internet into that folder. It does not search `PATH`, `JAVA_HOME`, or other system locations. To use your own libmpv copy, start the app with `-DAniLife.mpv.library=<path to libmpv>`. Settings, then About, shows which library is loaded.

## MyAnimeList sign-in

Sign-in needs a MAL API client ID. Copy `.env.example` to `.env` in the directory you launch the app from and set `MAL_CLIENT_ID`. The `MAL_CLIENT_ID` environment variable works too. Without it, the rest of the app is unaffected and the sign-in page says the ID is missing.

## Build from source

You need JDK 21. Gradle downloads everything else.

```
./gradlew :app:run                 # run the app
./gradlew test                     # run the tests
./gradlew :app:packageMsi          # build the MSI installer
./gradlew :app:packageExe          # build the EXE installer
```

Installers must be built on Windows. Tests that need libmpv skip themselves when it is not installed.

CI lives in `.github/workflows/build.yml`. It builds the four Windows files on every push and attaches them to a GitHub release when you push a version tag. Tags must be `v<major>.<minor>.<patch>-<suffix>`, where the suffix is uppercase `HOTFIX`, `RELEASE`, `PRE` or `TESTING`, for example `v1.2.0-RELEASE`. The full version, suffix included, becomes the app version; the installer gets the three-number part. `HOTFIX` and `RELEASE` are stable releases, `PRE` and `TESTING` are published as GitHub prereleases.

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

Windows x86-64 only for now. The wasmtime native library is pinned to its Windows build, and the libmpv download fetches a Windows DLL. Linux support would mean changing both. macOS is untested.

The app does not host any video. Streams come from third-party sites, and which ones work changes over time.
