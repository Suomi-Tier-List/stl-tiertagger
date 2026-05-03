# TierTagger Improvements Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Improve TierTagger with left/right nametag slot positioning, a pipe separator with adaptive color, peak tier tracking, a nametag cache, retry logic for fetches, new keybindings, two new commands, and additional color/UI controls — while preserving all existing functionality.

**Architecture:** New config fields drive slot positioning and separator behavior; a static cache in `TierTaggerClient` is shared between the mixin and other classes; peak tiers are tracked in-memory inside `RankService` during each refresh cycle. All UI changes extend existing tab classes without restructuring the tab system.

**Tech Stack:** Java 17+, Fabric API, Mixin, Minecraft 1.21.x, Gson, Java `HttpClient`

---

## File Map

| File | Change |
|------|--------|
| `src/main/resources/assets/minecraft/font/default.json` | Remove all providers (icons move to dedicated files) |
| `src/main/resources/assets/minecraft/font/tiertagger-icons.json` | **Create** — 12px icons for nametag |
| `src/main/resources/assets/minecraft/font/tiertagger-icons-sm.json` | **Create** — 7px icons for lookup screen |
| `src/main/java/com/tiertagger/config/ConfigManager.java` | Add 4 new fields to `ConfigData`, `SlotPosition` enum, new setters/getters, migration v5→v6 |
| `src/main/java/com/tiertagger/net/RankService.java` | Add peak tier map, `getPeakKitTiersForName()`, exponential backoff |
| `src/main/java/com/tiertagger/net/PlayerSkinCache.java` | Add retry loop (3 attempts, 500ms delay) in `fetchAsync` |
| `src/main/java/com/tiertagger/TierTaggerClient.java` | Add `nametagCache`, `clearNametagCache()`, `[` / `]` keybindings, `/stt refresh`, `/stt status` |
| `src/main/java/com/tiertagger/mixin/PlayerEntityMixin.java` | Full nametag rework: left/right slots, separator, peak display, cache read/write |
| `src/main/java/com/tiertagger/config/GeneralTab.java` | Add separator toggle, peak toggle, Slot A/B position buttons |
| `src/main/java/com/tiertagger/config/ColorsTab.java` | Add `SEPARATOR_STATIC` and `PEAK_INDICATOR` color rows |
| `src/main/java/com/tiertagger/config/AdvancedTab.java` | Add "Tyhjennä välimuisti" button |
| `src/main/java/com/tiertagger/screen/SttPlayerLookupScreen.java` | Add peak tier column per row; use 7px font for icons |

---

## Task 1: Dedicated Font Files

Move icon glyphs out of `default.json` into two dedicated font files — one 12px for nametags, one 7px for the lookup screen. The Unicode codepoints U+E701–U+E708 are unchanged; only the font file they live in changes.

**Files:**
- Modify: `src/main/resources/assets/minecraft/font/default.json`
- Create: `src/main/resources/assets/minecraft/font/tiertagger-icons.json`
- Create: `src/main/resources/assets/minecraft/font/tiertagger-icons-sm.json`

- [ ] **Step 1: Create `tiertagger-icons.json` (12px, for nametag)**

Write this content to `src/main/resources/assets/minecraft/font/tiertagger-icons.json`:

```json
{
  "providers": [
    { "type": "bitmap", "file": "suomitiertagger:mctiers/axe.png",    "ascent": 12, "height": 12, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/mace.png",   "ascent": 12, "height": 12, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/nethop.png", "ascent": 12, "height": 12, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/pot.png",    "ascent": 12, "height": 12, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/smp.png",    "ascent": 12, "height": 12, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/sword.png",  "ascent": 12, "height": 12, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/uhc.png",    "ascent": 12, "height": 12, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/vanilla.png","ascent": 12, "height": 12, "chars": [""] }
  ]
}
```

- [ ] **Step 2: Create `tiertagger-icons-sm.json` (7px, for lookup screen)**

Write this content to `src/main/resources/assets/minecraft/font/tiertagger-icons-sm.json`:

```json
{
  "providers": [
    { "type": "bitmap", "file": "suomitiertagger:mctiers/axe.png",    "ascent": 7, "height": 7, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/mace.png",   "ascent": 7, "height": 7, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/nethop.png", "ascent": 7, "height": 7, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/pot.png",    "ascent": 7, "height": 7, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/smp.png",    "ascent": 7, "height": 7, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/sword.png",  "ascent": 7, "height": 7, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/uhc.png",    "ascent": 7, "height": 7, "chars": [""] },
    { "type": "bitmap", "file": "suomitiertagger:mctiers/vanilla.png","ascent": 7, "height": 7, "chars": [""] }
  ]
}
```

- [ ] **Step 3: Clear `default.json` providers**

Replace the entire contents of `src/main/resources/assets/minecraft/font/default.json` with:

```json
{
  "providers": []
}
```

- [ ] **Step 4: Commit**

```bash
git add src/main/resources/assets/minecraft/font/
git commit -m "feat: move kit icons to dedicated font files (12px nametag, 7px lookup)"
```

---

## Task 2: ConfigData — New Fields and Migration

Add four new config fields (`slotAPosition`, `slotBPosition`, `separatorAdaptiveColor`, `showPeakInNametag`), a `SlotPosition` enum, two new color keys (`SEPARATOR_STATIC`, `PEAK_INDICATOR`), and bump config version from 5 to 6.

**Files:**
- Modify: `src/main/java/com/tiertagger/config/ConfigManager.java`

- [ ] **Step 1: Add `SlotPosition` enum inside `ConfigManager`**

Add this nested enum directly after the opening brace of the `ConfigManager` class (before the first `private static final` field):

```java
public enum SlotPosition { LEFT, RIGHT, OFF }
```

- [ ] **Step 2: Add four new fields to `ConfigData`**

