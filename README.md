# Faceless

A slow-burn Slenderman-style horror mod for Minecraft 1.21.1 (NeoForge).

He has no face. He stands at the edge of the trees. Look too long and the static takes you.

## What's in it

1. **Him**: a tall, tendriled figure who stalks you from the treelines and vanishes when you get close or look away. Staring fills your screen with static.
2. **The dread**: synthesized whispers, knocks, breathing and footsteps; fake chat messages; torches that go out, doors that open, chests rearranged, stick totems left nearby.
3. **The pages**: eight illustrated pages nailed to trees, one a day. Each one brings him closer. Ignore one and it follows you home.
4. **The Dead Forest**: take all eight and he takes you. Find eight more by flashlight while he hunts you, then find the door.

Everything escalates over the in-game days. In multiplayer each player is haunted separately, and only the victim sees him.

## Playing

Put `build/libs/faceless-1.0.0.jar` in the `mods` folder of a NeoForge 1.21.1 install.

## Developing

| Command | What it does |
|---|---|
| `gradlew runClient` | Launch a test Minecraft with the mod |
| `gradlew build` | Build the jar into `build/libs/` |
| `gradlew runGameTestServer` | Headless automated checks (also catches dedicated-server crashes) |
| `java tools/GenTextures.java` | Regenerate textures |
| `powershell -File tools/convert-sounds.ps1` | Re-synthesize all sounds (needs FFmpeg) |
| `java tools/ImportPage.java <image> <1-8>` | Import a page illustration |

Testing commands (cheats on): `/faceless stage <0-3>`, `/faceless summon`, `/faceless scare <kind>`, `/faceless page`, `/faceless pages <n>`, `/faceless forest [leave|exit]`, `/faceless info`.
Creative mode shows a red guide line to the current page or door.
