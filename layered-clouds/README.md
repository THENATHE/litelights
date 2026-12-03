# Layered Clouds

The pure-Java side of the Layered clouds, shared by two Fabric mods for Minecraft 26.3 by THENATHE: **LiteLights**
draws them with its own light, fog and shadows, and **Almanac** draws them on its own when LiteLights isn't installed.
A library: it draws nothing itself and has no game classes, so its tests need no game.

What it holds:

- **The sky as levels of boxes** in vanilla's Fancy style: up to four levels, each a grid of its own box size, with flat
  clouds on every level and clumps and tall stepped clouds that reach up through the levels as one connected body
  (`LayeredField`, `LayeredBodies`, `LayeredLevels`).
- **Storm decks** where the weather says: the caller hands in the weather of a tick as a `LayeredWeather`, an overcast
  over the whole sky and each storm's area (an ellipse, or the union of a few lobes), in cloud space.
- **The chunks round the camera, their faces and the builds** (`LayeredChunks`, `LayeredMesher`, `LayeredBuilder`):
  each face two 32-bit words, laid out as `LayeredFaces` documents, for a vertex shader to expand into a quad.
- **The fair-weather clouds' settings** (`FairClouds`, since 1.1.0): their density, shared between the levels or not,
  the largest clouds' size, how much sizes vary, and how much of the low level is tall clouds. The density holds the
  cover whatever the sizes (larger clouds are fewer); storms keep their own clouds. A request made the 1.0.0 way draws
  1.0.0's sky exactly (`OneZeroSkyTest`).
- **The settings both mods share** (`SharedCloudSettings`): which kind of cloud, how many levels and the fair-weather
  settings; the mod with the highest priority draws the clouds and keeps the settings, and the other mod's screen shows
  and changes them.

## Using it from a mod

Each mod nests the library's jar (Fabric's jar-in-jar, Loom's `include`) and depends on it with a minimum version only,
`"layered_clouds": ">=1.0.0"` (or the oldest version with every call it makes, `>=1.1.0` for the fair-weather settings).
With both mods installed, Fabric Loader keeps one copy, the newest. Within 1.x the API only gains: `ApiOneZeroTest` makes
every 1.0.0 call and must keep compiling and passing unchanged, so an older mod runs on a newer library, and draws the
same sky on it. A holder from a 1.0.0 mod has no fair-weather settings (`fairClouds()` is null), and a screen leaves
their rows out. A change that breaks it would be 2.0 under a new mod id.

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