In the `ConfigData` static inner class, add these four fields after the existing `showCustomDecorations` field:

```java
@SerializedName("slotAPosition")
public String slotAPosition;

@SerializedName("slotBPosition")
public String slotBPosition;

@SerializedName("separatorAdaptiveColor")
public Boolean separatorAdaptiveColor;

@SerializedName("showPeakInNametag")
public Boolean showPeakInNametag;
```

- [ ] **Step 3: Update `defaults()` — new field defaults and new color keys**

In `defaults()`, after `d.showCustomDecorations = true;`, add:

```java
d.slotAPosition = "LEFT";
d.slotBPosition = "OFF";
d.separatorAdaptiveColor = false;
d.showPeakInNametag = false;
```

In the same method, inside the `colors` map, after `colors.put("LT5", "#FFFF00");`, add:

```java
colors.put("SEPARATOR_STATIC", "#555555");
colors.put("PEAK_INDICATOR",   "#AAAAAA");
```

- [ ] **Step 4: Bump `CURRENT_CONFIG_VERSION` to 6**

Change:
```java
private static final int CURRENT_CONFIG_VERSION = 5;
```
To:
```java
private static final int CURRENT_CONFIG_VERSION = 6;
```

- [ ] **Step 5: Update `withDefaults()` — migrate new fields and color keys**

In `withDefaults()`, after the `d.showCustomDecorations = ...` line, add:

```java
d.slotAPosition           = (in.slotAPosition == null)           ? def.slotAPosition           : in.slotAPosition;
d.slotBPosition           = (in.slotBPosition == null)           ? def.slotBPosition           : in.slotBPosition;
d.separatorAdaptiveColor  = (in.separatorAdaptiveColor == null)  ? def.separatorAdaptiveColor  : in.separatorAdaptiveColor;
d.showPeakInNametag       = (in.showPeakInNametag == null)       ? def.showPeakInNametag       : in.showPeakInNametag;
```

Find the tier color assignment line:
```java
d.tierColors = (in.tierColors == null || in.tierColors.isEmpty() || forceColorUpdate) ? def.tierColors : in.tierColors;
```
Replace it with:
```java
Map<String, String> resolvedColors;
if (in.tierColors == null || in.tierColors.isEmpty() || forceColorUpdate) {
    resolvedColors = new LinkedHashMap<>(def.tierColors);
} else {
    resolvedColors = new LinkedHashMap<>(in.tierColors);
    resolvedColors.putIfAbsent("SEPARATOR_STATIC", def.tierColors.get("SEPARATOR_STATIC"));
    resolvedColors.putIfAbsent("PEAK_INDICATOR",   def.tierColors.get("PEAK_INDICATOR"));
}
d.tierColors = resolvedColors;
```

- [ ] **Step 6: Update `needsWriteBack()` — include new fields**

At the end of `needsWriteBack()`, before `return false;`, add:

```java
if (!Objects.equals(before.slotAPosition,          after.slotAPosition))          return true;
if (!Objects.equals(before.slotBPosition,          after.slotBPosition))          return true;
if (!Objects.equals(before.separatorAdaptiveColor, after.separatorAdaptiveColor)) return true;
if (!Objects.equals(before.showPeakInNametag,      after.showPeakInNametag))      return true;
```

- [ ] **Step 7: Add new public getters and setters**

Add these methods after `isShowCustomDecorationsEnabled()`:

```java
public static synchronized SlotPosition getSlotAPosition() {
    return parseSlotPosition(get().slotAPosition, SlotPosition.LEFT);
}

public static synchronized SlotPosition getSlotBPosition() {
    return parseSlotPosition(get().slotBPosition, SlotPosition.OFF);
}

public static synchronized void setSlotAPosition(SlotPosition pos) {
    ConfigData d = get(); d.slotAPosition = pos.name(); persist(d);
}

public static synchronized void setSlotBPosition(SlotPosition pos) {
    ConfigData d = get(); d.slotBPosition = pos.name(); persist(d);
}

public static synchronized boolean isSeparatorAdaptive() {
    return Boolean.TRUE.equals(get().separatorAdaptiveColor);
}

public static synchronized void setSeparatorAdaptive(boolean adaptive) {
    ConfigData d = get(); d.separatorAdaptiveColor = adaptive; persist(d);
}

public static synchronized boolean isShowPeakInNametag() {
    return Boolean.TRUE.equals(get().showPeakInNametag);
}

public static synchronized void setShowPeakInNametag(boolean show) {
    ConfigData d = get(); d.showPeakInNametag = show; persist(d);
}

private static SlotPosition parseSlotPosition(String s, SlotPosition fallback) {
    if (s == null) return fallback;
    try { return SlotPosition.valueOf(s.toUpperCase(Locale.ROOT)); }
    catch (IllegalArgumentException e) { return fallback; }
}
```

- [ ] **Step 8: Commit**

```bash
git add src/main/java/com/tiertagger/config/ConfigManager.java
git commit -m "feat: add slot position, separator, peak config fields (config v6)"
```

---

## Task 3: RankService — Peak Tier Tracking + Refresh Retry

Track the best tier ever seen per player per kit across refresh cycles (session-scoped, in-memory). Add exponential backoff when refreshes consistently fail.

**Files:**
- Modify: `src/main/java/com/tiertagger/net/RankService.java`

- [ ] **Step 1: Add the peak-tier map and failure counter fields**

After the existing `volatile` map fields (after `nameToCustomNameplateText`), add:

```java
// In-memory only — never cleared, only updated when a better tier appears
private final Map<String, Map<String, String>> nameToKitPeaks = new ConcurrentHashMap<>();
private volatile int consecutiveRefreshFailures = 0;
```

- [ ] **Step 2: Add `getPeakKitTiersForName()` public method**

