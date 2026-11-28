# Faceless

A slow-burn Slenderman-style horror mod for Minecraft 1.21.1 (NeoForge).

He has no face. He stands at the edge of the trees. Look too long and the static takes you.

## What's in it

1. **Him**: a tall, tendriled figure who stalks you from the treelines and vanishes when you get close or look away. Staring fills your screen with static.
2. **The dread**: synthesized whispers, knocks, breathing and footsteps; fake chat messages; torches that go out, doors that open, chests rearranged, stick totems left nearby.
3. **The pages**: eight illustrated pages nailed to trees, one a day. Each one brings him closer. Ignore one and it follows you home.
4. **The Dead Forest**: take all eight and he takes you. Find eight more by flashlight while he hunts you, then find the door.

5. **He likes you**: treat him kindly and he softens, from hostile to obsessed. Once he's curious he builds you a little shrine near your bed with a barrel for gifts, leaves gifts back, and later protects you.
6. **He writes back**: put a sign near his shrine and he answers on a waxed dark oak sign of his own. Leave a book and quill in the barrel and he takes it and writes a letter back. Once he's curious he also hears chat that mentions him (or when he's near, or right after he whispers), and sometimes nails his answer to a tree as a page. A friend writing at your shrine counts for you.

Everything escalates over the in-game days. In multiplayer each player is haunted separately, and only the victim sees him.

## Playing

Put `build/libs/faceless-1.0.0.jar` in the `mods` folder of a NeoForge 1.21.1 install.

## Optional AI replies

By default he answers with hand-written lines. To let him write his own, put a free Groq API key into the mod's config (Mods > Faceless > Config in game, or `config/faceless-common.toml`). Messages players write to him are then sent to Groq. If someone writes about real distress he always drops the act and gives a gentle, out-of-character reply. `listenToChat` turns chat replies off.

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
