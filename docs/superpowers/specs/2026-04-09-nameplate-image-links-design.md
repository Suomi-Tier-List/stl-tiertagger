# Nameplate Image Link Support Design

## Goal

Allow the existing custom nameplate value to support either:

- Plain text or emoji, rendered exactly as today
- A direct `http://` or `https://` image URL, rendered as a small image in the nametag/nameplate

If an image fails to load, decode, or render, the mod should show nothing extra for that custom value.

## Current State

- The mod fetches custom nameplate values from the `NimiAPI` sheet tab in `RankService`.
- The value is currently treated as plain text and appended in `PlayerEntityMixin#getDisplayName`.
- Tier icons are currently implemented as font glyphs added to the text display name.
- Arbitrary remote images cannot be represented by a `Text` component alone, so image support requires a dedicated render path.

## Requirements

1. Backward compatibility:
   - Existing plain text and emoji values must continue to work without sheet changes.
2. URL support:
   - If the custom value starts with `http://` or `https://`, treat it as an image source.
3. Rendering:
   - Render image entries as a small icon-sized image near the player name.
   - Preserve aspect ratio by fitting inside a fixed icon box.
4. Failure behavior:
   - If the image cannot be fetched or decoded, show nothing extra.
   - Do not show the raw URL as fallback.
5. Performance:
   - Image downloads must be asynchronous.
   - Repeated renders must reuse in-memory cached image state.

## Proposed Architecture

### 1. Value Classification

Keep the existing `Teksti` sheet field and classify the value client-side:

- Plain text: current behavior
- `http://` or `https://` URL: image behavior

This avoids changing the sheet schema and keeps old rows compatible.

### 2. Data Access

`RankService` should continue fetching the same data from `NimiAPI`, but the rendering layer should stop assuming every custom value is displayable text.

Recommended additions:

- A lightweight helper for checking whether a custom value is an image URL
- Keep `getCustomNameplateTextForName` for raw value access, or rename later if a broader `custom nameplate value` API becomes cleaner

No changes are needed to the sheet transport format for the first version.

### 3. Rendering Split

#### Text path

Keep `PlayerEntityMixin#getDisplayName` responsible for:

- Tier prefix
- Kit icon glyph
- Player name
- Plain text custom suffix

If the custom value is an image URL, `PlayerEntityMixin` must not append the raw URL to the display name.

#### Image path

Add a dedicated nameplate image render path for image URLs. The render path should:

- Run only for visible players already eligible for nametag augmentation
- Read the same custom value
- Request or reuse a cached texture for image URLs
- Draw a small icon-sized texture adjacent to the player nameplate

The project already contains `PlayerRankNameplateFeature.java`, which is the preferred place to centralize this logic if it is wired for player label rendering. If that file is unsuitable, use a focused render injection around player label rendering instead of overloading text assembly logic.

### 4. Async Image Loader

Add a dedicated runtime component, such as `RemoteNameplateImageCache`, with responsibilities:

- Accept a URL
- Return cached state: `loading`, `ready`, or `failed`
- Start download only once per URL
- Decode bytes into a Minecraft-compatible image
- Register a dynamic texture and store its texture identifier

Recommended cache entry fields:

- Original URL
- Current state
- Texture identifier when ready
- Image width and height for aspect-ratio fit
- Last error metadata for logging/debugging only

The first version should use memory-only caching. No disk persistence is required.

### 5. Layout and Sizing

Image rendering should use a fixed small icon box roughly matching text height so the nametag remains readable.

Recommended behavior:

- Place the image after the player name, with a small horizontal gap
- Fit the image inside a square box
- Preserve aspect ratio
- Do not allow oversized images to expand the nameplate vertically

This keeps the visual footprint close to the current text suffix behavior.

## Runtime Flow

1. Sheet refresh loads the raw `Teksti` value for each player.
2. When the nameplate is built:
   - Plain text values are appended to the display name as before.
   - URL values are excluded from text output.
3. During nameplate rendering:
   - If the player has an image URL, look it up in the image cache.
   - If absent, mark as `loading` and start an async fetch.
   - If `loading`, draw nothing yet.
   - If `ready`, draw the cached texture.
   - If `failed`, draw nothing.

## Error Handling

The image system must tolerate:

- Invalid URL syntax
- HTTP failures
- Timeouts
- Unsupported image formats
- Decode failures
- Texture registration failures

For all of these, behavior is the same:

- Mark the URL as `failed`
- Show nothing extra
- Avoid repeated fetch attempts during normal rendering

Logging should stay minimal and rate-limited enough to avoid console spam.

## Testing Scope

Manual or automated verification should cover:

1. Plain text custom values still render exactly as before.
2. Direct image URLs render as a small icon in the nametag.
3. Invalid or broken URLs show nothing extra.
4. Multiple players using the same URL reuse the same cached texture.
5. Nameplates outside the configured draw distance do not trigger unnecessary image rendering work.
6. Image loading remains non-blocking and does not freeze client rendering.

## Out of Scope

The first version does not include:

- Disk cache persistence
- Image resizing controls in config
- Animated image support
- Proxying or sanitizing remote images through a separate backend
- Fallback placeholder icons for failed loads

## Recommended Implementation Order

1. Add value classification for plain text vs image URL.
2. Prevent URL values from being appended as text in `PlayerEntityMixin`.
3. Implement the async in-memory image cache and dynamic texture registration.
4. Add the nameplate image render hook.
5. Verify layout, failure handling, and duplicate URL reuse.
