# TierTagger test client

Launch an isolated Minecraft development client with the current mod sources:

```powershell
.\gradlew.bat runTestClient
```

The client stores worlds, options, logs, and mod configuration in `run-test/`.
This keeps test data separate from the normal Loom `runClient` profile.
Before launch, Gradle installs Carpet v26.2 into `run-test/mods/`. Carpet remains
test-client-only and is not bundled into the TierTagger release JAR.

## Manual smoke test

1. Confirm `SuomiTierTagger` appears in the loaded mod list.
2. Join a world or server.
3. Press `K` and check every settings tab.
4. Run `/stt status`, `/stt refresh`, and `/stt <player>`.
5. Check nametags, player list, and chat tier rendering.
6. Inspect `run-test/logs/latest.log` if anything fails.

Run unit tests without launching Minecraft:

```powershell
.\gradlew.bat test
```
