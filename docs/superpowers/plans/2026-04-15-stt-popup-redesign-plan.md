# STT Popup Redesign Implementation Plan

Date: 2026-04-15
Project: SuomiTierTagger
Related spec: `docs/superpowers/specs/2026-04-15-stt-popup-redesign-design.md`

## Scope

Implement the approved `/stt` popup redesign as a visual-only change centered on `SttPlayerLookupScreen`.

Primary goal:

- make the popup feel like a compact sibling of the redesigned settings menu

Non-goals:

- no lookup logic changes
- no config changes
- no general overlay framework refactor
- no theme-system rewrite

## Files In Scope

Primary implementation target:

- `src/main/java/com/tiertagger/screen/SttPlayerLookupScreen.java`

Reference-only context:

- `src/main/java/com/tiertagger/ui/OverlayTheme.java`
- `src/main/java/com/tiertagger/config/AdvancedConfigScreenBase.java`

Expected write scope:

- `SttPlayerLookupScreen.java` only

## Plan

### 1. Restructure popup layout around a miniature header shell

Update `layout()` and the `Layout` record in `SttPlayerLookupScreen` so the popup is split into explicit regions:

- outer shell
- compact header strip
- centered profile summary block
- tier card block

Implementation details:

- keep popup width close to the current `312-344` range
- add dedicated header measurements instead of baking everything into `topPad`
- reserve vertical space for a small branded title area and right-aligned close button
- tighten spacing in the summary block so total height stays close to the current popup

Why first:

- all rendering methods depend on the layout contract

### 2. Replace the current profile-card shell with settings-like framing

Refactor `render(...)` so the popup shell more closely mirrors the settings screen language from `AdvancedConfigScreenBase`:

- keep `OverlayTheme.drawPanel(...)` as the main shell primitive
- keep the top highlight and accent line treatment
- draw a distinct compact header band inside the shell
- add header text for brand and lookup title

Implementation details:

- preserve the existing scrim path via `OverlayTheme.drawScrim(...)`
- keep the popup centered and non-pausing
- avoid introducing custom widgets for header chrome

### 3. Convert avatar framing from circular to rounded-square

Replace the circular avatar presentation used by:

- `drawProfileHeader(...)`
- `drawBust(...)`
- `drawFallbackSkinBust(...)`
- `drawAvatarFrame(...)`
- `drawTextureCircleMask(...)`
- `applyCircleMask(...)`

Target result:

- avatar frame becomes rounded-square
- remote bust render is clipped or cropped into the new shape
- fallback skin bust also fits the same shape

Implementation approach:

- prefer simple square or rounded-square masking/cropping over complex geometry
- if true rounded-square masking is too awkward in Minecraft draw primitives, use a clean inset square crop with a rounded-square outer frame
- keep the remote bust loading path unchanged

Decision rule:

- preserve visual cleanliness over geometric perfection
- do not add expensive per-frame masking logic

### 4. Convert tier chips from circular icons to rigid compact chips

Replace `drawTierChip(...)` so each kit entry reads as a square-based utility chip instead of a circle badge.

Target result:

- dark compact chip background
- thin border
- centered kit icon
- centered tier text below
- muted inactive styling remains intact

Implementation details:

- preserve current kit icon textures from `textureForKit(...)`
- preserve current tier color mapping from `ConfigManager.colorFor(...)`
- keep slot spacing close to current values so the tier row still fits in one compact card

### 5. Keep behavior paths unchanged while adapting states to the new layout

Do not change any data construction or selection logic in:

- `buildResult(...)`
- `findBestKitTier(...)`
- `tierScore(...)`
- `canonicalKitOrder()`
- `findPlayerEntry(...)`

Only adjust rendering/layout behavior for:

- valid ranked player state
- not-found state
- no-kit-tier-data state

Implementation details:

- keep `notFound` messaging intact
- keep overall tier emphasis intact
- keep the close button behavior intact
- keep `shouldPause()` and `renderBackground(...)` behavior intact

### 6. Remove or leave obsolete circle helpers based on final implementation

After the new square-based rendering is in place, review circle-specific helpers:

- `CIRCLE_SPAN_CACHE`
- `circleSpans(...)`
- `fillCircle(...)`
- `drawCircleOutline(...)`
- `applyCircleMask(...)`
- `drawTextureCircleMask(...)`

Rules:

- remove helpers that are no longer used
- keep only helpers still required by the final implementation
- do not keep dead rendering code around for nostalgia

## Verification Plan

### Manual checks

Run the client and verify:

1. `/stt <valid player>` opens a compact centered popup.
2. The popup shell clearly matches the settings menu palette and framing.
3. The header includes miniature branding/title treatment and a working `Sulje` button.
4. The avatar frame reads as rounded-square or square-based rather than circular.
5. The tier row uses rigid square-based chips rather than circular chips.
6. Overall tier coloring still reflects config-defined tier colors.
7. `/stt <unknown player>` still shows the not-found state cleanly.
8. A player with missing remote bust data still shows the fallback skin bust cleanly.
9. A player with no kit-specific tiers still shows the empty tier state cleanly.

### Code checks

Before closing the task:

- compile the project or run the narrowest available validation command
- confirm `SttPlayerLookupScreen` has no dead helper methods left behind
- confirm no behavior logic outside the popup was changed

## Risks And Mitigations

### Risk: rounded-square masking becomes awkward with current draw primitives

Mitigation:

- use a square crop plus framed border instead of chasing a perfect rounded mask

### Risk: header addition makes the popup too tall

Mitigation:

- reclaim space by tightening avatar/name/summary spacing before shrinking width

### Risk: chip redesign causes tier row overflow on smaller windows

Mitigation:

- keep slot widths close to the current `30px` rhythm and reduce decorative padding before changing row structure

## Execution Order

Implementation should happen in this order:

1. update layout model
2. redraw shell and miniature header
3. switch avatar rendering to square-based framing
4. switch tier chips to square-based framing
5. clean up helpers
6. run manual verification

This order keeps the screen renderable at each step and reduces the chance of mixing layout bugs with shape/masking bugs.