After `getAllLeaderboardKitTiersForName()`, add:

```java
public Map<String, String> getPeakKitTiersForName(String name) {
    if (name == null) return Map.of();
    Map<String, String> m = nameToKitPeaks.get(name.toLowerCase(Locale.ROOT));
    return m == null ? Map.of() : m;
}
```

- [ ] **Step 3: Update `putKit()` to also track peaks**

Replace the existing `putKit()` method body with:

```java
private void putKit(Map<String, Map<String, String>> aggregateKits, String playerName, String canonicalKit, String tierCode) {
    if (playerName == null || playerName.isBlank() || canonicalKit == null || canonicalKit.isBlank() || tierCode == null) return;
    aggregateKits.computeIfAbsent(playerName.toLowerCase(Locale.ROOT), k -> new LinkedHashMap<>())
            .put(canonicalKit, tierCode);
    // Keep whichever tier has the lowest score (best) seen across all refreshes this session
    String incomingBase = tierCode.startsWith("R") ? tierCode.substring(1) : tierCode;
    int incomingScore = tierScore(incomingBase);
    nameToKitPeaks.computeIfAbsent(playerName.toLowerCase(Locale.ROOT), k -> new ConcurrentHashMap<>())
            .merge(canonicalKit, tierCode, (existing, incoming) -> {
                String existingBase = existing.startsWith("R") ? existing.substring(1) : existing;
                return tierScore(existingBase) <= incomingScore ? existing : incoming;
            });
}
```

- [ ] **Step 4: Add exponential backoff at the end of `refresh()`**

At the very end of `refresh()`, after the final `if (!aggregateKits.isEmpty())` block, add:

```java
if (!aggregateBest.isEmpty()) {
    consecutiveRefreshFailures = 0;
} else {
    consecutiveRefreshFailures++;
    if (consecutiveRefreshFailures > 1) {
        // Back off: 15s, 30s, 60s, 120s max
        long backoffMs = Math.min(120_000L, 15_000L * (1L << Math.min(consecutiveRefreshFailures - 1, 3)));
        try { Thread.sleep(backoffMs); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }
}
```

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/tiertagger/net/RankService.java
git commit -m "feat: track per-kit peak tiers in-memory; add exponential backoff on refresh failures"
```

---

## Task 4: PlayerSkinCache — Retry Logic

Add up to 3 retry attempts with a 500ms delay between them inside `fetchAsync`.

**Files:**
- Modify: `src/main/java/com/tiertagger/net/PlayerSkinCache.java`

- [ ] **Step 1: Replace `fetchAsync` with a retry-aware version**

Replace the entire `fetchAsync` method with:

```java
private static void fetchAsync(String playerName, String key) {
    CompletableFuture.supplyAsync(() -> {
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(BUST_URL + playerName))
                        .timeout(Duration.ofSeconds(15))
                        .GET()
                        .build();
                HttpResponse<InputStream> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
                if (resp.statusCode() == 200) {
                    try (InputStream is = resp.body()) {
                        return NativeImage.read(is);
                    }
                }
            } catch (Exception e) {
                System.err.println("[TierTagger] Bust fetch attempt " + attempt + " failed for " + playerName + ": " + e.getMessage());
            }
            if (attempt < 3) {
                try { Thread.sleep(500); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
            }
        }
        return null;
    }).thenAccept(image -> {
        if (image == null) { pending.remove(key); return; }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) { image.close(); pending.remove(key); return; }
        mc.execute(() -> {
            try {
                Identifier id = Identifier.of("tiertagger", "skin_bust_" + key);
                mc.getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "tiertagger_bust_" + key, image));
                cache.put(key, id);
            } finally {
                pending.remove(key);
            }
        });
    });
}
```

- [ ] **Step 2: Commit**

```bash
git add src/main/java/com/tiertagger/net/PlayerSkinCache.java
git commit -m "feat: retry skin bust fetch up to 3 times with 500ms delay"
```

---

## Task 5: TierTaggerClient — Cache, Keybindings, Commands

Add a public static nametag cache, two new keybindings (`[` cycles Slot A, `]` cycles Slot B), and two new `/stt` sub-commands (`refresh` and `status`).

**Files:**
- Modify: `src/main/java/com/tiertagger/TierTaggerClient.java`

- [ ] **Step 1: Add the static nametag cache**

After the `private static final MinecraftClient MC = ...` field, add:

```java
public static final Map<String, net.minecraft.text.Text> nametagCache =
        new java.util.concurrent.ConcurrentHashMap<>();

public static void clearNametagCache() {
    nametagCache.clear();
}
```

Add the import at the top of the file:
```java
import java.util.Map;
```

- [ ] **Step 2: Declare two new keybinding fields**

After `private KeyBinding openMenuKey;`, add:

```java
private KeyBinding cycleSlotAKey;
private KeyBinding cycleSlotBKey;
```

- [ ] **Step 3: Register the new keybindings in `onInitializeClient()`**

After the `openMenuKey` registration block, add:

```java
cycleSlotAKey = KeyBindingHelper.registerKeyBinding(KeyBindingCompat.createKeyBinding(
        "key.tiertagger.cycle_slot_a",
        InputUtil.Type.KEYSYM,
        GLFW.GLFW_KEY_LEFT_BRACKET   // [ = 91
));

