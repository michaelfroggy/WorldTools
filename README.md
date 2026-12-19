# WorldTools for Fabric 26.3

Press **F12** to record an area. Explore it, then press **F12** again to make a new local world. This branch focuses on builds that use resource packs, note-block models, display entities and armor stands.

Based on [Avanatiker/WorldTools](https://github.com/Avanatiker/WorldTools). This is a focused Java port for Fabric. The upstream 1.21.4 code remains in `common`, `fabric` and `forge` for reference. The active code is under `src`. Upstream's F10 configuration screen, container scanning, player inventories, advancement and statistics capture are outside this port.

## Version 0.2.0

Use a fresh capture for these fixes. Previously dropped frames, overwritten plant states, missing map pixels and unrecorded performances cannot be recovered from an old save alone.

- Player capture stays off. WorldTools also filters recognized player labels, nearby AFK badges, and matching mannequin and player-head display groups. The online names used for matching stay in memory. Server NPCs using the Origin NPC profile are retained. Unlinked cosmetics or names embedded in builds may remain.
- Both item frame types are saved as fixed, keeping their item and rotation even without supporting blocks. Framed maps save received pixels as locked map art. Check the report for missing maps before leaving the area.
- For the carolers or band, start F12 before a song begins. Stand in listening range and capture a complete cycle. Stop on the beat to minimize silence or overlap on repeat. The action bar reports lyric changes and sound events. Inspect the final counts in `worldtools/capture.txt`.
- Playback needs the same pack on the listening client. It uses Minecraft sound event IDs, timing, positions, category, volume, pitch and seed. The mod never records microphone or desktop audio. No sound files are bundled. Sounds already underway at the start, local-only tracks, external audio streams and performances without server sound events may be silent. Entity sounds use their position when triggered.
- Musical text displays with note symbols record styled text changes, including new words on replacement displays at the same position. Lyrics displayed in chat, the HUD or an animated texture are outside this feature. Audio and lyrics replay inside Minecraft. The Blender helper handles motion only.

## Capture

1. Use Minecraft Java **26.3**, Java 25 or newer, Fabric Loader 0.20.1 or newer and Fabric API for 26.3 (tested with 0.166.2 and 0.169.0). Put the WorldTools JAR in that instance's `mods` folder. Use only one version of WorldTools.
2. Join a world you have permission to capture. Stand on solid ground near your intended spawn and wait for the terrain and resource pack to load.
3. Press **F12** or run `/worldtools capture`. The key can be changed under Controls → Multiplayer. The action bar shows progress. Use `/worldtools status` to check it.
4. Explore the area. Move close enough to each decoration for the server to send it, and watch a full animation cycle. Start a separate capture for each area that reuses the same coordinates, especially before switching server instances.
5. Press **F12** again. Wait for the saved-world name in chat. Capture also ends on disconnect or client level change. A large view distance can cause a pause while the final chunks are copied.
6. Open the new world in Singleplayer or find it under the instance's `saves/WorldTools …` folder. Check `worldtools/capture.txt` for counts, warnings and limits. Failed writes are logged in `logs/latest.log` and may leave a partial `.worldtools-…` folder.

Each capture becomes one creative overworld at the original coordinates. The supported vertical range is −64 through 319. Unexplored areas are void. Terrain, biome palettes, client-visible block entities and serializable non-player entities are saved in the 26.3 layout. Lighting and heightmaps rebuild on load. A capture is a visual snapshot. The client cannot recover hidden blocks, unreceived entities, private server data, server-side scripts or the original generator. Custom registries can require matching mods or data packs. Moving or despawning entities can leave their last observed pose.

## Use on a server

Stop the destination server and back it up. Copy the **whole save folder** to a new directory beside the server JAR, for example `or-capture`, then set `level-name=or-capture` in `server.properties`. Start with a separate world and verify the spawn before moving players over. The save uses `dimensions/minecraft/overworld/` and `data/minecraft/`. Copying only region files loses metadata and entities.

Install the same WorldTools JAR and Fabric API on the 26.3 server for playback and note-block protection. The save also opens without WorldTools as a static world. Enable the matching resource pack on viewing clients. No Origin Realms assets are included.

- `worldtools/note-blocks.bin` records captured note-block positions. At those coordinates the mod prevents neighbor and redstone changes from replacing model IDs. This affects real musical circuits too. Direct tuning, editing or replacing a block can still change its state. Move the file out of the world while stopped to restore vanilla updates.
- `worldtools/plants.dat` protects captured tripwire, saplings, leaves, vines and selected other plant types against updates that would change the model. It also suppresses ordinary growth and tripwire triggers at those indexed positions. Remove this file while stopped to restore normal plant behavior.
- `worldtools/performance.dat` loops lyrics and resource-pack sound events on the capture timeline. It has separate limits of 24,000 text changes and 100,000 sound events. Move it out while stopped to silence the loop.
- `worldtools/motion.json` loops recorded display transforms and armor stand poses at 20 ticks per second while those entities are loaded. Move it out while stopped to disable playback. Each entity records up to its first 90 seconds, with a shared limit of 420,000 changed samples per capture. Sampling drops to alternate ticks after half the budget. Item swaps, proprietary rigs, shader effects, AI and plugin events are not reconstructed.

## Sparkle and Blender

1. In Sparkle's **World Importer**, choose **Browse folder** and select the folder containing `level.dat`. Choose `minecraft/overworld`. Enable the same authorized resource pack with the highest priority. Start with a small area. Keep the origin at zero or record the XYZ origin to use below.
2. Import the area with decorations enabled. Verify a known custom block. Seeing ordinary note blocks usually means the pack is missing or its model mappings differ.
3. For animation, install `worldtools_motion.py` from the ZIP (under `blender/` in the source tree) with Blender's **Install from Disk** and enable **WorldTools Motion**. Use **File → Import → WorldTools Motion**, select the world's `worldtools/motion.json` and enter the Sparkle origin in Minecraft coordinates. The helper expects one block per Blender unit.
4. The default creates animation controllers and leaves geometry alone. Sparkle can combine several entities into a single material mesh. Separate the moving parts first. To bind isolated display meshes, select only those meshes before import and enable **Attach selected display meshes**. This reparents selected geometry to a nearby display at the first frame while keeping the starting placement. Ambiguous matches and meshes with existing animation are skipped. Check placement if the imported pose differs from the first recorded pose.
5. For crowded scenes or armor stands, parent parts manually to the matching controllers and set the rig pivots. The helper creates rotation tracks for the six armor stand parts. It does not create a character rig. The Blender timeline plays the recorded interval once.

## Build and verify

Run `./gradlew build` or `.\gradlew.bat build` on Windows with JDK 25 or 26. The installable JAR is under `build/libs`. The sources JAR is for development. `roundTrip` boots the Minecraft serializers and checks an animated item display, note-block properties, the protected position index, spawn, negative chunk coordinates and playback timing. It writes a small sample under `build/fixtures`.

The manual end-to-end check uses a stone platform in chunk (−1, 0), a bell note block with note 23 and powered true at (−12, 65, 6), and a diamond display moving vertically. Capture the fixture with F12, then import that new save into a dedicated 26.3 server and Sparkle. With the matching pack the test note block maps to Mossy Grimrock Bricks. Check that replacing its support with oak planks preserves the model and that the diamond moves one block in both Minecraft and Blender.

GPL-3.0. See [LICENSE.md](LICENSE.md).
