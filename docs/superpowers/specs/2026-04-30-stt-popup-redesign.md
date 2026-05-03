# STT Popup Redesign

**Date:** 2026-04-30  
**File:** `src/main/java/com/tiertagger/screen/SttPlayerLookupScreen.java`

## Overview

Replace the current small centered panel popup with a fullscreen blurred overlay layout. The new design removes all panel chrome (header bar, card borders, section labels) and presents the player data directly over a darkened, blurred background — two-column: large skin on the left, player info on the right.

## Layout

The screen fills the full game window. Background: dark semi-transparent scrim (existing `OverlayTheme.drawScrim`), no panel box.

Two content columns are centered together horizontally and vertically:

**Left column — Player skin**
- Use `PlayerSkinWidget` at ~160×300px (roughly 2× the current 72px size)
- Positioned slightly left of center (offset ~80px left of the combined content midpoint)

**Right column — Player name + tier list**
- Vertically aligned to the top of the skin widget
- Player name rendered at ~1.5× text scale, `TEXT_PRIMARY` color
- A thin horizontal divider line below the name (`SHELL_EDGE_SOFT` color)
- 8 tier rows stacked vertically, one per kit in canonical order: `Sword, Axe, NethPot, UHC, DiaPot, Crystal, SMP, Mace`
- All 8 kits always shown, including those with no tier data

## Tier Row

Each row contains:
1. **Kit icon chip** — 22×22px box, `CHIP_BACKDROP` fill, border colored by tier (tier color if has tier, `INACTIVE_EDGE` if no tier), kit glyph centered inside at `TIER_CHIP_GLYPH_SCALE`
2. **Gap** of ~12px
3. **Tier text** — tier code string (e.g. `HT1`) or `—` if none, colored by tier (tier color if has tier, `TEXT_MUTED` if no tier)

Row height: ~28px. No card background behind the list — rows float directly on the scrim.

## Close Button

Small "Sulje" button retained. Positioned top-right corner of the screen (10px from right edge, 10px from top).

## Layout Record Changes

Replace current `Layout` record fields with:
- `skinX`, `skinY`, `skinWidth`, `skinHeight`
- `infoX`, `infoY` (top-left of the right column)
- `nameY`
- `firstTierRowY`
- `closeButtonX`, `closeButtonY`

Remove: `panelX/Y/Width/Height`, `headerX/Y/Width/Height`, `contentX/Width`, `avatarX/Y/Size`, `profileLabelY`, `profileValueY`, `tierLabelY`, `tierCardY`, `tierCardHeight`.

## Removed Elements

- Panel box and border (`OverlayTheme.drawPanel` for the shell)
- Header bar ("Suomi Tier Tagger" / "STT Haku" text + accent line)
- "TIERIT" section label
- Tier card background box
- Overall best tier / "Korkein tier" summary block
- `drawFramedPanel` framing around avatar
- `drawCard` for tier section

## What Stays

- `OverlayTheme.drawScrim` for background dimming
- `PlayerSkinWidget` for skin rendering
- `glyphForKit` mapping
- `drawKitGlyph` helper
- `drawScaledCenteredText` / `drawScaledCenteredTextWithShadow` helpers
- All `ResultData` / `KitTierEntry` data model records (unchanged)
- Close button + `shouldPause() = false`

## Behavior

- Clicking outside or pressing Escape closes the screen — no change needed
- `notFound` state: show player name + all 8 rows with "—"
- Skin loaded via `ProfileComponent.ofDynamic` + `PlayerSkinWidget` (unchanged)
