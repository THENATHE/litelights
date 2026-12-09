# Layered Clouds

The pure-Java side of the Layered clouds, shared by two Fabric mods for Minecraft 26.3 by THENATHE: **LiteLights**
draws them with its own light, fog and shadows, and **Almanac** draws them on its own when LiteLights isn't installed.
A library: it draws nothing itself and has no game classes, so its tests need no game.

What it holds:

- **The sky as levels of boxes** in vanilla's Fancy style: up to four levels, each a grid of its own box size, with flat
  clouds on every level and clumps and tall stepped clouds that reach up through the levels as one connected body
  (`LayeredField`, `LayeredBodies`, `LayeredLevels`).
- **Storm domes** (since 1.2.0): over a storm, a few broad, rounded, lumpy masses rising out of the deck as one shape,
  wider than tall; a thunderstorm's clearly larger and taller. Before 1.2.0 a storm raised narrow stepped towers, for
  every caller; since 1.3.0 a thunderstorm's domes stand about half as tall as its towers did.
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
- **The settings both mods share** (`SharedCloudSettings`): which kind of cloud, how many levels, the fair-weather
  settings and (since 1.4.0) the detail; the mod with the highest priority draws the clouds and keeps the settings, and the other mod's screen shows
  and changes them.

## Using it from a mod

Each mod nests the library's jar (Fabric's jar-in-jar, Loom's `include`) and depends on it with a minimum version only,
`"layered_clouds": ">=1.0.0"` (or the oldest version with every call it makes: `>=1.1.0` for the fair-weather settings,
`>=1.3.0` for clear patches and `LayeredFade`, `>=1.4.0` for the rounded shapes, the detail and `LayeredInside`).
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
