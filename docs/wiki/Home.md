# Tips Reborn Wiki

Welcome to the **Tips Reborn** guide! Tips Reborn is a client-side Minecraft mod for **Fabric** and **NeoForge** with zero required third-party library mods (only standard Fabric API on Fabric).

---

## 1. Quick Start (Players)

1. Drop **Tips Reborn** into your `mods` folder and launch Minecraft.
2. Tips automatically appear on loading, connecting, disconnected, progress, death, and sleeping screens (Pause, Title, and Container screens can be enabled in settings).
3. **Hover over a tip** on interactive screens to pause cycling and reveal quick playback controls (**Previous**, **Pause/Resume**, **Next**), plus an optional **Tip Browser** shortcut button.
4. **Configure visually**: Install optional **YetAnotherConfigLib (YACL)** (plus **Mod Menu** on Fabric) to adjust anchor position, offsets, card style, progress bar, reading speed, enabled screens, one-click built-in tip hiding, and periodic in-game tips.
5. **Mute unwanted tips in one click**: Open the **Tip Browser** (from the keybind, config screen, or optional hover button) to search tips, preview them, and mute individual tips or sources (or toggle **Hide Built-in Tips** in General settings).

---

## 2. Adding Custom Tips

Tips Reborn loads tips from **two sources** and reloads them live when you press **`F3 + T`**:

| Source | Path | Namespace Rule |
| --- | --- | --- |
| **Local Folder** (no resource pack needed) | `config/tips_reborn/tips/<file>.json`<br>`config/tips_reborn/tips/<ns>/<file>.json` | Root files use `local`; files inside a subfolder use `<ns>` |
| **Resource Pack** | `assets/<namespace>/tips_reborn/<path>.json` | Uses `<namespace>` from the asset folder |

> **Note:** Tips Reborn uses its own clean-slate format (`tips_reborn`) and does not load legacy `tipsmod` resource pack files.

### Option A: Single Tip File

Best when you want one tip per file or want a resource pack to override a specific tip ID (`<namespace>:<path>`).

```json
{
  "category": "tips_reborn:exploration",
  "title": {
    "text": "Modpack Tip",
    "color": "gold",
    "bold": true
  },
  "text": [
    { "text": "Press " },
    { "keybind": "key.inventory", "color": "aqua" },
    { "text": " to open your inventory, or check the " },
    {
      "text": "Wiki",
      "color": "yellow",
      "underlined": true,
      "click_event": {
        "action": "open_url",
        "url": "https://minecraft.wiki"
      }
    },
    { "text": "." }
  ],
  "weight": 2,
  "cycle_time": 8000
}
```

### Option B: Tip Bundle File (Multiple Tips in One File)

Best for modpacks and personal collections — put dozens of tips in a single JSON file with shared defaults.

```json
{
  "defaults": {
    "category": "mypack:getting_started",
    "title": { "text": "Pack Guide", "color": "aqua", "bold": true },
    "conditions": {
      "mod_loaded": { "any_of": ["create"] }
    }
  },
  "tips": [
    {
      "id": "ponder",
      "text": { "text": "Hold W on Create blocks in your inventory to Ponder how they work." }
    },
    {
      "id": "wrench",
      "text": { "text": "Use a Wrench to rotate or quickly pick up mechanical components." },
      "weight": 2
    }
  ]
}
```

Each entry receives the ID `<namespace>:<id>` (or `<namespace>:<file_path>#<index>` if `id` is omitted). Any field set on an individual entry overrides `defaults`.

### Tip Field Reference

| Field | Required | Description |
| --- | --- | --- |
| `text` | Yes | Minecraft text component (`string`, object, or array). Supports `translate`, `keybind`, colors, and `click_event`. |
| `title` | No | Custom header text component. Defaults to the category title or global default title. |
| `category` | No | Category identifier (e.g. `tips_reborn:combat`) used for badge styling and Tip Browser filtering. |
| `weight` | No | Positive integer weight for shuffle-bag selection (default `1`). |
| `cycle_time` | No | Fixed display duration in milliseconds. Omit to use the global Cycle Policy (dynamic or fixed). |
| `conditions` | No | Display Condition object controlling when this tip is eligible to appear. |

### Custom Tip Categories

Define custom categories with display titles and accent colors (reloaded with `F3 + T`) in either:

- **Local config**: `config/tips_reborn/categories.json` (bundle/map) or `config/tips_reborn/categories/<name>.json`
- **Resource packs**: `assets/<namespace>/tips_reborn_categories/<path>.json`

```json
{
  "categories": [
    {
      "id": "mypack:getting_started",
      "title": "Getting Started",
      "color": "#38BDF8"
    }
  ]
}
```