cycleSlotBKey = KeyBindingHelper.registerKeyBinding(KeyBindingCompat.createKeyBinding(
        "key.tiertagger.cycle_slot_b",
        InputUtil.Type.KEYSYM,
        GLFW.GLFW_KEY_RIGHT_BRACKET  // ] = 93
));
```

- [ ] **Step 4: Handle the new key presses in `ClientTickEvents`**

Inside the `ClientTickEvents.END_CLIENT_TICK` lambda, after the `openMenuKey` while-loop, add:

```java
while (cycleSlotAKey != null && cycleSlotAKey.wasPressed()) {
    ConfigManager.SlotPosition next = cyclePosition(ConfigManager.getSlotAPosition());
    ConfigManager.setSlotAPosition(next);
    clearNametagCache();
    if (MC != null && MC.inGameHud != null)
        MC.inGameHud.getChatHud().addMessage(
                net.minecraft.text.Text.literal("TierTagger: Slot A → " + next.name()));
}

while (cycleSlotBKey != null && cycleSlotBKey.wasPressed()) {
    ConfigManager.SlotPosition next = cyclePosition(ConfigManager.getSlotBPosition());
    ConfigManager.setSlotBPosition(next);
    clearNametagCache();
    if (MC != null && MC.inGameHud != null)
        MC.inGameHud.getChatHud().addMessage(
                net.minecraft.text.Text.literal("TierTagger: Slot B → " + next.name()));
}
```

- [ ] **Step 5: Add the `cyclePosition` helper**

Add this private method to `TierTaggerClient`:

```java
private static ConfigManager.SlotPosition cyclePosition(ConfigManager.SlotPosition current) {
    return switch (current) {
        case LEFT  -> ConfigManager.SlotPosition.RIGHT;
        case RIGHT -> ConfigManager.SlotPosition.OFF;
        case OFF   -> ConfigManager.SlotPosition.LEFT;
    };
}
```

- [ ] **Step 6: Add `/stt refresh` and `/stt status` sub-commands**

In the `ClientCommandRegistrationCallback.EVENT.register` block, find the `.register(ClientCommandManager.literal("stt")` chain. Add two new `.then(...)` branches after the existing `.then(ClientCommandManager.argument("player", ...))` block and before the final `.executes(ctx -> { ... "Usage" ... })`:

```java
.then(ClientCommandManager.literal("refresh")
    .executes(ctx -> {
        RankService.getInstance().start();
        clearNametagCache();
        if (MC != null && MC.inGameHud != null)
            MC.inGameHud.getChatHud().addMessage(
                    net.minecraft.text.Text.literal("TierTagger: päivitetään dataa..."));
        return 1;
    })
)
.then(ClientCommandManager.literal("status")
    .executes(ctx -> {
        if (MC != null && MC.inGameHud != null) {
            ConfigManager.SlotPosition a = ConfigManager.getSlotAPosition();
            ConfigManager.SlotPosition b = ConfigManager.getSlotBPosition();
            MC.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal(
                    "TierTagger | Slot A: " + a.name() +
                    " | Slot B: " + b.name() +
                    " | Erotin: " + (ConfigManager.isSeparatorAdaptive() ? "adaptiivinen" : "staattinen") +
                    " | Huippu: " + (ConfigManager.isShowPeakInNametag() ? "päällä" : "pois")
            ));
        }
        return 1;
    })
)
```

- [ ] **Step 7: Commit**

```bash
git add src/main/java/com/tiertagger/TierTaggerClient.java
git commit -m "feat: nametag cache, [ / ] slot keybindings, /stt refresh and /stt status commands"
```

---

## Task 6: PlayerEntityMixin — Left/Right Layout, Separator, Peak, Cache

Replace the single left-prepend nametag assembly with a two-slot (Slot A / Slot B) system supporting LEFT, RIGHT, or OFF positioning, a pipe `|` separator with adaptive or static color, optional peak tier indicator, and a cache read/write.

**Files:**
- Modify: `src/main/java/com/tiertagger/mixin/PlayerEntityMixin.java`

- [ ] **Step 1: Add new imports**

Add after the existing imports:

```java
import com.tiertagger.TierTaggerClient;
import java.util.Map;
```

- [ ] **Step 2: Replace the full `tiertagger$appendTierLabel` method**

Delete the existing method and replace with:

```java
@Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
private void tiertagger$appendTierLabel(CallbackInfoReturnable<Text> cir) {
    if (ConfigManager.isDisabled()) return;
    Text original = cir.getReturnValue();
    if (original == null) return;

    var cfg = ConfigManager.get();
    MinecraftClient client = MinecraftClient.getInstance();
    if (client != null && client.player != null) {
        PlayerEntity self = (PlayerEntity) (Object) this;
        if (self.getUuid().equals(client.player.getUuid()) && cfg.showSelf != null && !cfg.showSelf) return;
        double d = cfg.drawDistanceBlocks;
        if (self.squaredDistanceTo(client.player) > d * d) return;
    }

    PlayerEntity self = (PlayerEntity) (Object) this;
    String name = GameProfileCompat.getName(self.getGameProfile());
    if (name == null || name.isBlank()) name = original.getString();
    if (name == null || name.isBlank()) return;

    // Cache hit
    String cacheKey = name.toLowerCase(java.util.Locale.ROOT);
    Text hit = TierTaggerClient.nametagCache.get(cacheKey);
    if (hit != null) { cir.setReturnValue(hit); return; }

    RankService rankService = RankService.getInstance();
    var kits                 = rankService.getAllKitTiersForName(name);
    var overallFromLeaderboard = rankService.getOverallBestForName(name);
    var peaks                = rankService.getPeakKitTiersForName(name);
    boolean showCustom       = ConfigManager.isShowCustomDecorationsEnabled();
    String customText        = showCustom ? rankService.getCustomNameplateDisplayTextForName(name) : null;
    boolean hasTierData      = (kits != null && !kits.isEmpty()) || overallFromLeaderboard != null;
    if (!hasTierData && (customText == null || customText.isBlank())) return;

    ConfigManager.SlotPosition slotAPos   = ConfigManager.getSlotAPosition();
    ConfigManager.SlotPosition slotBPos   = ConfigManager.getSlotBPosition();
    boolean adaptiveSep                   = ConfigManager.isSeparatorAdaptive();
    boolean showPeak                      = ConfigManager.isShowPeakInNametag();

    // Resolve Slot A (selected kit / All)
    String slotAKit = null, slotATier = null;
    if (hasTierData && slotAPos != ConfigManager.SlotPosition.OFF) {
        String canonical = canonicalKitName(cfg.selectedKit);
        if ("All".equalsIgnoreCase(canonical)) {
            if (overallFromLeaderboard != null && overallFromLeaderboard.tierCode != null && !overallFromLeaderboard.tierCode.isBlank()) {
                slotAKit  = overallFromLeaderboard.kit;
                slotATier = overallFromLeaderboard.tierCode;
            } else if (kits != null && !kits.isEmpty()) {
                String[] best = pickBestKit(kits);
                if (best != null) { slotAKit = best[0]; slotATier = best[1]; }
            }
        } else if (kits != null) {
            slotAKit  = canonical;
            slotATier = kits.get(canonical);
        }
    }

    // Resolve Slot B (overall/leaderboard, only when different from Slot A)
    String slotBKit = null, slotBTier = null;
    if (hasTierData && slotBPos != ConfigManager.SlotPosition.OFF && overallFromLeaderboard != null) {
        boolean sameAsA = slotAKit != null && slotAKit.equals(overallFromLeaderboard.kit)
                && slotATier != null && slotATier.equals(overallFromLeaderboard.tierCode);
        if (!sameAsA) {
            slotBKit  = overallFromLeaderboard.kit;
            slotBTier = overallFromLeaderboard.tierCode;
        }
    }

    MutableText result = Text.empty();
    MutableText slotA = buildSlotText(slotAKit, slotATier, peaks, showPeak, adaptiveSep,
            slotAPos == ConfigManager.SlotPosition.LEFT ? "left" : "right");
    MutableText slotB = buildSlotText(slotBKit, slotBTier, peaks, showPeak, adaptiveSep,
            slotBPos == ConfigManager.SlotPosition.LEFT ? "left" : "right");

    if (slotAPos == ConfigManager.SlotPosition.LEFT  && slotA != null) result.append(slotA);
    if (slotBPos == ConfigManager.SlotPosition.LEFT  && slotB != null) result.append(slotB);
    result.append(original);
    if (slotAPos == ConfigManager.SlotPosition.RIGHT && slotA != null) result.append(slotA);
    if (slotBPos == ConfigManager.SlotPosition.RIGHT && slotB != null) result.append(slotB);

    if (showCustom && customText != null && !customText.isBlank())
        result.append(Text.literal(" ")).append(Text.literal(customText));

    TierTaggerClient.nametagCache.put(cacheKey, result);
    cir.setReturnValue(result);
}
```

- [ ] **Step 3: Add `buildSlotText` helper**

Add this private method to `PlayerEntityMixin`:

```java
private MutableText buildSlotText(String kit, String tier, Map<String, String> peaks,
                                   boolean showPeak, boolean adaptiveSep, String separatorSide) {
    if (tier == null || tier.isBlank()) return null;
    String base   = tier.startsWith("R") ? tier.substring(1) : tier;
    int tierRgb   = ConfigManager.colorFor(base);
    int sepRgb    = adaptiveSep ? tierRgb : ConfigManager.colorFor("SEPARATOR_STATIC");
    String sep    = " | ";

    MutableText t = Text.empty();
    if ("right".equals(separatorSide))
        t.append(Text.literal(sep).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(sepRgb))));

    if (kit != null) {
        String icon = iconForCanonicalKit(kit);
        if (icon != null) t.append(Text.literal(icon + " "));
    }
    t.append(Text.literal(tier).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(tierRgb))));

    if (showPeak && kit != null) {
        String peak = peaks.get(kit);
        if (peak != null && !peak.isBlank()) {
            String peakBase = peak.startsWith("R") ? peak.substring(1) : peak;
            if (tierScore(peakBase) < tierScore(base)) {
                int peakRgb = ConfigManager.colorFor("PEAK_INDICATOR");
                t.append(Text.literal(" ↑" + peak)
                        .setStyle(Style.EMPTY.withColor(TextColor.fromRgb(peakRgb))));
            }
        }
    }

    if ("left".equals(separatorSide))
        t.append(Text.literal(sep).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(sepRgb))));

    return t;
}
```

- [ ] **Step 4: Remove the old single-assembly code that is now dead**

Delete the old `beforeName` / `hasBeforeName` block that was the original left-prepend logic (lines 99–128 in the original file). It is fully replaced by the new method above.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/tiertagger/mixin/PlayerEntityMixin.java
git commit -m "feat: left/right slot layout, pipe separator, peak indicator, nametag cache"
```

