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
7. **He hears you** (needs [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat)): he listens all the time and speaks up when the talk is about him: his name, insults, or friends talking about him. His answer arrives as a whisper in chat, with a whisper sound from wherever he's standing. In the Dead Forest, whispering is safe, talking draws him closer, and shouting brings him straight to you; a little meter shows how loud you are.
8. **How it ends**: at the Dead Forest door he's waiting, and asks you to stay. How he feels about you and your answer decide the ending:

   | He feels... | You say yes | You say no |
   |---|---|---|
   | Obsessed | **Faceless**: you become him | **Taken**: you live in the Dead Forest now |
   | Fond | **A home in the forest**: he turns gentle | **Heartbroken**: he leaves forever |
   | Curious | **Erased**: everything you had is gone, you wake somewhere strange | (same) |
   | Wary | A coin flip: **erased**, or he simply lets you go (and asks again next time) | (same) |
   | Hostile | **Killed**: you become a spectator | (same) |

   Taken, heartbroken, erased and killed are real, but can be undone by an op or by anyone leaving a **Totem of Undying** in that player's shrine barrel. In multiplayer: two players he's obsessed with make a **love triangle**; two fond players who've spent 20 minutes together can share a **family** ending; the friend who did most to make him love you gets the **matchmaker** ending; and if he's obsessed with you, he gets **jealous** of whoever you spend too much time near. A player who became Faceless is drawn as him, gives others the static, and can step forward a short way (V key) when nobody is watching.

Everything escalates over the in-game days. In multiplayer each player is haunted separately, and only the victim sees him.

## Playing

Put `build/libs/faceless-1.0.0.jar` in the `mods` folder of a NeoForge 1.21.1 install.

## Optional AI replies

By default he answers with hand-written lines. To let him write his own, put a free Groq API key into the mod's config (Mods > Faceless > Config in game, or `config/faceless-common.toml`). Messages players write to him are then sent to Groq. If someone writes about real distress he always drops the act and gives a gentle, out-of-character reply. `listenToChat` turns chat replies off.

For voice, also add an AssemblyAI key, which turns speech into words. With it, what everyone says over voice chat is sent to AssemblyAI. Without it, he can't understand words, but Dead Forest loudness still works. `listenToVoice` turns voice off; `talkDecibels` and `shoutDecibels` tune how loud counts as talking and shouting.

## Sound credits

These sounds are public domain (CC0) recordings from [OpenGameArt](https://opengameart.org), trimmed and mixed for the mod. Credit isn't required, but they deserve it:

- Heartbeat: "Heartbeat (single sound)" by Independent.nu
- Teleport: "Frequency Static Sound Effects" by bretbernhoft, and "Muffled Distant Explosion" by NenadSimic
- Music box: "4 Music Box Tracks" (spooky waltz) by Aureolus_Omicron, slowed and detuned
- Hum: "Ghostly Humming" by Nocturnal_Vanguard
- Tendrils: "Tree Creaking" by AntumDeluge (from Department64), "40 CC0 water / splash / slime SFX" by rubberduck, and "Squish Sounds Effects" by EZduzziteh

All other sounds are synthesized by `tools/GenSounds.java`.

## Developing

| Command | What it does |
|---|---|
| `gradlew runClient` | Launch a test Minecraft with the mod |
| `gradlew build` | Build the jar into `build/libs/` |
| `gradlew runGameTestServer` | Headless automated checks (also catches dedicated-server crashes) |
| `gradlew runGameTestServer -PnoVoice` | The same checks without Simple Voice Chat installed |
| `java tools/GenTextures.java` | Regenerate textures |
| `powershell -File tools/convert-sounds.ps1` | Re-synthesize all sounds (needs FFmpeg) |
| `java tools/ImportPage.java <image> <1-8>` | Import a page illustration |

Testing commands (cheats on): `/faceless confess` (he asks his question now), `/faceless ending <name>` (play an ending), `/faceless undoending [players]`, `/faceless hear <words>` (pretend you said it over voice chat), `/faceless noise <-60..0>` (pretend you made that much noise in the Dead Forest), `/faceless stage <0-3>`, `/faceless summon`, `/faceless scare <kind>`, `/faceless page`, `/faceless pages <n>`, `/faceless forest [leave|exit]`, `/faceless info`.
Creative mode shows a red guide line to the current page or door.
