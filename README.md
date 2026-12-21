# LiteLights

LiteLights is a client-side Fabric mod for Minecraft 26.4. It adds shadows, better water, sky, fog, weather and ambient particles, but keeps the vanilla look, and it's fast enough to run on a normal setup next to Sodium. Every effect has its own setting, and most of them are on by default. It also has far terrain of its own and visual snow, both on by default since 1.3.1.

**On Minecraft 26.4 LiteLights needs Vulkan.** Set Video Settings > Graphics API to Prefer Vulkan. On OpenGL it switches itself off for that session and tells you so once: the game looks exactly as it does without LiteLights, and your settings stay as they are for the next start on Vulkan. If you need OpenGL, stay on LiteLights 1.2.4+26.3 with Minecraft 26.3 (that line is frozen).

![LiteLights at default settings](docs/preview.jpg)

*LiteLights on Sodium, with no resource packs.*

## What it does

- **Shadows:** cached sun and moon shadows, creature shadows instead of vanilla's round blob, and five detail levels.
- **Lighting:** bloom, sunbeams (above and under water), glint on water, ice, metal and glass, colour grading by time of day, and enchantment outlines on held items and armour.
- **Water:** natural colours with depth, reflections, caustics, edge foam, large water textures, splashes, ocean waves and wakes behind boats and swimmers.
- **Sky and fog:** LiteLights' own sun, moon and stars, clouds in one or two layers, haze with mist banks and biome colours, the aurora borealis, meteor showers, distant fireworks and rainbows after the rain.
- **Layered clouds** (Experimental, the default since 1.3.1): Fancy's boxes in up to four levels, with tall clouds, and storms with towers and an anvil reaching through them. The Dynamic clouds of earlier versions were retired in 1.3.0; a saved Dynamic becomes Layered.
- **Weather:** its own rain and snow, rolling mist along the ground, storm fog for each kind of storm, sandstorms and haboobs, puddles in the rain, snow on leaves and under trees, rain drips and wall streaks, and frost, snow and sand on windows.
- **Visual snow** (on by default since 1.3.1): snow drawn on the land as it lies, without placing a block: on stairs, slabs, fences and walls, on each step of a stack of narrower blocks, over block edges, under trees and overhangs, white grass in snow, and on far terrain.
- **Particles and plants:** fireflies, dust, pollen, better fire and smoke, ember veins, and swaying grass, plants and leaves.
- **Far terrain** (Experimental, on by default since 1.3.1): the land you have visited, drawn up to 16 km past the render distance with the game's own textures in LiteLights' light and haze, with far water, far lights at night, far shadows, far ambient occlusion and lit beacons' beams. With LambdaBetterGrass installed, far grass shows on all sides of a slope as LambdaBetterGrass draws it near you. Nothing is generated and nothing is asked of the server. **Seed generation** (also Experimental and off) adds land you haven't visited yet, worked out from the world's seed.
- **Far shadows:** the sun's shadows carry on past the shadow distance over the land beyond it.
- **Overlays:** softer blocks like grass and sand spill onto harder ones, with textures made from whatever resource packs you have loaded. This one needs Continuity, which has no 26.4 build yet, so on 26.4 it stays asleep for now.

The first time you start the game with LiteLights, it asks how powerful your computer is and sets itself up to suit, or keeps the creator's recommended settings, then which anti-aliasing to use (Off, FXAA, TAA, FSR 1 or the recommended FSR 3, with the render scale for FSR). If you played 1.3.0, your settings stay as they were; General > Run first-time setup again asks both questions. Everything is in LiteLights' settings screen (through Mod Menu or a keybind you set), and in Sodium's Video Settings if you have Sodium.

## Install

1. Install Fabric Loader 0.20.1 or newer and Fabric API 0.169.2+26.4 or newer for Minecraft 26.4, on Java 25, and set Graphics API to Prefer Vulkan.
2. Drop the jar from the [latest release](../../releases/latest) into your `mods` folder.
3. Optional: Sodium 0.9.4, Mod Menu, Almanac 1.3.0+26.4 (seasons and regional weather), Joinery 0.2.0+26.4 or newer (shadows for every block in its shared block spaces). Recommended alongside: LambDynamicLights, LambdaBetterGrass, Visuality and Subtle Effects.
4. Optional, for server owners: the same jar in a dedicated Fabric server's `mods` folder (beside Fabric API) is the seed helper. It only sends players whose LiteLights asks the world's seed, so their seed generation works; none of the graphics loads on the server. You can narrow it to operators or named players, or switch it off, in `config/litelights-seed-helper.json`. A world's seed lets players work out where structures and ores are, so only install it if you're fine with that.

## Compatibility