---

## Task 7: GeneralTab — Separator, Peak, and Slot Controls

Add four controls to the General tab's primary card: adaptive separator toggle, peak display toggle, Slot A position button, and Slot B position button. Expand the card height to fit.

**Files:**
- Modify: `src/main/java/com/tiertagger/config/GeneralTab.java`

- [ ] **Step 1: Add temp fields and button references**

After `private boolean tempEnabled;`, add:

```java
private boolean tempSeparatorAdaptive;
private boolean tempShowPeak;
private ConfigManager.SlotPosition tempSlotA;
private ConfigManager.SlotPosition tempSlotB;
private net.minecraft.client.gui.widget.ButtonWidget separatorButton;
private net.minecraft.client.gui.widget.ButtonWidget peakButton;
private net.minecraft.client.gui.widget.ButtonWidget slotAButton;
private net.minecraft.client.gui.widget.ButtonWidget slotBButton;
```

- [ ] **Step 2: Increase `PRIMARY_CARD_HEIGHT`**

Change:
```java
private static final int PRIMARY_CARD_HEIGHT = 130;
```
To:
```java
private static final int PRIMARY_CARD_HEIGHT = 244;
```

- [ ] **Step 3: Update `reloadFromConfig()`**

After `tempEnabled = !ConfigManager.isDisabled();`, add:

