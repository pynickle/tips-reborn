# Tips Reborn Specification

Authoritative specification settled during design review. See [GLOSSARY.md](../GLOSSARY.md) for ubiquitous domain terms and [docs/adr/](adr/) for architectural decisions.

## 1. Identity, Licensing & Multi-Version Architecture

- **Display Name**: `Tips Reborn`
- **Mod ID / Archives Name**: `tips_reborn`
- **Root Package / Maven Group**: `com.euphony.tips_reborn`
- **Author**: `ENC_Euphony`
- **License**: GNU Affero General Public License v3.0 (`AGPL-3.0-or-later`), bundled into jars as `LICENSE`.
- **Architecture**: Client-only Architectury Loom multi-loader (`common`, `fabric`, `neoforge`; no Forge) using `ServiceLoader` SPI, zero required third-party runtime dependencies (only standard Fabric API on Fabric; no Bookshelf, Prickle, or Architectury API runtime).
- **Branches & Major Version Series**:
  - `mc-1.21.1` → MC `1.21.1` → `1.x.x` (Java 21, Gradle `8.14.8`, `dev.architectury.loom` + Parchment)
  - `mc-26.1.2` → MC `26.1`–`26.1.2` → `2.x.x` (Java 25, Gradle `9.9.3`, `dev.architectury.loom-no-remap`)
  - `mc-26.2` → MC `26.2` → `3.x.x` (Java 25, Gradle `9.9.3`, `dev.architectury.loom-no-remap`)
  - `master` → MC `26.4` → `4.x.x` (Java 25, Gradle `9.9.3`, `dev.architectury.loom-no-remap`)
- **Publishing (`semantic-release-minecraft`)**:
  - CurseForge Project ID: `1893957`
  - Modrinth Project ID: `xbcDU1tp`
  - GitHub Repo: `https://github.com/pynickle/tips-reborn`
  - Hardened pipeline order aligned with `Better-Client`: `commit-analyzer` → `release-notes-generator` → `exec` → `semantic-release-minecraft` → `changelog` → `git`.

## 2. Tip Sources & Clean-Slate Schema (ADR-0001)

- **No backward compatibility** with original `tipsmod` (`assets/*/tips/` or `tipsmod:simple`).
- **Dual Tip Sources**, reloaded on client resource reload (`F3 + T`):
  1. Resource Packs: `assets/<namespace>/tips_reborn/<path>.json`
  2. Local Directory: `config/tips_reborn/tips/<file>.json` (namespace `local`) and `config/tips_reborn/tips/<namespace>/<subpath>.json` (namespace `<namespace>`).
- **Single Tip & Tip Bundle Format**:
  - Single Tip file: top-level object with ID `<namespace>:<path>`.
  - Tip Bundle file: top-level `{ "defaults": { ... }, "tips": [ ... ] }`; each entry merges over `defaults` and gets ID `<namespace>:<id>` (or `<namespace>:<path>#<index>` when `id` omitted).
- **Tip Fields**:
  - `text` (required): Minecraft `Component` (supports `translate`, `keybind`, `click_event`, styling).
  - `title` (optional): Minecraft `Component`; falls back to category title or global default title.
  - `category` (optional): `ResourceLocation` string (`Tip Category`, e.g. `tips_reborn:combat`, `tips_reborn:exploration`, `tips_reborn:building`, `tips_reborn:redstone`, `tips_reborn:mechanics`, `tips_reborn:controls`).
  - `weight` (optional): positive integer ≥ 1 (default `1`).
  - `cycle_time` (optional): positive integer ms; overrides global Cycle Policy when present.
  - `conditions` (optional): `Display Condition` object.
- **Tip Categories**:
  - Built-in categories: `tips_reborn:general`, `combat`, `exploration`, `building`, `redstone`, `mechanics`, `controls`.
  - Custom categories load alongside tips on `F3 + T` from resource packs (`assets/<namespace>/tips_reborn_categories/*.json`), local config (`config/tips_reborn/categories.json` and `config/tips_reborn/categories/*.json`), or Java API (`TipsRebornAPI.registerCategory`).
  - Supports single-category files, `"categories": [...]` bundle arrays, and `{ "<id>": { ... } }` maps, with `"title"` (text component), `"color"` (`#RRGGBB`, `0xRRGGBB`, `RRGGBB`, or integer), and smart fallback (explicit title → localized translation key if present → humanized ID with deterministic accent color).
- Invalid JSON files log clear warnings with file path/source and are skipped without crashing reload.

