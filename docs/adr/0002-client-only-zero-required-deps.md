# Client-Only Architecture With Zero Required Runtime Dependencies

Tips Reborn is a strictly client-side mod built with Architectury Loom (`common`, `fabric`, `neoforge`) using Java `ServiceLoader` SPI and atomic Gson configuration, requiring no runtime library dependencies (no Architectury API, Bookshelf, or Prickle). Optional YACL provides the rich configuration screen while the Tip Browser runs on vanilla Minecraft UI.

## Considered Options

- **Require library mods (Bookshelf/Prickle or Architectury API + YACL):** Reduces boilerplate slightly but forces players and modpacks to install extra runtime dependencies for a lightweight client QOL mod and slows updates across Minecraft releases (`1.21.1` through `26.4`).
- **Dual client/server mod for server-broadcast tips:** Enables server-pushed chat tips and tip book items, but breaks pure client-side installability and introduces network protocol compatibility burden across versions.
- **Client-only, zero required dependencies (chosen):** Matches the proven `Better-Client` architecture, works on any vanilla or modded server without server-side installation, and keeps multi-version porting fast.

## Consequences

- Periodic in-game chat/toast tips operate entirely client-side from locally loaded Tip Sources rather than server broadcasts.
- Platform hooks must remain thin and isolated behind `ServiceLoader` SPI and per-loader entrypoints.
