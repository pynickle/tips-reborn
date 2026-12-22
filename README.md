# Tips Reborn

[![CurseForge](https://img.shields.io/badge/CurseForge-f16436?style=for-the-badge&logo=curseforge&logoColor=white)](https://www.curseforge.com/minecraft/mc-mods/tips-reborn)
[![Modrinth](https://img.shields.io/badge/Modrinth-1bd96a?style=for-the-badge&logo=modrinth&logoColor=white)](https://modrinth.com/mod/tips-reborn)
[![License: AGPL v3](https://img.shields.io/badge/License-AGPL_v3-blue.svg?style=for-the-badge)](https://www.gnu.org/licenses/agpl-3.0)

**Tips Reborn** is a modern, **_client-side_** Minecraft mod for **Fabric** and **NeoForge** that displays helpful, customizable gameplay tips on loading screens, pause menus, death screens, sleeping screens, and more — with **zero required third-party library mods** (only standard Fabric API on Fabric).

Reimagined from the ground up with community feedback in mind, Tips Reborn combines a clean multi-tip JSON system, rich layout customization, interactive controls, and an in-game Tip Browser for both players and modpack authors.

Full usage guides, JSON schemas, and condition references are available on the **[GitHub Wiki](https://github.com/pynickle/tips-reborn/wiki)** (also mirrored in [docs/wiki/Home.md](docs/wiki/Home.md)).

## Key Features

- **Zero Required Third-Party Library Mods**: Pure client-side mod with no mandatory library mods (only standard Fabric API is required on Fabric). Works seamlessly on singleplayer and multiplayer servers without server installation.
- **Smart Shuffle-Bag Rotation**: Uses a per-context shuffle bag (random selection without replacement) so tips never repeat back-to-back or reset unexpectedly when opening menus.
- **Dynamic Reading Duration**: Automatically adjusts how long each tip stays on screen based on text length (supporting both word-based and CJK character-based languages), or switch to a fixed duration at any time.
- **Flexible Layout & Visual Polish**:
  - 9-point screen anchor positioning (corners, edge centers, center) with custom X/Y offsets and max width percentage — easily avoid overlapping with loading screen mods.
  - Optional translucent card background, smooth fade transitions, and a subtle cycle progress bar.
- **Interactive Controls & Clickable Links**:
  - Hover over a tip to pause cycling and reveal minimal Previous / Pause / Next playback controls (plus an optional independent Tip Browser button) without blocking underlying screen buttons.
  - Full support for Minecraft text components, including dynamic `keybind` placeholders and clickable URL links (`click_event`) with vanilla confirmation dialogs.
- **Expanded Screens & Smart Conditions**:
  - Enabled by default on loading, connecting, disconnected, progress, generic message, death, and **sleeping** screens — with optional toggles for the pause menu, title screen, container screens, and global screen allow/deny lists.
  - Rich display conditions: `screens` (semantic IDs, class names, and superclass matching), `mod_loaded`, `biomes`, `dimensions`, `advancements`, `game_mode`, and `in_world` with `any_of` / `all_of` / `none_of`, `#tag`, and `~regex` support.
- **In-Game Tip Browser & Custom Categories**: Search, filter by source (`Built-in`, `Local / <folder>`, `Pack / <namespace>`) or category, preview tips live, inspect condition status icons, define custom categories with custom names and accent colors, and mute individual tips, categories, or sources in one click — plus a one-click toggle to hide built-in tips.
- **Optional Periodic In-Game Tips**: Disabled by default; optionally show tips periodically in Chat (with customizable `&`-color templates and `%prefix%` / `%title%` / `%text%` / `%category%` placeholders) or as a Toast notification (using each tip's own title or a generic header) while playing.
- **Effortless Custom Tips (No Resource Pack Needed)**: Drop single-tip or multi-tip **Tip Bundle** JSON files directly into `config/tips_reborn/tips/` — or ship them in resource packs at `assets/<namespace>/tips_reborn/` — and reload live with `F3 + T`.
- **Fresh Built-in Tips in 10 Languages**: Original modern Minecraft tips localized in English (`en_us`), Simplified Chinese (`zh_cn`), Traditional Chinese (`zh_tw`), Japanese (`ja_jp`), Korean (`ko_kr`), Russian (`ru_ru`), Spanish (`es_es`), German (`de_de`), French (`fr_fr`), and Brazilian Portuguese (`pt_br`).

## Supported Versions & Branches

| Minecraft Version | Mod Version | Branch | Java | Loaders | Status |
| --- | --- | --- | --- | --- | --- |
| `26.4` | `4.x.x` | `master` | Java 25 | Fabric, NeoForge | Active (Primary) |
| `26.2` | `3.x.x` | `mc-26.2` | Java 25 | Fabric, NeoForge | Active |
| `26.1`–`26.1.2` | `2.x.x` | `mc-26.1.2` | Java 25 | Fabric, NeoForge | Active |
| `1.21.1` | `1.x.x` | `mc-1.21.1` | Java 21 | Fabric, NeoForge | Active |

## Configuration & Optional Dependencies

- **No required third-party library mods** — only standard Fabric API is required on Fabric; on NeoForge, install the jar and play immediately.
- Install **[YetAnotherConfigLib (YACL)](https://modrinth.com/mod/yacl)** for the full visual in-game configuration screen (optional, strongly recommended). On Fabric, install **Mod Menu** alongside YACL to access settings from the mods list.
- The built-in **Tip Browser** works natively even without YACL.
- All settings are stored cleanly in `config/tips_reborn/config.json`.

## Development & Building

Built with Architectury Loom (`common`, `fabric`, `neoforge`). Compile all modules and run unit tests:

```bash
./gradlew :common:compileJava :fabric:compileJava :neoforge:compileJava :common:test
```

Have feedback, custom tip ideas, or bug reports? Open an issue or join the [Discord](https://discord.gg/J2TwHucyzk).

## License & Acknowledgements

- Licensed under the **GNU Affero General Public License v3.0 (AGPL-3.0)**. See [LICENSE](LICENSE) for details.
- Inspired by [Tips](https://github.com/Darkhax-Minecraft/Tips) by Darkhax. Tips Reborn is an independent, clean-room implementation with a new architecture, original tip content, and expanded features.
