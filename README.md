# SuomiTierTagger

A Fabric client mod that shows [Suomi Tier List](https://suomitierlist.com) tiers next to player names in Minecraft.

[Download on Modrinth](https://modrinth.com/mod/suomi-tier-tagger)

## Features

- Tiers on nametags, in the tab list and in chat, each of which can be turned on or off
- Kit icons for Sword, Axe, NethPot, UHC, DiaPot, Crystal, SMP, Mace and Spear
- Shows a player's best tier across all kits, or one kit you choose
- Optional peak tiers and retired markers
- Custom tier colors
- Player lookup with `/stt <player>`
- Updates itself from Modrinth, if you allow it

The mod's text is in Finnish.

## Usage

Install [Fabric Loader](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api), then put the mod's JAR in your `mods` folder.

| Action | How |
|---|---|
| Open settings | Tap `K` (change it under Controls) |
| Choose the shown kit | Hold `K`, point at a kit and release |
| Look up a player | `/stt <player>` |
| Refresh tier data | `/stt refresh` |
| Show sync status | `/stt status` |

Tier data comes from `data.suomitierlist.com` and refreshes in the background.

## Building

You need JDK 21.

```sh
./gradlew build
```

The JAR ends up in `build/libs/`. On Windows, use `gradlew.bat`.

`main` builds for Minecraft 1.21.11. The `26.1`, `26.2`, `26.3` and `26.4` branches build for those Minecraft versions. The `26.4` build also runs on 26.4.1.

## License

[MIT](LICENSE)