```java
tempSeparatorAdaptive = ConfigManager.isSeparatorAdaptive();
tempShowPeak          = ConfigManager.isShowPeakInNametag();
tempSlotA             = ConfigManager.getSlotAPosition();
tempSlotB             = ConfigManager.getSlotBPosition();
```

- [ ] **Step 4: Update `init()` — create four new buttons**

After `parent.addChild(drawDistanceField);`, add:

```java
AdvancedConfigScreen.SettingRowLayout separatorRow = parent.layoutSettingRow(
        layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 2, controlWidth);
AdvancedConfigScreen.SettingRowLayout peakRow = parent.layoutSettingRow(
        layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 3, controlWidth);
AdvancedConfigScreen.SettingRowLayout slotARow = parent.layoutSettingRow(
        layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 4, controlWidth);
AdvancedConfigScreen.SettingRowLayout slotBRow = parent.layoutSettingRow(
        layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 5, controlWidth);

separatorButton = ButtonWidget.builder(stateLabel(tempSeparatorAdaptive, "Adaptiivinen", "Staattinen"), button -> {
    tempSeparatorAdaptive = !tempSeparatorAdaptive;
    button.setMessage(stateLabel(tempSeparatorAdaptive, "Adaptiivinen", "Staattinen"));
    com.tiertagger.TierTaggerClient.clearNametagCache();
}).dimensions(separatorRow.controlX(), separatorRow.controlY(), separatorRow.controlWidth(), separatorRow.controlHeight()).build();
parent.addChild(separatorButton);

peakButton = ButtonWidget.builder(stateLabel(tempShowPeak, "Päällä", "Pois"), button -> {
    tempShowPeak = !tempShowPeak;
    button.setMessage(stateLabel(tempShowPeak, "Päällä", "Pois"));
    com.tiertagger.TierTaggerClient.clearNametagCache();
}).dimensions(peakRow.controlX(), peakRow.controlY(), peakRow.controlWidth(), peakRow.controlHeight()).build();
parent.addChild(peakButton);

slotAButton = ButtonWidget.builder(Text.literal(tempSlotA.name()), button -> {
    tempSlotA = cyclePosition(tempSlotA);
    button.setMessage(Text.literal(tempSlotA.name()));
    com.tiertagger.TierTaggerClient.clearNametagCache();
}).dimensions(slotARow.controlX(), slotARow.controlY(), slotARow.controlWidth(), slotARow.controlHeight()).build();
parent.addChild(slotAButton);

slotBButton = ButtonWidget.builder(Text.literal(tempSlotB.name()), button -> {
    tempSlotB = cyclePosition(tempSlotB);
    button.setMessage(Text.literal(tempSlotB.name()));
    com.tiertagger.TierTaggerClient.clearNametagCache();
}).dimensions(slotBRow.controlX(), slotBRow.controlY(), slotBRow.controlWidth(), slotBRow.controlHeight()).build();
parent.addChild(slotBButton);
```

- [ ] **Step 5: Add `cyclePosition` helper**

```java
private ConfigManager.SlotPosition cyclePosition(ConfigManager.SlotPosition current) {
    return switch (current) {
        case LEFT  -> ConfigManager.SlotPosition.RIGHT;
        case RIGHT -> ConfigManager.SlotPosition.OFF;
        case OFF   -> ConfigManager.SlotPosition.LEFT;
    };
}
```

- [ ] **Step 6: Update `render()` — draw labels for the four new rows**

In `render()`, after the existing distance-field label lines, add:

```java
AdvancedConfigScreen.SettingRowLayout separatorRow = parent.layoutSettingRow(
        layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 2, parent.getControlWidth());
AdvancedConfigScreen.SettingRowLayout peakRow = parent.layoutSettingRow(
        layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 3, parent.getControlWidth());
AdvancedConfigScreen.SettingRowLayout slotARow = parent.layoutSettingRow(
        layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 4, parent.getControlWidth());
AdvancedConfigScreen.SettingRowLayout slotBRow = parent.layoutSettingRow(
        layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 5, parent.getControlWidth());

context.drawTextWithShadow(parent.getTextRenderer(), "Erotin väri", separatorRow.labelX(), separatorRow.labelY(), parent.getPrimaryTextColor());
parent.drawMutedText(context, "Adaptiivinen = tierväri, Staattinen = harmaa.", separatorRow.labelX(), separatorRow.helpY());
context.drawTextWithShadow(parent.getTextRenderer(), "Näytä huipputieri", peakRow.labelX(), peakRow.labelY(), parent.getPrimaryTextColor());
parent.drawMutedText(context, "Lisää paras koskaan nähty tieri nimikylttiin.", peakRow.labelX(), peakRow.helpY());
context.drawTextWithShadow(parent.getTextRenderer(), "Slot A sijainti", slotARow.labelX(), slotARow.labelY(), parent.getPrimaryTextColor());
parent.drawMutedText(context, "Valitun kitin tieri: LEFT / RIGHT / OFF.", slotARow.labelX(), slotARow.helpY());
context.drawTextWithShadow(parent.getTextRenderer(), "Slot B sijainti", slotBRow.labelX(), slotBRow.labelY(), parent.getPrimaryTextColor());
parent.drawMutedText(context, "Paras kokonaistieri: LEFT / RIGHT / OFF.", slotBRow.labelX(), slotBRow.helpY());
```

- [ ] **Step 7: Update `save()`**

After `ConfigManager.setDisabled(!tempEnabled);`, add:

```java
ConfigManager.setSeparatorAdaptive(tempSeparatorAdaptive);
ConfigManager.setShowPeakInNametag(tempShowPeak);
ConfigManager.setSlotAPosition(tempSlotA);
ConfigManager.setSlotBPosition(tempSlotB);
com.tiertagger.TierTaggerClient.clearNametagCache();
```

- [ ] **Step 8: Commit**

```bash
git add src/main/java/com/tiertagger/config/GeneralTab.java
git commit -m "feat: add separator, peak, Slot A/B position controls to General tab"
```

---

## Task 8: ColorsTab — Separator and Peak Color Rows

Add `SEPARATOR_STATIC` and `PEAK_INDICATOR` as two editable color rows below the existing tier grid.

**Files:**
- Modify: `src/main/java/com/tiertagger/config/ColorsTab.java`

- [ ] **Step 1: Add extra codes array**

After the `LT_CODES` array declaration, add:

```java
private static final String[] EXTRA_CODES   = {"SEPARATOR_STATIC", "PEAK_INDICATOR"};
private static final String[] EXTRA_LABELS  = {"Erotin (staattinen)", "Huipputieri"};
```

- [ ] **Step 2: Increase card heights to fit two new rows**

Change:
```java
private static final int COMPARISON_CARD_HEIGHT = 236;
private static final int STACKED_CARD_HEIGHT = 302;
```
To:
```java
private static final int COMPARISON_CARD_HEIGHT = 306;
private static final int STACKED_CARD_HEIGHT    = 388;
```

- [ ] **Step 3: Update `reloadFromConfig()` to default the new keys**

After the two existing `putIfAbsent` loops, add:

```java
for (String code : EXTRA_CODES) {
    tempColors.putIfAbsent(code, "#FFFFFF");
}
```

- [ ] **Step 4: Create fields for extra codes in `init()`**

At the end of `init()` (after the existing stacked/comparison field creation), add:

```java
Layout layout = layout();
int extraBaseLogicalY = layout.firstRowY() + HT_CODES.length * layout.rowGap() + 12;
for (int i = 0; i < EXTRA_CODES.length; i++) {
    createField(EXTRA_CODES[i], layout.htFieldX(), parent.contentY(extraBaseLogicalY + i * 28) - 4);
}
```

- [ ] **Step 5: Render labels for extra rows in `renderComparison()`**

At the end of `renderComparison()`, after the closing brace of the tier loop, add:

```java
Layout lyt = layout();
int extraBaseY = parent.contentY(lyt.firstRowY() + HT_CODES.length * lyt.rowGap() + 12);
for (int i = 0; i < EXTRA_CODES.length; i++) {
    int rowY = extraBaseY + i * 28;
    context.drawTextWithShadow(parent.getTextRenderer(), EXTRA_LABELS[i], lyt.tierLabelX(), rowY + 4, parent.getPrimaryTextColor());
    drawPreview(context, EXTRA_CODES[i]);
}
```

Also add the same block to the end of `renderStacked()`.

- [ ] **Step 6: Verify `save()` is unaffected**

`save()` iterates `fields` which already includes the new entries added by `createField`. No change required.

- [ ] **Step 7: Commit**

```bash
git add src/main/java/com/tiertagger/config/ColorsTab.java
git commit -m "feat: add SEPARATOR_STATIC and PEAK_INDICATOR color pickers to Colors tab"
```

---

## Task 9: AdvancedTab — Nametag Cache Clear Button

Add a third button to the Actions card that clears the nametag cache.

**Files:**
- Modify: `src/main/java/com/tiertagger/config/AdvancedTab.java`

- [ ] **Step 1: Increase `ACTIONS_CARD_HEIGHT`**

Change:
```java
private static final int ACTIONS_CARD_HEIGHT = 150;
```
To:
```java
private static final int ACTIONS_CARD_HEIGHT = 188;
```

- [ ] **Step 2: Add the button in `init()`**

After `parent.addChild(reset);`, add:

```java
AdvancedConfigScreen.SettingRowLayout clearCacheRow = parent.layoutAdaptiveSettingRow(
        layout.actionsX, layout.actionsWidth, layout.actionsY,
        layout.resetOffset + ROW_SPACING, layout.actionControlWidth
);
ButtonWidget clearCache = ButtonWidget.builder(Text.literal("Tyhjenнä välimuisti"), ignored -> {
    com.tiertagger.TierTaggerClient.clearNametagCache();
    if (parent.getClient() != null && parent.getClient().player != null)
        parent.getClient().player.sendMessage(
                net.minecraft.text.Text.literal("TierTagger: nimikylttien välimuisti tyhjennetty"), false);
}).dimensions(
        clearCacheRow.controlX(), clearCacheRow.controlY(),
        clearCacheRow.controlWidth(), clearCacheRow.controlHeight()
).build();
parent.addChild(clearCache);
```

- [ ] **Step 3: Draw the label in `render()`**

After the `resetRow` label block, add:

```java
AdvancedConfigScreen.SettingRowLayout clearCacheRow = parent.layoutAdaptiveSettingRow(
        layout.actionsX, layout.actionsWidth, layout.actionsY,
        layout.resetOffset + ROW_SPACING, layout.actionControlWidth
);
context.drawTextWithShadow(parent.getTextRenderer(), "Nimikylttien välimuisti",
        clearCacheRow.labelX(), clearCacheRow.labelY(), parent.getPrimaryTextColor());
parent.drawMutedText(context, "Pakottaa nimitagien uudelleenlaskennan.",
        clearCacheRow.labelX(), clearCacheRow.helpY());
```

- [ ] **Step 4: Commit**

```bash
git add src/main/java/com/tiertagger/config/AdvancedTab.java
git commit -m "feat: add clear nametag cache button to Advanced tab"
```

---

