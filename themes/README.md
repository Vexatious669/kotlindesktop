# Theme index handoff

Copy the `themes` directory into the root of `enivzoy/extindex` on its `main` branch. AniLife reads these two fixed files only when a user chooses Load under Settings > Recommended:

- `themes/holidays/recommended.json`: the current developer-recommended holiday preset. It currently contains Christmas; replace its entire JSON object with another holiday file when the recommendation changes.
- `themes/community/recommended.json`: the current community recommendation. It contains a futuristic neon example; replace its entire JSON object when choosing another community theme.

The other holiday files are examples for the maintainer to copy into `recommended.json`. They are not automatically discovered by the client. The application also ships holiday presets locally, so it remains usable when the remote index is unavailable. Changing a remote recommendation affects the next explicit load, not users' existing settings. No themes are applied automatically.

## File format

Each file must be valid UTF-8 JSON, at most 32 KiB, with exactly these fields:

- `name`: nonempty string, maximum 80 characters.
- `description`: string, maximum 200 characters.
- `effect`: one of `NONE`, `SNOW`, `RAIN`, `CLOUDS`, `LANTERNS`, `BIRDS`, `INSECTS`, `LEAVES`, `PETALS`, `STARS`, `BUBBLES`, or `FIREFLIES`.
- `colors`: nonempty object mapping AniLife's existing theme token names to `#RRGGBB` or `#RRGGBBAA` strings. Alpha is last, in CSS order. See AniLife's `ThemeCss.tokens` for the supported names. Unspecified tokens retain normal defaults. Keep text/background pairs legible and avoid transparent text.

Do not add URLs, code, comments, unknown fields, or executable content to the JSON. Review changes and test the theme in AniLife before publishing. The client rejects unknown tokens and effects, invalid files, redirects and oversized responses; HTTP failures are displayed to the user. Theme selection never changes the user's Effects or reduced-motion preferences.
