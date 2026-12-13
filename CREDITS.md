# Credits

LiteLights is written from scratch. Where an idea came from another project, it is credited here as "idea by". No code, shaders or data were copied from those projects, with three exceptions noted below (Big Water's textures, which are CC0, AMD's FSR, which is MIT, and a few small pieces of Vectors, which is MIT).

- **Rendering ideas** (cached shadow map, forward-shaded effects, biome atmosphere): idea by Shinyflvres (ImmersiveVFX), whose atmosphere effects were in turn inspired by Oreville Studios' Realistic Biomes.
- **Large water textures:** idea by Tec (Big Water). Vanilla-style water and lava textures by Tec, from Big Water, CC0-1.0.
- **Jump splash:** idea by Chai (Particular).
- **Storm atmosphere** (sandstorm fog, blizzards, swamp and pale garden fog, ambient wind, dark pale-garden rain): ideas by TheDeathlyCow (Immersive Storms).
- **Lightning in the clouds** (flashes flickering inside the clouds, lighting them and the land): idea by comedy (Squall).
- **Branching lightning** (jagged, forking bolts instead of straight ones): idea by Moth_SKW (Tempestra).
- **Weather on glass** (frost, stuck snow, dust after sandstorms): glass weather idea by duffopuffo (Weather Glass).
- **Rain drips and wall streaks** (on walls and glass): drip and streak ideas by pigcart (Particle Rain).
- **Wakes** (behind boats and swimmers, rings where things fall in, bow spray): wake idea by Goby56 (Wakes). Written from scratch from Wakes' public description and the textbook wave equation; no code, shaders or textures used.
- **Falling leaves** (from every kind of tree, drifting on the wind): idea by Fourmisain (Falling Leaves). Written from its public description only; LiteLights' falling leaves are vanilla's own leaf particles, steered by LiteLights' wind.
- **Rainbows** (after rain and thunderstorms): rainbow idea by AppleNButter (You Must Have The Rain). Written from scratch from its public description; no code, shaders or textures used.
- **Snowy leaves and ground** (leaves whitening while it snows, a dusting under trees): idea by IMB11 (Snow, formerly Snow Under Trees). Written from scratch from its public description; no code, shaders or textures used.
- **Swaying lanterns** (hanging lanterns, their chains and hanging signs swinging in the wind): idea by Rilith (Swinging Lanterns). Written from scratch from its public description; no code used.
- **Heat shimmer** (the air wavering over lava, fire and hot ground): idea by stepqq (Lava Particles | More), from its heat waves over lava geysers.
- **Snow on blocks** (visual snow: snow on stairs, slabs, walls and fences, and plants and fences standing in snow): idea by LambdAurora (LambdaBetterGrass), whose better snow draws snow on blocks that can't hold it. Written from scratch from what it draws in game; no code, models, textures or block lists used (LiteLights finds the blocks by the game's own classes and shapes).
- **Snow over edges** (visual snow: snow weeping down the sides of blocks under any snow's edge): idea by Snownee (Snow! Real Magic). Written from scratch from its public description; no code, shaders, models or textures used (the drips are LiteLights' own geometry with the game's snow texture).
- **Dynamic clouds, in earlier versions** (big voxel clouds of real height, in formations that grow and shrink, with wider cubes far away): idea by nonamecrackers2 (Simple Clouds), the mod the cloud idea came from. Simple Clouds was studied for the idea. Those clouds and their cloud field were LiteLights' own; the layout of cube sizes by distance (8-block cubes that double in rings, the near ring's radius and the cloud shadow map's size) had the same values as Simple Clouds', which LiteLights then checked against its own measurements. No code, shaders, data or wording were copied. The Dynamic clouds were retired in 1.3.0; the current build has nothing of them.
- **The sky's clouds and weather in step** (the drawn clouds, and the rain and thunder shown under them, worked out from one shared description of the sky that every player's game works out alike): idea by ProtoManly (ProtoManly's Weather). No code, shaders, data or wording used.
- **No rain over the clouds' tops, and cloud shadows drifting over the land:** ideas by LockBoss (Create: Sky). No code, shaders, data or wording used.
- **Far terrain** (the land drawn far past the render distance): follows the idea of far terrain in Voxy by MCRcortex and Distant Horizons by the Distant Horizons team. LiteLights' far terrain is written from scratch; no code, shaders, data or wording of either was used.
- **Seed generation** (far land not visited yet, predicted from the world's seed): idea by Möbius (Voxy SeedGen). Written from the game's own classes and the author's own earlier seed-generation projects (`voxy-seedgen-companion`, whose lessons are the author's own work); nothing of Voxy SeedGen's code, data or wording, or of its port, was used.
- **FSR 1 and FSR 3 upscaling** (Upscaling on the General page, Experimental): ported from AMD's FidelityFX SDK 1.1.4, FSR 1 (EASU and RCAS) and the FSR 3.1 upscaler (not its frame generation), MIT licensed, Copyright (C) 2024 Advanced Micro Devices, Inc. The compute passes are rewritten as fragment passes for the game's render API; AMD's licence text ships in the jar as `META-INF/AMD-FidelityFX-LICENSE.txt`. Nothing was taken from any other FSR port.
- **Overlays module:** draws through Continuity (Pepper_Bell); on Minecraft 26.4 it never starts until Continuity has a 26.4 build.
- **Recommended:** LambDynamicLights and LambdaBetterGrass by LambdAurora, Visuality by PinkGoosik, and Subtle Effects by MincraftEinstein.

## Features taken from Vectors

The features below were taken and adapted from **Vectors by xsoras** (published on Modrinth by their organisation Lamapi, https://modrinth.com/mod/vectors), **version 1.6.0** (`vectors-1.6.0-mc26.4-fabric.jar`, SHA-256 `3b4eae7ef21a2858397ee09b945a830d78720b0e256620b97c6ce5e19d514eb4`), which was licensed as **MIT** at the time of retrieval (2026-12-12). Its MIT notice is in `LICENSE`. Each feature says whether Vectors' code was adapted or only its idea was used; where code was adapted, the file says so at the top of the adapted part. All of them arrived in 1.3.4+26.4.

- **Fewer texture reads with RGSS filtering** (code adapted). With the game's RGSS texture filtering on, the terrain shaders blend four or eight extra texture reads into every pixel, by a weight that is zero for ground close enough that a pixel covers a texel or less. LiteLights now works out that weight first and only takes the extra reads where it is above zero, so the picture is exactly the same and near ground costs less. Where: LiteLights' terrain shader for Sodium (`shaders/sodium/block_layer_opaque.fsh`), its vanilla terrain shader (`shaders/core/terrain.fsh`, its own copy of vanilla's RGSS read) and far water (`farterrain/far_land.fsh`).
- **Far land's animated textures keep moving under Sodium** (idea only). Sodium's Animate Only Visible Textures animates only the textures its own visible chunks use, so far water and lava could stand still when no near chunk with them was on screen. Vectors showed that Sodium's public sprite API can mark a texture as in use; LiteLights' far terrain now marks the animated textures of the far land it draws each frame. Where: `farterrain`, `land/AnimatedFarSprites.java`.
- **Part of the particle limit kept for particles near the camera** (idea only). When a kind of particle (weather, fire and so on) is near its limit, the last quarter of its room goes only to particles within 16 blocks of the camera, so far-off drops can't crowd out the ones you see largest. Where: `particles/SpawnQueue.java`.
- **Ambient particles looked up once per biome** (idea only). Every tick the game checks over a thousand random blocks for floating particles such as ash and spores, and asks for each one which particles its biome has. LiteLights remembers the answer per biome for the rest of that tick, and only when the answer can't depend on anything but the biome. Vectors remembers it per group of blocks, which is no longer exact now that biomes are stored per block, so the rule here is LiteLights' own. Where: `speedups/AmbientParticleCache.java` and `mixin/speedups/ClientLevelAmbientMixin.java`.
- **No sound listener update while the camera stands still** (code adapted). Every frame the game tells the sound system where the camera is and which way it faces. When neither has changed since the last update and the sound system already holds those values, LiteLights skips the update. The comparison with the last update is adapted from Vectors; the check against what the sound system holds (so a restarted sound system still gets the camera) is LiteLights' own. Where: `speedups/StillSoundListener.java` and `mixin/speedups/SoundEngineMixin.java`.
- **Quicker block entity renderer lookup** (idea only). Chests, signs and other block entities each look up how they are drawn every frame. Vectors copies the lookup table into a faster kind of map; measured, that was no quicker, so LiteLights instead lets each kind of block entity remember its renderer until the next resource reload. Where: `speedups/RendererSlot.java` and `mixin/speedups/BlockEntityRenderDispatcherMixin.java`.

## Links

| Project | Author | Used | Link |
|---|---|---|---|
| ImmersiveVFX | Shinyflvres | Ideas: cached shadow map, forward-shaded effects, biome atmosphere | https://www.curseforge.com/minecraft/mc-mods/immersivevfx |
| Realistic Biomes | Oreville Studios | Inspiration behind ImmersiveVFX's atmosphere effects | https://www.minecraft.net/en-us/article/lets-play-realistic-biomes |
| Big Water | Tec | Idea (large water and lava textures) and its vanilla-style textures (CC0-1.0) | https://modrinth.com/mod/big-water |
| Particular | Chai | Idea (jump splash) | https://modrinth.com/mod/particular |
| Immersive Storms | TheDeathlyCow | Ideas (storm atmosphere) | https://modrinth.com/mod/immersive-storms |
| Squall | comedy | Idea (lightning in the clouds) | https://www.curseforge.com/minecraft/mc-mods/squall |
| Tempestra | Moth_SKW | Idea (branching lightning) | https://modrinth.com/mod/tempestra |
| Weather Glass | duffopuffo | Idea (weather on glass) | https://www.curseforge.com/minecraft/mc-mods/weather-glass |
| Particle Rain | pigcart | Ideas (rain drips, water streaks on walls) | https://modrinth.com/mod/particle-rain |
| Wakes | Goby56 | Idea (wakes behind boats and swimmers) | https://modrinth.com/mod/wakes |
| Falling Leaves | Fourmisain | Idea (falling leaves on the wind) | https://modrinth.com/mod/fallingleaves |
| You Must Have The Rain | AppleNButter | Idea (rainbows after rain) | https://modrinth.com/mod/you-must-have-the-rain |
| Snow | IMB11 | Idea (snowy leaves, snow under trees) | https://modrinth.com/mod/snow |
| Swinging Lanterns | Rilith | Idea (swinging lanterns and chains) | https://modrinth.com/mod/swinging-lanterns |
| Lava Particles \| More | stepqq | Idea (heat shimmer) | https://www.curseforge.com/minecraft/mc-mods/lava-particles-more |
| Snow! Real Magic | Snownee | Idea (snow over edges) | https://modrinth.com/mod/snow-real-magic |
| Simple Clouds | nonamecrackers2 | Idea (the Dynamic clouds, retired in 1.3.0) | https://www.curseforge.com/minecraft/mc-mods/simple-clouds |
| ProtoManly's Weather | ProtoManly | Idea (the clouds and the weather shown in step) | https://modrinth.com/mod/protomanlys-weather |
| Create: Sky | LockBoss | Ideas (no rain over the clouds' tops, drifting cloud shadows) | https://www.curseforge.com/minecraft/mc-mods/create-sky |
| Voxy | MCRcortex | Idea (far terrain) | https://modrinth.com/mod/voxy |
| Distant Horizons | the Distant Horizons team | Idea (far terrain) | https://modrinth.com/mod/distanthorizons |
| Voxy SeedGen | Möbius | Idea (far terrain predicted from the seed) | https://www.curseforge.com/minecraft/mc-mods/voxy-seedgen |
| FidelityFX SDK (FSR 1, FSR 3.1 upscaler) | AMD | Code: the upscaling shaders, ported (MIT) | https://github.com/GPUOpen-LibrariesAndSDKs/FidelityFX-SDK |
| Vectors | xsoras (Lamapi) | Code (RGSS read skip, still sound listener, adapted; MIT) and ideas (far sprites under Sodium, near particle reserve, ambient particle cache, renderer lookup) | https://modrinth.com/mod/vectors |
| Continuity | Pepper_Bell | Draws the overlays | https://modrinth.com/mod/continuity |
| LambDynamicLights | LambdAurora | Recommended companion | https://modrinth.com/mod/lambdynamiclights |
| LambdaBetterGrass | LambdAurora | Idea (snow on blocks); recommended companion | https://modrinth.com/mod/lambdabettergrass |
| Visuality | PinkGoosik | Recommended companion | https://modrinth.com/mod/visuality |
| Subtle Effects | MincraftEinstein | Recommended companion | https://modrinth.com/mod/subtle-effects |

## Licences

- **LiteLights**, including the overlays module: MIT licence, THENATHE. Its full text, and a Third-party content section with the notices for the Big Water textures, the hash, the core shaders, the splash sprites and the icon, are in `LICENSE`, which ships in the jar's `META-INF` beside this file.
- **Layered Clouds** (MIT licence, THENATHE), the pure-Java side of the Layered clouds, is included in the jar (`META-INF/jars/`; 1.5.0 in 1.3.0+26.4 and 1.3.1+26.4, 1.6.0 in 1.3.2+26.4, 1.7.0 from 1.3.4+26.4) and shared with Almanac, by the same author.
- **Big Water's vanilla-style water and lava textures** (`assets/litelights/textures/fluid/`): CC0 1.0 Universal, by Tec. What was changed (lossless recompression, and only the shown frames of `lava_flow.png` kept) is in `assets/litelights/textures/fluid/license-bigwater-textures.txt`, which ships in the jar beside them.
- **Squall** and **Tempestra** are not included, and none of their code, shaders or textures were opened: lightning in the clouds and the branching bolts were written from their public descriptions only.
- **Weather Glass** (PolyForm Shield) and **Particle Rain** are not included, and none of their code, shaders or textures were opened: weather on glass, drips and wall streaks were written from their public descriptions only.
- **Wakes** (Goby56's, and its port Wakes Reforged; both GPL-3.0) is not included, and none of its code, shaders, textures or design notes were opened: LiteLights' wakes were written from its public description, changelog and pictures only.
- **"Hash without Sine"** by Dave Hoskins (MIT licence, Copyright (c)2014 David Hoskins, https://www.shadertoy.com/view/4djSRW): the three small hash functions in `shaders/include/noise.glsl` are his widely shared snippet. His copyright and permission notice is above them there, and in `LICENSE`.
- **Minecraft's core shaders:** the files in `shaders/core/` are modified copies of Mojang's vanilla shaders. They are still Mojang's and aren't covered by LiteLights' MIT licence; only LiteLights' own changes are. `shaders/core/readme.txt` says the same.
- **Soft rain splash sprites** (`textures/particle/rain_splash_soft_0` to `_3`): the same shapes as vanilla's rain splashes, recoloured white. They are a few pixels each, and we treat them as free use.
- **Mod icon:** an oak tree made from vanilla's oak log and leaf textures (`tools/render_icon.py`). Our position is that it's a transparent, actively artistic free use of them.
- **Sodium** (PolyForm Shield 1.0.0) is not included and none of its code is copied. When Sodium is installed, LiteLights' Sodium terrain shader includes Sodium's own shader includes from Sodium's jar at run time, and LiteLights' pages in Sodium's Video Settings use Sodium's public config API.
- **Continuity** is not included; the overlays module calls its public API when it is installed.
- **Vectors** by xsoras (MIT licence, version 1.6.0) is not included. Two small pieces of its code were adapted into LiteLights (the RGSS read skip and the still sound listener, above); its MIT notice is in `LICENSE`.