## Task 10: SttPlayerLookupScreen — Peak Tier Column and 7px Icons

Show a peak tier next to each kit row when it differs from the current tier. Switch kit icon rendering to the `tiertagger-icons-sm` font (7px) instead of 1.75× scaled glyphs.

**Files:**
- Modify: `src/main/java/com/tiertagger/screen/SttPlayerLookupScreen.java`

- [ ] **Step 1: Add `peakTiers` to `ResultData`**

Replace the `ResultData` record with:

```java
public record ResultData(
        String playerName,
        boolean notFound,
        @Nullable String overallTierCode,
        @Nullable String bestKit,
        List<KitTierEntry> kitTiers,
        Map<String, String> peakTiers
) {
    public boolean hasAnyTierData() {
        return kitTiers.stream().anyMatch(KitTierEntry::hasTier);
    }
}
```

Add `import java.util.Map;` at the top if not already present.

- [ ] **Step 2: Populate `peakTiers` in `buildResult()`**

After `Map<String, String> leaderboardKitTiers = rankService.getAllLeaderboardKitTiersForName(playerName);`, add:

```java
Map<String, String> peakTiers = rankService.getPeakKitTiersForName(playerName);
```

Update the `return new ResultData(...)` statement to include `peakTiers` as the last argument, after `List.copyOf(orderedEntries)`:

```java
return new ResultData(
        displayName,
        notFound,
        overallTier,
        bestKit,
        List.copyOf(orderedEntries),
        Map.copyOf(peakTiers)
);
```

- [ ] **Step 3: Update `drawTierRow()` to show peak**

Replace `drawTierRow` with:

```java
private void drawTierRow(DrawContext context, int x, int y, KitTierEntry entry) {
    boolean hasTier = entry.hasTier();
    int tierColor = hasTier
            ? toArgb(ConfigManager.colorFor(stripRetiredPrefix(entry.tierCode())))
            : OverlayTheme.TEXT_MUTED;
    String tierText = hasTier ? entry.tierCode() : "—";

    int textY = y + (TIER_ROW_HEIGHT - this.textRenderer.fontHeight) / 2;
    int glyphCenterY = textY + this.textRenderer.fontHeight / 2;
    drawKitGlyphCentered(context, x + TIER_CHIP_SIZE / 2, glyphCenterY, glyphForKit(entry.kit()), 0xFFFFFFFF);

    int textX = x + TIER_CHIP_SIZE + TIER_ROW_GAP;
    context.drawTextWithShadow(this.textRenderer, tierText, textX, textY, tierColor);

    if (hasTier) {
        String peak = data.peakTiers().get(entry.kit());
        if (peak != null && !peak.isBlank()) {
            String basePeak    = stripRetiredPrefix(peak);
            String baseCurrent = stripRetiredPrefix(entry.tierCode());
            if (tierScore(basePeak) < tierScore(baseCurrent)) {
                int peakColor  = toArgb(ConfigManager.colorFor("PEAK_INDICATOR"));
                String peakLabel = " ↑" + peak;
                int peakX = textX + this.textRenderer.getWidth(tierText) + 2;
                context.drawTextWithShadow(this.textRenderer, peakLabel, peakX, textY, peakColor);
            }
        }
    }
}
```

- [ ] **Step 4: Switch icon rendering to the 7px font**

Replace `drawKitGlyphCentered` with:

```java
private void drawKitGlyphCentered(DrawContext context, int centerX, int midY, char glyph, int color) {
    net.minecraft.text.Text iconText = net.minecraft.text.Text.literal(String.valueOf(glyph))
            .setStyle(net.minecraft.text.Style.EMPTY.withFont(
                    net.minecraft.util.Identifier.of("minecraft", "tiertagger-icons-sm")));
    int glyphWidth = this.textRenderer.getWidth(iconText);
    int glyphX = centerX - glyphWidth / 2;
    context.drawText(this.textRenderer, iconText, glyphX, midY - this.textRenderer.fontHeight / 2, color, false);
}
```

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/tiertagger/screen/SttPlayerLookupScreen.java
git commit -m "feat: show peak tier per kit in lookup screen; use 7px font for kit icons"
```

---

## Self-Review

- [x] Font migration — Tasks 1 creates both files, clears `default.json`
- [x] Config v6 — Task 2 adds all 4 fields, 2 color keys, migration, version bump, getters/setters
- [x] Peak tracking — Task 3 adds `nameToKitPeaks`, `getPeakKitTiersForName`, updates `putKit`
- [x] Refresh backoff — Task 3 adds `consecutiveRefreshFailures` with exponential sleep
- [x] Skin retry — Task 4 replaces `fetchAsync` with 3-attempt loop
- [x] Nametag cache — Task 5 adds `nametagCache` + `clearNametagCache()` to `TierTaggerClient`
- [x] Keybindings — Task 5 registers `[` and `]`; Task 7 clears cache on config save
- [x] New commands — Task 5 adds `/stt refresh` and `/stt status`
- [x] Left/right nametag — Task 6 replaces `PlayerEntityMixin` with Slot A/B, separator, peak, cache
- [x] Separator — Task 6 adaptive (copies tier color) and static (`SEPARATOR_STATIC`) modes
- [x] General tab controls — Task 7 adds 4 new buttons with labels and save wiring
- [x] Colors tab — Task 8 adds `SEPARATOR_STATIC` and `PEAK_INDICATOR` rows with color pickers
- [x] Advanced tab — Task 9 adds cache clear button
- [x] Lookup screen — Task 10 adds peak column and switches to 7px bitmap font icons
- [x] All existing features preserved — draw distance, show self, Finnish UI, refresh interval, auto-update, custom decorations, HSV color picker, config migration, ModMenu, `/stt <player>`, `/suomitiertagger kit` all untouched