## 3. Display Conditions

All set-based condition groups support `any_of`, `all_of`, and `none_of`:
1. `screens`: matches `tips_reborn:default`, semantic vanilla screen IDs (`minecraft:loading`, `minecraft:connecting`, `minecraft:disconnected`, `minecraft:progress`, `minecraft:generic_message`, `minecraft:pause`, `minecraft:death`, `minecraft:sleeping`, `minecraft:title`, etc.), simple class names, full class names, and superclass inheritance (`isAssignableFrom`).
2. `mod_loaded`: matches loaded mod IDs via platform SPI.
3. `biomes`: matches current player biome by exact ID, namespace, `#tag`, or `~regex` (properly stripping `~` and matching `ResourceLocation`).
4. `dimensions`: matches current player dimension / dimension type by exact ID, namespace, `#tag`, or `~regex`.
5. `advancements`: matches completed client advancements by exact ID, namespace, or `~regex` using cached completed-advancement snapshots (no per-frame `HashSet` allocations).
6. `game_mode`: matches `survival`, `creative`, `adventure`, `spectator`.
7. `in_world`: optional boolean (`true` requires player in world; `false` requires not in world).

Built-in tips default to general availability (not locked behind advancement/dimension gates).

## 4. Rotation, Cycle Policy & Layout

- **Tip Bag**: Per-context shuffle-bag (random without replacement, respecting `weight`), persisting across screen transitions so tips do not immediately repeat or reset when viewing inventory.
- **Cycle Policy**:
  - `DYNAMIC` (default): computes duration from plain text length (counting Latin words and CJK characters separately, scaled by `readingSpeedMultiplier`, clamped to `[minCycleTimeMs, maxCycleTimeMs]`, defaults `4000`–`15000` ms).
  - `FIXED`: uses `defaultCycleTimeMs` (default `7000` ms).
  - Tip-level `cycle_time` always takes precedence.
- **Layout & Visuals**:
  - 9-point `Tip Anchor` (`TOP_LEFT`, `TOP_CENTER`, `TOP_RIGHT`, `MIDDLE_LEFT`, `MIDDLE_CENTER`, `MIDDLE_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_CENTER`, `BOTTOM_RIGHT`, default `BOTTOM_LEFT`) + `offsetX` / `offsetY` (default `10`, `10`), clamped safely inside viewport, plus optional per-screen `screenPositions` overrides resolved deterministically (specific semantic ID → exact/superclass name → group semantic ID → global).
  - Configurable `maxWidthPercent` (default `0.35f`, clamped `0.15f`–`0.90f`), independent `cardScale` (default `1.0f`, clamped `0.50f`–`1.50f`) and `textScale` (default `1.0f`, clamped `0.50f`–`1.50f`).
  - Lightweight widget avoidance (`avoidScreenWidgets`, default `true`; `minAvoidanceScale`, default `0.65f`, clamped `0.40f`–`1.00f`): shrinks the card at the user's exact anchor down to `minAvoidanceScale` to avoid overlapping visible interactive screen widgets and `AbstractContainerScreen` panels (ignoring non-interactive text labels / `PlainTextButton` branding links and fullscreen backdrops), hiding the tip if it still overlaps.
  - Optional translucent background card (`showBackgroundCard`, default `true`), smooth fade transition (`enableFadeAnimation`, default `true`), and subtle cycle progress bar (`showProgressBar`, default `true`).

## 5. Screens, Interaction & Periodic In-Game Tips

- **Default Enabled Screens**: Loading & connection screens (`GenericMessageScreen`, `ConnectScreen`, `DisconnectedScreen`, `LevelLoadingScreen`, `ReceivingLevelScreen`, `ProgressScreen`), `DeathScreen`, and `InBedChatScreen` (sleeping).
- **Opt-In Screens (off by default)**: `PauseScreen`, `TitleScreen`, `AbstractContainerScreen` (inventories/containers), plus global `screenWhitelist` and `screenBlacklist`.
- **Hover Controls & Clickable Links**:
  - Hovering inside the tip bounds always pauses the cycle timer.
  - Two independent hover button options: `showHoverControls` (default `true`, shows `<` Previous, `⏸/▶` Pause, `>` Next) and `showBrowserButton` (default `false`, independently shows the Tip Browser button).
  - Clicking a `ClickEvent` text segment triggers Minecraft's safe click handling (`handleComponentClicked`, including vanilla confirmation dialog for `open_url`).
  - Unhandled clicks pass through to the underlying screen; never blocks vanilla buttons.
  - Optional keybinds for Next Tip, Previous Tip, and Open Tip Browser (unbound by default or non-conflicting).
