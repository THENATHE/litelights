# Layered Clouds

The pure-Java side of the Layered clouds, shared by two Fabric mods for Minecraft 26.3 and 26.4 by THENATHE: **LiteLights**
draws them with its own light, fog and shadows, and **Almanac** draws them on its own when LiteLights isn't installed.
A library: it draws nothing itself and has no game classes, so its tests need no game.

What it holds:

- **The sky as levels of boxes** in vanilla's Fancy style: up to four levels, each a grid of its own box size, with flat
  clouds on every level and clumps and tall stepped clouds that reach up through the levels as one connected body
  (`LayeredField`, `LayeredBodies`, `LayeredLevels`).
- **Storm domes** (since 1.2.0): over a storm, a few broad, rounded, lumpy masses rising out of the deck as one shape,
  wider than tall; a thunderstorm's clearly larger and taller. Before 1.2.0 a storm raised narrow stepped towers, for
  every caller; since 1.3.0 a thunderstorm's domes stand about half as tall as its towers did. Since 1.5.0 each dome is
  a low base with towers on it whose heights follow the storm's maturity (a slow noise across the sky: some low, a few
  past the dome's height), leaning downwind; a tower needs more lift the taller it is, so a storm's weak edge loses its
  towers before its base and deck; and a mature thunderstorm spreads a thin, flat-bottomed anvil from its tallest tower,
  reaching out downwind past the mass. The wind's direction comes from `LayeredWeather.withWind` (west, as vanilla's
  clouds drift, when not given). The heights on average are 1.3.0's (`StormDomesTest`, `StormMaturityTest`).
- **Storm decks** where the weather says: the caller hands in the weather of a tick as a `LayeredWeather`, an overcast
  over the whole sky and each storm's area (an ellipse, or the union of a few lobes), in cloud space.
- **The chunks round the camera, their faces and the builds** (`LayeredChunks`, `LayeredMesher`, `LayeredBuilder`):
  each face two 32-bit words, laid out as `LayeredFaces` documents, for a vertex shader to expand into a quad.
- **The fair-weather clouds' settings** (`FairClouds`, since 1.1.0): their density, shared between the levels or not,
  the largest clouds' size, how much sizes vary, how much of the low level is tall clouds, and (since 1.3.0) how often
  the sky opens into broad clear patches through every level (`ClearPatches`). The density holds the cover whatever the
  sizes (larger clouds are fewer); storms keep their own clouds. A request made the 1.0.0 way draws 1.0.0's fair-weather
  sky exactly (`OneZeroSkyTest`), and so do settings of density 50 %, sharing off, largest 100 %, variation 0 %, tall
  20 % and no clear patches, made either way.
- **Meanings of the sizes** (since 1.3.0): settings made with the five values of 1.1.0 keep 1.1.0's meaning
  (`FairClouds.Shapes.ONE_ONE`), so an older mod's sky is unchanged; settings made with six values have 1.3.0's
  (`ONE_THREE`), where past 100 % the very largest clouds grow larger and stand taller for their width, and Tall clouds
  past 20 % makes tall clouds a little more common. The levels above the low one are the same either way.
- **Rounded shapes** (since 1.4.0, `ONE_FOUR`, asked for with `withShapes` or `FairClouds.ONE_FOUR_DEFAULTS`): 1.3.0's
  meaning with every fair-weather shape rounded. A body is a broad mound with narrower, taller ones overlapping on it,
  as a storm's domes are, so it domes on top, rounds over at its rim, bulges and tapers rather than standing in slabs,
  and keeps its size, height and lobed outline; flat clouds on every level lose their lone boxes, square corners and
  notches, cover what they did and keep a one-step rim (`RoundedShapesTest`). At 1.0.0's sizes (largest 100 %, no
  variation, tall 20 %, no clear patches) the shapes stay 1.0.0's, so 1.2.1's sky can still be chosen exactly. A mod
  built against 1.3.0 keeps its sky (`OneZeroSkyTest` pins its defaults and its rows at their most). Storm decks and
  domes are unchanged.
- **The height wave** (since 1.5.0, the rounded shapes only): the low and middle levels' flat clouds ride a slow, smooth
  wave a few clouds long, cut into whole steps, so each stands 0, 1 or 2 steps (up to 8 blocks) over its level's floor
  and neighbours sit at different heights. Where the wave changes step the cover thins to nothing in a lane a few boxes
  wide, so every cloud is lifted whole; the cover elsewhere is raised to make up for the lanes, so each level covers
  what it did. A raised flat cloud on the low level gives way where it would touch a body, so undersides stay flat
  (`RoundedUndersideTest`). The middle level is four steps tall for it (two before); the high levels' wisps are
  unchanged (`HeightWaveTest`).
