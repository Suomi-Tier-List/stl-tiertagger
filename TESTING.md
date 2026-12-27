# TierTagger test client

Launch an isolated Minecraft development client with the current mod sources:

```powershell
.\gradlew.bat runTestClient
```

The client stores worlds, options, logs, and mod configuration in `run-test/`.
This keeps test data separate from the normal Loom `runClient` profile.
Before launch, Gradle installs the Carpet release tagged for Minecraft 26.1 into `run-test/mods/`. Carpet remains
test-client-only and is not bundled into the TierTagger release JAR.

## Manual smoke test

1. Confirm `SuomiTierTagger` appears in the loaded mod list.
2. Join a world or server.
3. Hold `K`: the kit wheel opens. Keep walking, aim at a kit and release; the kit
   changes. Release in the middle and nothing changes.
4. Tap `K`: the settings drawer opens on the right. Open every section, check that
   changes show in the world at once, and that Undo and closing without saving
   bring the old settings back.
5. Run `/stt status`, `/stt refresh`, and `/stt <player>`.
6. Check nametags, player list, and chat tier rendering.
7. Inspect `run-test/logs/latest.log` if anything fails.

Run unit tests without launching Minecraft:

```powershell
.\gradlew.bat test
```

## Auto-updater test platform

Run the isolated shutdown handoff test:

```powershell
.\gradlew.bat runUpdaterHandoffTest
```

This launches a short-lived stand-in for Minecraft, starts the production
external update helper, exits the stand-in, and verifies the resulting swap.
It checks that the old JAR becomes `.jar.disabled`, the pending JAR becomes the
target, pending files are cleared, success and diagnostic markers are written,
and exactly one active SuomiTierTagger JAR remains. Test files are kept under
`build/updater-handoff-test/`; no normal Minecraft directory is touched.

Launch an isolated Minecraft client with a seeded next-start status marker:

```powershell
.\gradlew.bat runUpdaterStatusTest
```

The default marker is `SUCCESS`. The other states can be inspected with:

```powershell
.\gradlew.bat runUpdaterStatusTest -PupdaterStatus=FAILED
.\gradlew.bat runUpdaterStatusTest -PupdaterStatus=PENDING
```

This profile uses `run-updater-status/` and automatically saves a screenshot
after the reminder is visible. The capture hook is enabled only in Fabric's
development environment and only for this explicit Gradle run configuration.

The handoff test intentionally uses a local copy of the built JAR, so it does
not weaken or bypass the production updater's HTTPS restriction. Modrinth
release selection, SHA-512 checking, and Fabric JAR validation remain covered
by the focused updater unit tests. A real unpublished Modrinth download cannot
be exercised until a compatible test or release version exists there.
