# Settings Menu Redesign Design

Date: 2026-04-10
Project: SuomiTierTagger
Scope: Full redesign of the in-game settings menu across all tabs, plus a new advanced toggle to disable custom pictures and custom suffix text while keeping normal tier labels visible.

## Goal

Replace the current utilitarian settings screen with a cleaner, more professional, modern interface that still fits Minecraft constraints and the mod's existing configuration flow.

The redesign must:

- Apply to the full settings screen, not only `Lisäasetukset`
- Use an `Editorial Metal` visual direction
- Use a `Top Tabs Canvas` layout rather than a sidebar
- Preserve the current four sections and their responsibilities
- Add a global advanced toggle that disables custom nameplate pictures and custom suffix text everywhere at once
- Keep normal tier labels and kit icons working when custom decorations are disabled

## Current Context

The current settings UI is implemented in `AdvancedConfigScreen` with four tab classes:

- `GeneralTab`
- `KitTab`
- `ColorsTab`
- `AdvancedTab`

The current screen uses direct `DrawContext.fill(...)` background rectangles, default `ButtonWidget` and `TextFieldWidget` controls, and hand-placed labels. Each tab renders its own content with limited shared visual structure.

Custom nameplate decorations currently come from two independent rendering paths:

- Custom suffix text is appended in `PlayerEntityMixin#getDisplayName`
- Remote custom pictures are rendered through:
  - `PlayerRankNameplateFeature`
  - `PlayerRankNameplateFeatureEntityLegacy`
  - `PlayerRankNameplateFeatureStateLegacy`

This means the new advanced control must gate both text and image behavior through one shared config value.

## Chosen Direction

### Visual Style

Use an `Editorial Metal` look:

- Dark neutral surfaces
- Restrained warm accent highlights
- Clean borders and layered panels instead of heavy glow
- Strong spacing and alignment
- More polished desktop-app feel than vanilla Minecraft menus

This should feel premium and deliberate, but not flashy.

### Layout

Use a `Top Tabs Canvas` layout:

- Branded header at the top
- Horizontal tab strip beneath the header
- Large unified content canvas below the tabs
- Footer actions anchored separately from the tab content

This keeps the current mental model of tabbed settings while making the screen look intentionally designed instead of stitched together.

## Screen Architecture

`AdvancedConfigScreen` remains the top-level screen controller. It should continue to own tab switching and screen-level save behavior, but it will also become the shared layout shell for the redesigned UI.

The redesigned shell should render these visual regions:

1. Header
2. Tab strip
3. Main content canvas
4. Footer action row

The tab classes remain separate so existing responsibilities stay isolated:

- `GeneralTab` handles mod enabled state, draw distance, and self visibility
- `KitTab` handles kit selection
- `ColorsTab` handles tier color editing
- `AdvancedTab` handles refresh/update/reset actions and the new custom-decorations toggle

This preserves maintainability while allowing a single shared theme layer to define spacing, panel framing, section headers, and control alignment.

## Shared Theme Layer

The redesign should introduce a shared screen-level visual system instead of each tab drawing unrelated elements independently.

The shared theme layer should provide:

- Consistent content bounds for all tabs
- Reusable section card framing
- Shared label alignment rules
- Shared row spacing
- Shared footer button placement
- Shared muted help text treatment
- Clear active/inactive tab states

This does not require fully custom widget classes. The preferred approach is to keep Minecraft controls where possible and improve the surrounding shell, sizing, grouping, and rendering so the menu becomes cohesive without creating unnecessary widget complexity.

## Tab Content Design

### Yleiset

`Yleiset` should be reorganized into one clean card or two balanced cards, depending on available width.

Content:

- Mod enabled toggle
- Draw distance input
- Show self toggle

Design intent:

- Core controls should be easy to scan first
- Labels and controls should align consistently
- Help copy should be shorter and cleaner than the current multi-line overlay text

### Kitti Valinta

`Kitti Valinta` keeps its current responsibility but should visually match the rest of the screen.

Design intent:

- Present the selected kit clearly
- Avoid the current sparse utilitarian appearance
- Keep selection controls centered and obvious
- Use the same card and spacing language as other tabs

### Värit

`Värit` remains the most data-dense tab, so the redesign should improve readability rather than radically change behavior.

Content:

- HT and LT color rows
- Text input fields
- Clickable color previews

Design intent:

- Keep two-column editing because it matches the data
- Improve headers and grouping so HT/LT columns are easier to compare
- Treat each row as a structured setting row instead of floating labels and inputs
- Preserve the current color picker interaction