Unregistered custom categories automatically fall back to a matching translation key (`<ns>.category.<path>`) if present, or a clean humanized title (`getting_started` → `Getting Started`) with a deterministic accent color — never leaking raw translation keys.

---

## 3. Display Conditions

Every rule group inside `conditions` supports `any_of`, `all_of`, and `none_of` arrays:

```json
{
  "conditions": {
    "screens": {
      "any_of": ["tips_reborn:default", "minecraft:sleeping"]
    },
    "mod_loaded": {
      "all_of": ["jei"],
      "none_of": ["rei"]
    },
    "dimensions": {
      "any_of": ["minecraft:the_nether"]
    },
    "biomes": {
      "any_of": ["#minecraft:is_ocean", "~.*forest.*"]
    },
    "advancements": {
      "none_of": ["minecraft:story/enter_the_nether"]
    },
    "game_mode": {
      "any_of": ["survival", "adventure"]
    },
    "in_world": true
  }
}
```

### Supported Condition Types

- **`screens`**: Matches built-in group `tips_reborn:default`, semantic vanilla screen IDs (`minecraft:loading`, `minecraft:connecting`, `minecraft:disconnected`, `minecraft:progress`, `minecraft:generic_message`, `minecraft:pause`, `minecraft:death`, `minecraft:sleeping`, `minecraft:title`, etc.), simple class names, full class names, or superclass names.
- **`mod_loaded`**: Matches loaded mod IDs (`any_of` / `all_of` / `none_of`).
- **`biomes` / `dimensions`**: Matches exact IDs (`minecraft:plains`), namespaces (`minecraft`), tags (`#minecraft:is_forest`), or regex (`~pattern`). Requires the player to be in a world.
- **`advancements`**: Matches completed client advancements by exact ID, namespace, or `~regex`.
- **`game_mode`**: Matches `survival`, `creative`, `adventure`, or `spectator`.
- **`in_world`**: Boolean (`true` = only while in a world; `false` = only outside a world, e.g. title/connecting screens).

---

## 4. Configuration (`config/tips_reborn/config.json`)

All options can be edited via **YACL** in-game or directly in `config/tips_reborn/config.json`:

- **Layout & Style**: `anchor` (9-point grid: `BOTTOM_LEFT`, `BOTTOM_CENTER`, `BOTTOM_RIGHT`, `TOP_LEFT`, etc.), `offsetX`, `offsetY`, `screenPositions` (per-screen anchor & offset overrides editable via the interactive drag-and-drop **Per-Screen Positions** editor with live screen layout snapshots), `maxWidthPercent`, `cardScale` (`0.50`–`1.50`), `textScale` (`0.50`–`1.50`), `avoidScreenWidgets` (default `true`, avoids interactive widgets and inventory/container GUI panels), `minAvoidanceScale` (`0.40`–`1.00`, default `0.65`), `showBackgroundCard`, `enableFadeAnimation`, `showProgressBar`, `showHoverControls` (Previous / Pause / Next, default `true`), `showBrowserButton` (Tip Browser shortcut, default `false`).
- **Cycle Policy**: `cycleMode` (`DYNAMIC` or `FIXED`), `defaultCycleTimeMs`, `minCycleTimeMs`, `maxCycleTimeMs`, `readingSpeedMultiplier`.
- **Screens**: Toggle default screens individually (Loading, Death, and Sleeping on by default; Pause, Title, and Container screens opt-in) plus `screenWhitelist` / `screenBlacklist`.
- **Filtering**: `hideBuiltInTips` (one-click toggle), `mutedSources`, and `mutedTips` (also toggleable from the in-game Tip Browser).
- **Periodic In-Game Tips**: `periodicTipsEnabled` (default `false`), `periodicIntervalSeconds` (default `600`), `periodicStyle` (`CHAT` or `TOAST`), `periodicChatFormat` (default `"&6&l[%title%]&r %text%"`, supporting `&` color/format codes, `&&`, and `%prefix%`/`%title%`/`%text%`/`%category%`, editable via the built-in full-width visual **Chat Format Editor** with quick-insert buttons and live preview), and `periodicToastUseTipTitle` (default `true`).

---

## 5. For Mod Developers (Java API)

Mods can integrate with `com.euphony.tips_reborn.api` without hard-coding internals:

- Register additional default display screens via `TipsRebornAPI.registerDefaultScreen(...)`.
- Register custom `DisplayCondition` codecs via `TipsRebornAPI.registerConditionType(...)`.
- Register custom `TipCategory` definitions via `TipsRebornAPI.registerCategory(...)`.
- Query loaded tips or listen to tip reload events via `TipsRebornAPI.getLoadedTips()` and `TipsRebornAPI.registerReloadListener(...)`.
- Or simply bundle static tip files in your mod's `assets/<your_mod_id>/tips_reborn/*.json` — no Java dependency required!
