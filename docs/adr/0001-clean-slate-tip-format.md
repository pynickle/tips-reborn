# Clean-Slate Tip Format Without Legacy Compatibility

Tips Reborn uses its own resource path (`assets/<namespace>/tips_reborn/`) and local directory (`config/tips_reborn/tips/`) with a unified single-tip and Tip Bundle schema, rather than maintaining backward compatibility with Darkhax's original `tipsmod` resource pack format (`assets/<namespace>/tips/` and `tipsmod:simple`).

## Considered Options

- **Dual-path compatibility with `tipsmod`:** Load legacy `assets/<namespace>/tips/*.json` alongside the new format. Rejected because legacy files lack bundle support, mix incompatible schema revisions (`title`/`tip` vs `type: tipsmod:simple`), and introduce ambiguous namespace/override collisions with the original mod if both are referenced in packs.
- **Clean-slate `tips_reborn` format (chosen):** Define one modern, cohesive schema supporting both single-tip overrides and multi-tip bundles, plus a zero-packaging local folder for modpack authors and players.

## Consequences

- Existing `tipsmod` resource packs will not load automatically without conversion to the `tips_reborn` format.
- Tip parsing, validation, error reporting, and schema evolution stay simple and free of legacy workarounds.
