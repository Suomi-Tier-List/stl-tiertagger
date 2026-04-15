# STT Popup Redesign Design

Date: 2026-04-15
Project: SuomiTierTagger
Scope: Visual redesign of the `/stt` command result popup so it aligns with the newer settings menu style while staying compact and centered.

## Goal

Redesign the `/stt` lookup popup to feel like it belongs to the same UI family as the settings menu.

The redesign must:

- Keep the popup compact and centered
- Borrow the settings menu's palette, border treatment, and miniature header structure
- Preserve the current lookup behavior and data content
- Prefer geometric rounded-square styling over circular profile-card styling
- Use circles only if they are already present and clearly low-cost; otherwise use rigid square-based shapes

## Current Context

The `/stt` popup is implemented in `src/main/java/com/tiertagger/screen/SttPlayerLookupScreen.java`.

The current popup already has some polished custom rendering:

- Custom panel shell using `OverlayTheme`
- Centered player profile stack
- Circular avatar frame and circular image masking
- Circular kit tier chips
- Compact tier card beneath the player summary

The settings menu redesign established a stronger visual language in `AdvancedConfigScreenBase`:

- Dark layered shell surfaces
- Warm accent line and restrained metallic accent color
- Structured header strip
- Cleaner card framing and borders
- More deliberate spacing and section separation

The `/stt` popup should inherit that language without becoming a full-screen menu.

## Chosen Direction

### Visual Style

Use the same `Editorial Metal` family as the settings menu, but condensed into a popup:

- Dark neutral background surfaces
- Warm accent line near the top edge
- Clean borders instead of glow-heavy treatment
- A compact branded header area
- Geometric shapes over decorative profile-card circles

The popup should feel like a small utility panel, not a hero card.

### Layout

Keep the popup as a compact centered lookup card.

The shell should have four vertical regions:

1. Outer popup frame
2. Miniature header strip
3. Centered profile summary block
4. Tier results card

This preserves the current scanning order while making the shell feel more deliberate and settings-like.

## Screen Structure

`SttPlayerLookupScreen` remains the only screen involved. No new screen controller or reusable widget system is required for this redesign.

The revised popup should render:

1. A compact shell panel using `OverlayTheme` colors and borders
2. A small branded header with:
   - `SuomiTierTagger`
   - an `STT Lookup` or equivalent lookup-result title
   - the existing `Sulje` action button
3. A centered profile block containing:
   - player bust
   - player name
   - overall best label
   - overall best tier
4. A compact tier card for kit-specific tier entries

The popup should stay visually denser than the settings menu and should not introduce tab-like layout elements.

## Geometry And Styling

### Chosen Shape Language

Use rounded-square geometry as the default shape language:

- Avatar frame becomes rounded-square
- Bust image clipping becomes rounded-square
- Tier icon chips become rounded-square
- Close button can remain rectangular or pill-like, depending on the existing Minecraft button treatment

This is the selected direction because it keeps the popup compact and stable while matching the settings menu more closely than the current circular profile-card treatment.

### Circle Usage Rule

The popup currently has efficient cached circle rendering helpers. Those can remain in the file if needed for compatibility or fallback, but the redesign should not depend on circles for the primary UI shape language.

If any shape requires more complex masking or extra rendering passes than the current implementation already uses, prefer the simpler square-based alternative.

## Content Design

### Header

The header should be a miniature settings-style header, not a decorative banner.

Requirements:

- Small branded kicker or top label
- Clear lookup title
- Compact close button aligned to the right
- Thin accent line consistent with the settings shell

The header should visually anchor the popup without making it much taller.

### Profile Summary

The profile area remains centered.

Requirements:

- Keep player name prominent
- Keep `Overall best` as the primary summary label
- Keep the overall tier visually emphasized through scale and tier color
- Preserve the current `not found` messaging path

The profile block should use tighter spacing than the current implementation so the miniature header can fit without increasing total popup height much.

### Tier Results

The kit tier section remains a single card below the summary.

Requirements:

- Keep the existing canonical kit order
- Keep tier values centered under each kit icon
- Preserve muted styling for missing tiers
- Keep the tier card compact and centered

The tier card should read as a structured result panel rather than a row of floating icons.

## Rendering Changes

The redesign should stay within the rendering complexity already proven by the current popup.

Preferred rendering primitives:

- `OverlayTheme.drawPanel(...)`
- rectangle fills
- simple border fills
- compact rounded-square approximations if needed
- existing texture drawing for kit icons and bust images

Avoid introducing:

- heavy blur effects
- animated decorative elements
- expensive per-frame geometry beyond the current popup's complexity

### Avatar Rendering

Remote bust images should still be supported. The visual change is the frame and mask shape:

- Remote bust image should be clipped to a rounded-square frame
- Fallback skin bust should be rendered inside the same rounded-square frame
- The outer frame should use the settings-style accent and border language

If rounded-square masking becomes awkward with the current helper structure, a plain inset square crop is acceptable so long as the result still looks deliberate and clean.

### Tier Chip Rendering

Each kit slot should move from a circle chip to a rigid compact chip:

- dark chip backdrop
- thin border
- kit icon centered inside
- tier code centered below

Rounded corners are acceptable, but the chip should read as square-based, not circular.

## Layout Constraints

The redesign must remain compact.

Rules:

- Width should stay close to the current popup width
- Height should not grow dramatically
- Spacing should tighten where needed to offset the new header strip
- The popup should still fit comfortably on smaller Minecraft window sizes

If a design choice makes the popup significantly taller, it should be reduced or removed.

## Behavior Preservation

This redesign does not change lookup logic.

The following behavior must remain unchanged:

- Rank lookup data collection
- Overall best fallback from kit tiers
- Canonical kit ordering
- Not-found detection
- Texture selection for kit icons
- Close behavior
- Non-pausing overlay behavior

The redesign is visual only.

## Error Handling

Existing failure behavior should remain intact.

Rules:

- Missing ranking data still shows the current not-found messaging
- Missing bust image still falls back to the player skin bust
- Missing player list entry still uses offline/default skin behavior
- Rendering should fail soft if remote bust data is unavailable

No additional user-facing error state is needed for this redesign.

## Testing Scope

Manual verification for implementation must cover:

1. The popup stays centered and compact on normal window sizes.
2. The new shell clearly resembles the settings menu through palette, border, and header treatment.
3. The avatar and tier chips use the new rigid rounded-square styling.
4. A valid player still shows name, overall best tier, and kit tier entries correctly.
5. A player without ranking data still shows the not-found state cleanly.
6. Remote bust images still render when available.
7. Fallback skin bust still renders when remote bust images are unavailable.
8. The `Sulje` button still closes the popup correctly.

## Implementation Notes

Implementation should stay focused on `SttPlayerLookupScreen`.

Allowed supporting changes:

- add small helper methods inside the same file for rounded-square framing or masking
- reuse `OverlayTheme` constants more directly
- adjust layout constants and naming for the new header/body structure

Avoid unrelated refactors or expanding this work into a general overlay framework.
