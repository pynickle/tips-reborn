# Tips Reborn

The client-side domain for discovering, filtering, scheduling, and presenting contextual gameplay tips across Minecraft screens and optional in-game notifications.

## Language

### Content & Loading

**Tip**:
A single informational item containing body text, an optional title, an optional **Tip Category**, optional **Display Conditions**, a selection weight, and optional timing overrides.
_Avoid_: Hint, tooltip, message, entry

**Tip Bundle**:
A single file declaring a collection of **Tips** with optional shared defaults such as title, **Tip Category**, **Display Conditions**, weight, or cycle duration.
_Avoid_: Pack, array file, tip list file

**Tip Category**:
A named classification assigned to a **Tip** for visual badge styling and filtering in the **Tip Browser**.
_Avoid_: Tag, group, section

**Tip Source**:
A configured origin from which **Tips** and **Tip Bundles** are loaded during client resource reload, including built-in mod assets, resource packs, and the local configuration directory.
_Avoid_: Provider, loader, folder

### Filtering & Scheduling

**Display Condition**:
A boolean rule set governing whether a **Tip** is eligible for presentation in the current client context, evaluated across **Screen Targets**, loaded mods, biomes, dimensions, advancements, game mode, or world state.
_Avoid_: Filter, predicate, requirement

**Screen Target**:
A screen matcher referenced by a **Display Condition** or screen filter, identifying screens by semantic identifier, built-in group, class name, or base class inheritance.
_Avoid_: Menu ID, GUI filter, screen string

**Tip Bag**:
A shuffled queue of eligible **Tips** drawn without replacement until exhausted, then reshuffled to prevent immediate repetition.
_Avoid_: Pool, list, cache, rotation

**Cycle Policy**:
The rule determining how long a **Tip** stays visible before advancing, using either dynamic reading-time estimation or a fixed duration unless overridden on the **Tip**.
_Avoid_: Timer mode, speed setting, interval mode

### Presentation & Inspection

**Tip Anchor**:
One of the nine screen anchor points (corners, edge centers, or screen center) combined with pixel offsets that positions the rendered **Tip** card.
_Avoid_: Alignment, corner, placement

**Tip Browser**:
An in-game screen for searching, filtering, previewing, inspecting **Display Condition** status, and muting loaded **Tips**, **Tip Categories**, or **Tip Sources**.
_Avoid_: Tip list, tip viewer, catalog
