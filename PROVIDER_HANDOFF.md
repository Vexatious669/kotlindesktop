# Provider Handoff: Gotaku, UniqueStream, and multi-language streams

Branch: `discord-presence-worker`  
Host-side commit: `5f825fd`  
Date: 2026-12-03

This document is for the agent maintaining `gotaku.wasm`, `uniquestream.wasm`, and the `anilili:provider` ABI. Host-side items 1–4 are implemented in the app. The provider modules still need the fixes described below.

## What the logs proved

### Gotaku

```text
21:00:12.616 Playback selected episode=17.0 provider=Gotaku server=Gotaku
21:00:13.123 Playback failed provider=Gotaku ... mpv end-file error code=-17
```

Selected URL:

```text
https://gotaku.to/title/f6i767
```

That URL returns `HTTP 200`, `text/html`, with a normal site `<title>` tag. It is a title page, not a media stream. mpv correctly reports `unrecognized file format`.

The Gotaku module currently falls back to the title page when it cannot extract the watch-page media URL. It must return no stream instead of returning the page.

### UniqueStream

```text
21:01:36.117 Playback selected episode=3.0 provider=unique server=UniqueStream
21:01:37.427 Playback failed provider=unique ... mpv end-file error code=-13
```

Selected URL is an HLS master playlist:

```text
https://get3.mediacache.cc/episode/.../master.m3u8
```

A direct request returns `HTTP 403 Forbidden`. The URL is not playable without the request context the CDN expects. The provider must return the required headers and/or a fresh playable URL instead of a URL that immediately fails.

The provider also logs host-allowlist failures on other episodes:

```text
Provider unique returned an error ... Provider is not allowed to access anime.uniquestream.net.
```

The provider must request the API host through its declared `hosts` list.

## Host-side changes already implemented

1. **Page URLs are rejected before selection**
   - `AnimeVideoProviders.isPlayableStreamUrl` rejects `title`/`watch`/`anime`/`series`/`show`/`movie` page paths without a media extension.
   - `ProviderServerParser` drops those URLs instead of turning them into `format=mp4` sources.
   - The final provider result is filtered again before it reaches the player.

2. **Automatic fallback on playback failure**
   - `PlayerScreen` tracks failed URLs and calls the next playable source when mpv reports `-13` or `-17`.
   - Failed sources are removed from the fallback pool.
   - The behavior is covered by `nextPlayableSource` tests.

3. **Playback failures affect provider ranking**
   - A failed stream calls `SeriesProviderPerformanceStore.recordFailure(seriesId, providerId, ...)`.
   - The provider is cooled down and is less likely to be selected for the same series.

4. **Header names are logged**
   - Provider selection now logs sorted header names, never values.
   - Example: `headers=Referer,User-Agent`.
   - Use this to confirm whether UniqueStream is returning the CDN headers.

## Provider work

### 1. Gotaku

- Extract the real watch-page media URL. The page exposes `data-watch`, `data-primary-player-url`, `data-alternate-player-url`, and `data-video` fields.
- Never emit `https://gotaku.to/title/...` or any other HTML page as a stream.
- If no media URL is found, return `ok([])` or an error result; do not return a fallback page.
- Keep `name` as `Gotaku` and `language`/`audio-kind` accurate if known.
- Log the missing player field instead of silently dropping the episode.
- Add a fixture test asserting that a page-only response yields zero streams.

Acceptance:
- Gachiakuta episode 17 produces a real media URL or no Gotaku result.
- No Gotaku source has an `.to/title/` URL.
- The host fallback does not need to rescue Gotaku.

### 2. UniqueStream

- Inspect the CDN request requirements: `Referer`, `Origin`, `User-Agent`, cookies, or signed headers.
- Return those headers in the `server.headers` list for every stream.
- Do not return a `master.m3u8` URL that returns 403 with the headers you supply.
- Declare `anime.uniquestream.net` in the provider `hosts` list.
- If the API response is region/token-gated, return an error result rather than an unusable stream.
- Log the CDN status and the header names used, never token values.
- Add a fixture test that validates the URL + header pair or returns a typed failure.

Acceptance:
- A fresh Honey Lemon Soda episode 3 URL plays through mpv with the provider headers.
- The log line shows the expected header names.
- The fallback path is not required for a healthy UniqueStream result.

### 3. Multi-language ABI (`servers-v2`)

The host now supports the `servers-v2` export and the following query fields:

```wit
record query {
  anilist-id: u32,
  mal-id: option<u32>,
  titles: list<string>,
  episode: f64,
  dub: bool,
  language: option<string>,
  fallback-language: option<string>,
}
```

For `server-v2`:

```wit
record server-v2 {
  name: string,
  dub: bool,
  headers: list<tuple<string, string>>,
  streams: list<media-stream>,
  language: option<string>,
  audio-kind: option<string>,
}
```

Rules:

1. `language` is a lowercase BCP-47 primary tag such as `hi`, `ta`, `te`, `bn`, `ml`, `en`, `ja`.
2. `dub=true` only for non-original audio. English/Japanese originals are `dub=false`.
3. Omit an unknown language; never guess it.
4. `name` is display-only; the host never parses it for language.
5. `audio-kind` is `original`, `dub`, or `multi`.
6. Emit one server per track, original first, then alphabetical by language.
7. If a track exists but its player URL is missing, log it and omit that track.

WatchAnimeWorld-style mapping:

```text
hin -> hi, tam -> ta, tel -> te, ben -> bn, mal -> ml, eng -> en, jpn -> ja
```

The host still accepts the old `servers` export. Do not remove it until every installed module has `servers-v2`.

## Verification

Host checks:

```powershell
.\gradlew.bat :app:test --tests '*ProviderAudioAbiTest*' --tests '*ProviderServerParserTest*'
.\gradlew.bat :app:test
```

Manual check:

1. Open Providers, confirm the status banner and module status.
2. Resolve Gachiakuta episode 17. Confirm Gotaku never emits a `/title/` URL.
3. Resolve Honey Lemon Soda episode 3. Confirm the log shows `headers=` names and the stream plays.
4. Kill the first source during playback. Confirm the player moves to the next playable source without reopening the screen.
5. Start episode N in Tamil, advance to N+1, and confirm the language request is retained with a fallback notice if unavailable.

## Files

Host:

- `app/src/main/kotlin/me/enivzoy/anilife/app/data/AnimeVideoProviders.kt`
- `app/src/main/kotlin/me/enivzoy/anilife/app/data/ProviderServerParser.kt`
- `app/src/main/kotlin/me/enivzoy/anilife/app/data/SeriesProviderPerformance.kt`
- `app/src/main/kotlin/me/enivzoy/anilife/app/screens/PlayerScreen.kt`
- `app/src/main/kotlin/me/enivzoy/anilife/app/App.kt`
- `app/src/main/kotlin/me/enivzoy/anilife/app/screens/AnimeWatchScreen.kt`

Provider:

- `gotaku.wasm` source and fixtures
- `uniquestream.wasm` source and fixtures
- `anilili:provider` WIT and generated bindings
- provider test harness / fixture server

Do not make the host parse provider display names for language, and do not use a provider page URL as a stream fallback.