- **Thinning toward the horizon** (since 1.5.0, the rounded shapes only, when the build request gives the camera's
  height over the clouds' floor): seen from below, past the distance where lines of sight start to cross more than one
  cloud, each fair-weather body is kept with a chance of that distance over its own, whole or not at all, and the flat
  clouds thin by the same share, so the far sky stops piling into a white band and has fewer faces. It eases off as the
  camera climbs and is gone among the clouds or above them; storms are never thinned (`HorizonThinning`,
  `HorizonThinningTest`).
- **Larger clouds, fewer crumbs** (since 1.6.0, the rounded shapes only): the sky's mix of sizes moves up while each
  level covers what it did in 1.5.0. Every level's flat clouds are broader and leave out the crumbs of a few boxes that
  fringed them, so tiny clouds go from over a third of the low level's clouds to under a tenth and are clearly rarer on
  the others; there are fewer clumps and more middling bodies, both broader, the middling ones a step or so taller and
  still as flat for their width. On the low level a medium or large flat cloud heaps up a step or two in its middle
  (four steps at most), the small ones and every rim staying one or two thick. A level's clouds are 30 % less likely
  under the level above's, and a little likelier elsewhere to make up for it, so the levels stack less without the sky
  above or below any cloud emptying; this eases off under an overcast. The tall clouds (the largest bodies), storm decks
  and domes are exactly 1.5.0's. The same seed still gives the same sky, but a world's fair-weather sky differs from
  1.5.0's (`CloudSizesTest`, `SkyCensus`).
- **Small steps and a cloud base with relief** (since 1.7.0, the rounded shapes only): the clumps, middling bodies and
  tall clouds are drawn in the same boxes as every other cloud, a box across and a step or two up at a time. A fine
  billow lifts or lowers each column a step, so broad crowns break into small heads, and the wall round a body's rim and
  the foot of each wall become stairs (at most two steps a box, no column lowered by more than two, so the bulging sides
  and every body's height stay). A tall cloud's underside is no longer the floor right out to its outline: it lies level
  and lowest under the thick middle and rises raggedly, a step at a time, toward the rim, up to three steps, with broad,
  shallow hollows up to two steps deep away from the thickest part; a middling body has 40 % of that relief
  (`RoundedSurface.MIDDLING_RELIEF`, 0 for none) and a clump none. Each column keeps about half its height as cloud and
  shares a face with each neighbour, so nothing opens through a thick part and no lone box hangs under the base. Where a
  body's underside is lifted, a flat cloud under it gives way and a deck under it joins it. How many bodies there are,
  where, their footprints and heights are 1.6.0's; their surfaces and undersides differ, so an existing world's large
  clouds look different underneath and up close (`BodyReliefTest`). `LayeredBuild.cloudBaseAround` gives the underside
  round a point; the floor is still the lowest any cloud reaches. A storm's domes get the same billows and stairs and
  still stand on the floor; its deck and a thunderstorm's anvil are as they were.
- **Detail** (since 1.4.0): how far the full-size boxes reach before they widen with the distance, 50 to 300 % of the
  160 boxes every earlier version kept (`LayeredChunks.select`, the build request's `detail`, `Holder.detail`); 100 %
  chooses exactly the chunks earlier versions chose. Far chunks leave out noise finer than their boxes and bodies
  narrower than half a box, so this is the clouds' only level of detail besides the reach.
- **The veil inside a cloud** (`LayeredInside`, `LayeredBuild.faceDistance`, since 1.4.0): how far the view closes in
  round the camera, 0 to 1, following the boxes' hard faces: clear half a step outside a face, full a step inside,
  counting every level's cloud where they overlap, and crossing between two builds with their fade so a box appearing
  or going round the camera never pops the fog (`LayeredInsideTest`). `depthInside` (the low level only) is kept for
  mods built before it.
- **How a new build takes over on screen** (`LayeredFade`, since 1.3.0): the ease and the timing both mods use, so a
  change of weather, a new sky or the first clouds in a world fade in rather than pop, and the shown build stays until
  the next is ready.
- **The settings both mods share** (`SharedCloudSettings`): which kind of cloud (on 26.4 the mods offer only vanilla's
  and the Layered clouds; the `volumetric` id stays for 26.3's mods), how many levels, the fair-weather
  settings and (since 1.4.0) the detail; the mod with the highest priority draws the clouds and keeps the settings, and the other mod's screen shows
  and changes them.

## Using it from a mod

Each mod nests the library's jar (Fabric's jar-in-jar, Loom's `include`) and depends on it with a minimum version only,
`"layered_clouds": ">=1.0.0"` (or the oldest version with every call it makes: `>=1.1.0` for the fair-weather settings,
`>=1.3.0` for clear patches and `LayeredFade`, `>=1.4.0` for the rounded shapes, the detail and `LayeredInside`,
`>=1.5.0` for `LayeredWeather.withWind` and the build request's camera height, `>=1.7.0` for
`LayeredBuild.cloudBaseAround` and `ChunkVoxels.lowest`).
With both mods installed, Fabric Loader keeps one copy, the newest. Within 1.x the API only gains: `ApiOneZeroTest` makes
every 1.0.0 call and must keep compiling and passing unchanged, so an older mod runs on a newer library, and draws the
same fair-weather sky on it (storms take the newer library's shapes). A holder from a 1.0.0 mod has no fair-weather settings (`fairClouds()` is null), and a screen leaves
their rows out; one from a mod built before 1.3.0 has 1.1.0's meaning and keeps no clear patches
(`keepsClearPatches()` is false), and a screen leaves that row out; one from a mod built before 1.4.0 keeps no detail
(`keepsDetail()` is false), and a screen leaves that row out too. A change that breaks it would be 2.0 under a new mod
id.

The two mods build it as a Gradle composite build (`includeBuild`), so nothing has to be published to build them:
in each mod's public repository it is the `layered-clouds` folder, copied in from this library when the mod is
exported; in a development checkout it is this repository beside the mod's.

## Building

```
JAVA_HOME=<a Java 25 JDK> ./gradlew build
```

The jar is written to `build/libs/`. `-Playeredclouds.preview=<folder>` draws pictures of the field from the tests;
`-Playeredclouds.probe=true` prints the cost probe's readings.

## Licence

MIT, see [LICENSE](LICENSE). Credits are in [CREDITS.md](CREDITS.md).