- Works with Sodium 0.9.4, or the vanilla renderer. Sodium Extra, Reese's Sodium Options, Lithium and LambDynamicLights were run alongside on 26.4.
- Needs Vulkan on 26.4 (see above). I've only been able to test on an AMD card on Linux so far.
- Doesn't work with Iris. It's a different approach to the same problem, so pick one.
- If you have Particle Rain, Immersive Storms, Weather Glass, Wakes, Big Water or Streams Reflowing, LiteLights turns off its own version of whatever that mod does, and the settings screen tells you which.
- Voxy and Distant Horizons support was dropped in 1.0.8, as LiteLights has far terrain of its own: with either installed, LiteLights leaves their terrain as they draw it and keeps its own far terrain and far shadows off. Punchy! works, outlines included.
- With Almanac (on your game or only on the server), LiteLights' rain, snow, puddles, sandstorms and the rest follow the seasons: snow over winter plains, rain in a winter desert. The visual snow builds up in Almanac's layers and thaws with it, near and on far terrain. With Almanac's regional weather the Layered clouds draw its storms where they are, so you can watch one come and go, and far land shows the snow each place has. On 26.4 use **Almanac 1.3.0+26.4**; both mods carry the same Layered Clouds library (1.5.0). Other seasons mods that change vanilla's own rain and snow should work the same way, but I haven't tested them.
- With Joinery (0.2.0 or newer), every block in one of its shared block spaces casts its own shadow where Joinery draws it: a lantern on a slab, two different half slabs, four fence posts in the corners of one space.

**On a Mac:** I haven't been able to test LiteLights on real Apple hardware. On 26.4 it needs Vulkan, which Minecraft on a Mac may not offer; on OpenGL it stays off and says so. The Mac troubleshooting steps of the 1.2 versions were for OpenGL and are gone.

If something breaks, please open an issue with your log and mod list and I'll take a look.

## Credits

LiteLights is written from scratch. A lot of the ideas came from other mods though, and they deserve the credit for those:

- **ImmersiveVFX** by Shinyflvres: the cached shadow map, forward-shaded effects and biome atmosphere.
- **Big Water** by Tec: large water textures. LiteLights ships Big Water's CC0 water and lava textures.
- **Particular** by Chai: the jump splash.
- **Immersive Storms** by TheDeathlyCow: storm atmosphere.
- **Squall** by comedy: lightning flickering inside the clouds.
- **Tempestra** by Moth_SKW: branching lightning bolts.
- **Weather Glass** by duffopuffo: weather on glass.
- **Particle Rain** by pigcart: rain drips and wall streaks.
- **Wakes** by Goby56: wakes behind boats and swimmers.
- **Falling Leaves** by Fourmisain: leaves falling from trees on the wind.
- **You Must Have The Rain** by AppleNButter: rainbows after the rain.
- **Snow** by IMB11: leaves turning white while it snows, and snow under trees.
- **Swinging Lanterns** by Rilith: lanterns and their chains swinging in the wind.
- **Lava Particles | More** by stepqq: the heat shimmer.
- **LambdaBetterGrass** by LambdAurora: snow on blocks that can't hold it (the visual snow).
- **Snow! Real Magic** by Snownee: snow over block edges.
- **Simple Clouds** by nonamecrackers2: the Dynamic clouds of earlier versions (retired in 1.3.0).
- **ProtoManly's Weather** by ProtoManly: the clouds and the weather under them worked out alike for everyone.
- **Create: Sky** by LockBoss: no rain over the clouds' tops, and drifting cloud shadows.
- **Voxy** by MCRcortex and **Distant Horizons** by the Distant Horizons team: far terrain.
- **Voxy SeedGen** by Möbius: far terrain predicted from the seed.
- **Continuity** by Pepper_Bell, which the overlays draw through (once it has a 26.4 build).
- **LambDynamicLights** and **LambdaBetterGrass** by LambdAurora, **Visuality** by PinkGoosik and **Subtle Effects** by MincraftEinstein, which I recommend running alongside it.

None of those mods' code, shaders or textures were used, apart from Big Water's CC0 textures. The full list with links is in [CREDITS.md](CREDITS.md).

## License

MIT, see [LICENSE](LICENSE). A few things in here aren't mine and keep their own terms, and `LICENSE` lists them:

- the shaders in `shaders/core/` are modified copies of Minecraft's and still belong to Mojang;
- Big Water's textures are CC0;
- the hash functions in `noise.glsl` are Dave Hoskins' (MIT);
- the rain splash sprites and the icon are made from vanilla textures.

## Building

```
JAVA_HOME=/path/to/jdk-25 ./gradlew build
```

Gradle has to run on Java 25 (newer JDKs can't load the build script yet). The build downloads Almanac's and Joinery's jars from their GitHub releases to compile against (both stay optional when you play). The jar ends up in `build/libs/`.