### Lisäasetukset

`Lisäasetukset` becomes a better-structured advanced actions/settings tab.

Content:

- Refresh interval input
- Auto-update toggle
- Force refresh action
- New custom-decorations toggle
- Reset-to-defaults action

Design intent:

- Group normal settings separately from destructive actions
- Give the new custom-decorations toggle a clear label and short explanatory copy
- Keep reset visually distinct so it reads as a higher-risk action

## New Setting: Custom Decorations Toggle

Add one persisted config flag to control visibility of custom nameplate decorations.

Required semantics:

- `showCustomDecorations = true` by default

This setting controls:

- Custom suffix text from remote data
- Remote custom nameplate pictures

This setting does not control:

- Tier labels
- Tier colors
- Kit icons
- Core mod enabled/disabled state

### Runtime Behavior

When custom decorations are enabled:

- Existing behavior remains unchanged
- Custom suffix text follows the current append behavior
- Remote custom pictures follow the current load and render behavior

When custom decorations are disabled:

- `PlayerEntityMixin` must not append custom suffix text
- `PlayerRankNameplateFeature` must not request or draw remote images
- `PlayerRankNameplateFeatureEntityLegacy` must not request or draw remote images
- `PlayerRankNameplateFeatureStateLegacy` must not request or draw remote images

The result should be clean:

- No extra trailing space where custom text would have been
- No empty image box
- No partial behavior where text is hidden but images still render, or the reverse

## Config And Data Flow

The redesign should keep the existing config model rather than introducing a separate settings system.

Required config work:

- Add the new custom-decorations field to `ConfigManager.ConfigData`
- Give it a default value that preserves current visual behavior
- Include it in config normalization/defaulting logic
- Include it in write-back comparison logic

Save flow should remain centered through the screen/tab save pattern:

- `AdvancedConfigScreen#saveAllSettings()` remains the screen-level save trigger
- Each tab updates its own temporary state and persists through current config pathways

Where the existing code repeats ad hoc JSON writes inside tabs, the redesign can simplify that logic only when it directly supports this UI work and does not change user-visible behavior or broaden scope into a general config refactor.

## Rendering And Interaction Design

The redesigned screen should render as a unified custom panel over the game instead of a plain dark rectangle.

Visual requirements:

- Strong header hierarchy
- Cleaner tab strip with clear active state
- Panel-like content cards
- More whitespace and clearer grouping
- Footer actions separated from settings rows

Interaction requirements:

- Existing keyboard and mouse behavior must remain functional
- Tab switching must preserve temporary selection state as it does today
- Color preview clicking must still open the picker
- Numeric text fields must still accept manual entry
- Reset must still reload visible state after restoring defaults

## Error Handling

Invalid input must remain non-destructive.

Rules:

- Numeric fields retain the last valid value if the current text is invalid
- No broken config values should be written because of partial text entry
- The new decorations toggle must fail safe through default config behavior if missing from older config files
- If remote image data exists but custom decorations are disabled, rendering must skip it silently

## Testing Scope

Manual verification for implementation must cover:

1. The redesigned shell appears across all four tabs with consistent layout and footer actions.
2. `Yleiset` still saves enabled state, draw distance, and show-self settings.
3. `Kitti Valinta` still preserves and saves the selected kit.
4. `Värit` still edits, previews, and persists HT/LT colors correctly.
5. `Lisäasetukset` still saves refresh interval and auto-update.
6. The new custom-decorations toggle disables custom suffix text.
7. The new custom-decorations toggle disables remote custom images.
8. Tier labels and kit icons still render when custom decorations are disabled.
9. Reset to defaults restores the new setting to its default enabled state.
10. No extra spacing or blank decoration artifacts remain after disabling custom decorations.

## Implementation Boundaries

In scope:

- Redesign the full settings screen across all tabs
- Introduce a shared visual shell and consistent layout system
- Add the new advanced custom-decorations toggle
- Wire the new flag into text and image nameplate rendering paths

Out of scope:

- Replacing the full config backend
- Reworking rank-fetching logic
- Changing the semantics of tier labels or kit selection
- Altering the color picker feature beyond visual integration
- Broad unrelated refactors in rendering or networking

## Recommendation

Implement this as a shared theme layer on top of the existing tab architecture.

That gives the project:

- A full-menu visual upgrade
- Low enough implementation risk to stay practical
- Clean separation between screen shell, tab content, and config behavior
- One consistent advanced switch for disabling custom pictures and custom suffix text

This is the best balance between polish, maintainability, and delivery speed for the current codebase.