- **Periodic In-Game Tips (default disabled)**:
  - When enabled (`periodicTipsEnabled`), fires every `periodicIntervalSeconds` (default `600`) while in-world and unpaused.
  - Supports `CHAT` (formatted via `periodicChatFormat`, default `"&6&l[%title%]&r %text%"`, supporting `&` color/formatting codes, `&&` literal ampersand, and `%prefix%`, `%title%`, `%text%`, `%category%` while preserving rich `ClickEvent`s/keybinds) and `TOAST` (`periodicToastUseTipTitle`, default `true`, using each tip's own title or the generic Tips Reborn title), sharing mute lists with an independent `Tip Bag`.

## 6. Configuration, Tip Browser & Java API

- **Config & Snapshot Persistence**: Atomic Gson write (`config/tips_reborn/config.json`) with `normalize()` clamping and defaults, including one-click `hideBuiltInTips` and `mutedSources` / `mutedTips`. Live-captured screen widget layouts are persisted asynchronously and atomically to `config/tips_reborn/screen_snapshots.json` (bounded to recent/pinned screens) to power the Per-Screen Positions editor without blocking rendering.
- **Optional YACL Config UI**: Accessible via Mod Menu (Fabric) and `IConfigScreenFactory` (NeoForge), with buttons to open the Tip Browser, the interactive draggable **Per-Screen Positions** editor (`ScreenPositionEditorScreen`, backed by the generic 3-tier `ScreenLayoutSnapshotCache`), and the full-width native `ChatFormatEditorScreen` (with placeholder/color quick-insert buttons and live formatted chat preview); graceful fallback screen when YACL is absent (offering direct button to open native Tip Browser + link to YACL).
- **Native Tip Browser Screen**: Works without YACL. Provides search box, clean hierarchical Source (`Built-in`, `Local`, `Local / <subfolder>`, `Pack / <namespace>`) & Category filters, live styled tip preview, crisp pixel-drawn status icons with hover tooltips, color-coded metadata rows (with wrapped long IDs), and one-click mute/unmute for individual tips or sources (persisting immediately to config).
- **Lightweight Java API (`com.euphony.tips_reborn.api`)**:
  - Register custom default screens, custom condition types, custom categories, query loaded tips, and subscribe to reload events.

## 7. Built-in Original Tips & Localization

- Fresh, original, accurate modern Minecraft tips (at least 40+ diverse tips across categories, including dynamic `keybind` components).
- Full translations (UI + config + all built-in tips) in **10 languages**:
  `en_us`, `zh_cn`, `zh_tw`, `ja_jp`, `ko_kr`, `ru_ru`, `es_es`, `de_de`, `fr_fr`, `pt_br`.
- Strict valid JSON across all lang files with 100% key parity verified by automated unit test.

## 8. TDD Test Seams (`common/src/test/java`)

1. `TipParserTest`: Single tip, Tip Bundle inheritance, ID generation, malformed file isolation.
2. `DisplayConditionEvaluatorTest`: `any_of`/`all_of`/`none_of`, exact/namespace/`#tag`/`~regex`, screen superclass matching, `mod_loaded`, `in_world`, `game_mode`, `biomes`, `dimensions`, `advancements`.
3. `TipBagSchedulerTest`: Weighted shuffle-bag without replacement, no immediate repeat on reshuffle, manual next/prev, pause/resume, dynamic CJK & word-count Cycle Policy clamping.
4. `TipLayoutCalculatorTest`: All 9 anchors, offsets, viewport clamping, independent `cardScale`/`textScale`, widget avoidance scaling & hiding, and button/hover hit-testing across all 4 playback/browser control combinations.
5. `TipsRebornConfigTest`: Atomic JSON round-trip, normalization/clamping, `hideBuiltInTips`, and muting tips & sources.
6. `PeriodicMessageFormatterTest`: `&` color/formatting codes, `&&` escaping, `%prefix%`/`%title%`/`%text%`/`%category%` substitution, and `ClickEvent` preservation.
7. `TipCategoryParserTest`: Single-category, bundle array, and object map JSON parsing, color parsing, ID humanization, registry precedence, and hierarchical `TipSourceDescriptor` display.
8. `BuiltInResourcesValidationTest`: Validates every built-in tip/bundle JSON parses cleanly and all 10 language files have valid JSON and 100% key parity with `en_us.json` and all built-in tip translation keys.
