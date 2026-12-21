# Changelog

## 1.3.8+26.4

The owner's notes on 1.3.7: a puddle cut off square a block before a step down, and shadows missing or misplaced beside Joinery.

### Weather
- **Puddles curve away from a drop.** A puddle held no water on a whole block beside lower ground, so it stopped in straight lines and square corners a block back from every step, with soft edges everywhere else. The ground now counts as rising toward the drop over that block, so the puddle's own outline draws back from the edge, and its deepest parts reach about half a block nearer than before. Level ground and the floors of hollows are unchanged.
- **Not tested:** without Sodium (the same shader code); slabs and paths at an edge.

### Shadows
- **Joinery's shared block spaces cast the shadows of what is drawn** (Joinery 0.2.0 or later, optional). Joinery puts several small blocks in one block space, but the world stores only one of them, and the shadows were built from the world's blocks alone: the others (a lantern on a slab, the upper of two half slabs, the second to fourth lantern in one space) cast no shadow, and a block Joinery moved within its space cast from the middle of the space, so four fence posts in the corners of one space cast one post's shadow from the empty middle. The shadows now take every block of such a space from Joinery, where Joinery draws it.
- **Adding or mining a block in a shared space changes the shadows at once.** Before, only a change of the block the world stores was noticed.
- The same shadows after leaving the area and coming back, and after reopening the world.
- Without Joinery nothing changes: the same shadows, no extra work, nothing new in the log. LiteLights doesn't need, include or ask for Joinery, and takes any Joinery from 0.2.0 on. Beside an older one, shadows are as without it; should a call into Joinery ever fail, LiteLights says so once in the log and carries on as without it.
- Looked at with Joinery 0.3.0 in a game, with Sodium and without. Lanterns light up their own shadows, as they always have, so theirs show little except in the shadow debug view.
- **Known limits:** far terrain shows only the block the world stores in a shared space, in its normal place. A carpet under a bed casts no shadow (the bed hides it).

## 1.3.7+26.4

The owner's notes on 1.3.6, three older plans (one kind of mist, far snow at its real height, a general pass for faults), and faster seed generation.

### Far snow
- **Far snow has its height.** On the nearest far land (the two finest levels, about the first kilometre at Medium) snow lies as deep as it was when the land was seen, an eighth of a block a layer, so the land no longer drops by the snow's depth where the game's own chunks hand over to far land. Vanilla's one layer and deeper snow (two to seven layers) both meet the near snow at its height.
- **No snow counted twice.** With Almanac's Snow on far terrain the season's snow takes the place of the snow seen, never adds to it; deep snow seen at full detail was drawn as a box and raised again by the season's snow (up to a block too high), and from the second level a voxel of snow four or more layers deep stood a whole block over its ground. Where far snow doesn't know the place, the snow seen stays.
- **No gaps where the snow's depth changes:** where a deeper top meets a shallower one, bare ground or ice, its side is drawn down behind it, so neither the snow seen nor far snow rising opens a crack.
- **Stairs, slabs and walls among far snow** take a layer of snow on their tops, as the near fake snow gives them, without Almanac too.
- Nothing stored is changed: far land seen before shows its snow at height at once, as it already holds each block's layers.
- Looked at with Almanac 1.3.0 in a game: distant stairs, slabs and walls keep their snow, and the land meets at one height.
- **Not tested:** seed-generated land in a game, and the snow rising and thawing over time.

### Mist
- **One kind of mist.** The 3D puffs and the Classic billboards are gone, and Mist style with them: all mist is drawn as the Mist field. Mist distance and Mist layers stay, on the Fog page with Mist banks since the general pass. A saved 3D puffs or Classic now gets the Mist field; every other setting is kept.
- **A switch for each mist, on the page of what it belongs to.** Mist banks stay on the Fog page and Mist in rain and snow on the Weather page. New: **Sand drifts** (Weather page, split from Drifting sand, which keeps the grains), **Mist** in the End (Dimensions page, split from Motes) and **Ash haze** in basalt deltas (Dimensions page, in a new The Nether section, split from Dust specks). Each starts from the row it was split from; Ash haze is on unless Below ground was Off.
- **Renamed storm rows.** Each storm's Cloud particles row is now **Mist** (rain, thunderstorm, snow, blizzard) or **Sandstorm dust** (sandstorm, haboob). Saved values carry over.
- **The Mist field no longer follows the Particles amount.** It draws no particles, so Sparse or Off particles leave it at full strength. Nothing changes at the default amount (Full).
- **Rain thickens the haze whatever Mist in rain and snow is.** That part of the rain belongs to the haze on the Fog page; Mist in rain and snow keeps the rain's mist and its share of the mist banks.
- Settings saved by 1.3.6 are upgraded and backed up first (`litelights.json.schema6.bak`).

### Far terrain
- **Progress on screen** (new, Far Terrain page above Doing now; also on Sodium's pages; on by default): while far terrain is working (predicting or refining from the seed, reading the world's saved land, or building far land's shapes), a display on the screen shows what it is doing and how far along it is, and goes three seconds after the work is done.
- **Progress style:** Boss bar (the default: one line over a bar in the look of the game's boss bars, drawn by LiteLights alone, so the server's boss bars are untouched; it goes under any real ones), Verbose (the same as Doing now: the stages, counts, speed and time left, on a small panel) or Compact (one short line with a small bar).
- **Progress position:** Auto (the top centre for the boss bar, where the game's own boss bars are, and the top left for Verbose and Compact), Top left, Top centre, Top right (under the effect icons), Middle left or Middle right.
- Work has to go on for a second and a half before the display shows, and a pause under a second doesn't end it, so a few tiles built again as you walk never flash it on and off. Its bar never goes back: when more land is wanted as you travel, it waits until the work catches up.
- Hidden with the HUD (F1) and while the full debug screen (F3) is open. Debug lines pinned to show always, such as the frame rate, keep it showing; it goes under them wherever it would cover them.
- Settings saved by 1.3.6 load unchanged, with the new rows at their defaults.

### Visual snow
- **Walls under fences: still not reproduced.** With LambdaBetterGrass 2.10.0 and the owner's other mods, and with real snowfall high up in a spruce forest, 1.3.6 already snows the wall's top round every fence, so LambdaBetterGrass is not the cause. A block's foot is now read only within its own outline, as a guard against a mod or resource pack adding parts to a fence's model. Still to try: the owner's resource packs and configs.
- **No dark hairline along snowy edges.** The thin dark line that crawled along every snow edge (fence rails, trapdoors, walls) was a gap between the snow's side and the drips under it; the drips now start a little higher and overlap it. The speckled white on wood under a roof is Snow under overhangs, by design.
- **No snow overlay on inner sides.** Snow over edges no longer runs down a face where a block beside the snow, at the snow's own height, closes that edge (under a higher block jutting out beside it). Ordinary outer edges and steps keep it.
- **Chains are partial blocks like iron bars.** Upright, lying east-west or north-south, iron and copper: a chain keeps the snow off only its own narrow footprint, takes snow at its base, and a block under it shows a ring round it.
- **A block over a bottom slab hangs over it.** A fence, chain or sign on a bottom slab left the slab bare; the slab now keeps its snow round the post.
- **Signs by their real shape.** A standing sign's board takes snow at all sixteen turns (only the four square ones did), lying on the board itself; hanging and wall signs alike. Wall and hanging signs low enough stand in the snow.
- **Snow under hung things.** The ground under a hanging sign, a fence beam, a chain or bars hung over open air (up to four blocks) is snowed round what hangs over it, as the game lays no snow below them. Standing and wall signs no longer count as stopping the snow, as the game's own weather lets it fall past them.
- **Snow on rails.** Snow lies round and between the rails with the metal and sleepers showing, on plain, powered, detector and activator rails, straight, curved and sloped. It rises level with the snow round the rail, so in deeper snow the metal and sleepers lie at the bottom of cut-outs in it (in a single layer it is as thin as before), and tracks side by side rise with the snow beyond them. Under a sloped rail the snow fills the whole space down to the ground. It follows the rail texture's own clear pixels, so resource packs' rails work too.
- Settings are unchanged; nothing to carry over from 1.3.6.
- **Not tested:** Continuity and the owner's resource packs (not on 26.4 here; LambdaBetterGrass 2.10.0+26.4 was, above); the powered rail lit up; snow under hung things where the ground is in another chunk section than the hung block (it may lag a change there until the section is rebuilt); Almanac; timing.

### Seed generation
- **No work on rock that is never seen.** Predicting far land no longer runs the game's surface rules on rock no face of it can show: the walls of caves that don't reach the surface, the rock under the rows the noise was sampled in (deepslate and bedrock included) and the edges of tiles all the way down. The rules now run only beside air and water that daylight or the shade under an overhang reaches, as far terrain draws them. On the nearest tiles about a quarter as many rules run as before.
- **Refining no longer lays out structures that are never built:** mineshafts, buried treasure, trail ruins, trial chambers and ancient cities, whose pieces far terrain never placed.
- Every block far land can show is the same as before, land, water and sea floors alike; only the rock of a cave floor under water, which wasn't given its own material before, now is. The Nether and the End are unchanged. Stored far land is kept and not predicted again.
- **Faster.** On one thread the nearest tiles take 72 % of the time they did, the next 78 % and 83 %, a level-1 tile with its four children 80 %; the coarse levels are about as before (nearly all of their rock touches air). In a 4 km fill the whole far distance was done in 440 s instead of 581 s, and far land showed after 77 s instead of 106 s (one run each, a little noisy).

### General pass
A pass over 1.3.4 to 1.3.7 for faults, free savings, consistency and leftovers, with the settings tidied.
- **Shaped tops keep their white among far snow.** With Snow on far terrain, stairs, slabs and walls that held snow when the land was seen kept the snow's height where far snow doesn't know the place, but drew bare. They are white again, as without far snow.
- **Far land's fog from inside a glass tank.** Since 1.2.4 a small body of water round you counts as the open air for the fog, but far terrain still took you for being under water, so from inside a tank the near land faded out at the render distance in front of far land that carried on (and Sodium copied the shorter fog). The fog now reaches out to the far land's end, as outside.
- **A steadier progress display.** A fault in it can no longer reach the game's frame: it is logged once and the display stays off. The boss bar's fill can't run past its ends. The hook that places it under pinned F3 lines can no longer stop the game starting beside a mod that draws the debug screen its own way.
- **On OpenGL, where LiteLights switches itself off,** 1.3.6's height changes for flying high and the progress display's F3 hook now stay out of the way, as every other part does.
- **Free savings, the picture unchanged:** the water scan no longer reads the block under every water surface (it was for falling water's streaks, gone since 1.3.6), and seed generation's accuracy readings for the coarse levels no longer predict land just to compare it (they only fed the status, and they used up the samples the finest level's verdict needs). By reasoning, not measured.
- **Settings: rows that can do nothing leave the page.** The owner: "i would rather them disappear". On LiteLights' own screen a row whose main switch is off, or that is only for a choice not picked (or needs Particles on), is no longer shown greyed: it goes, and comes back the moment it can do something. The switch always stays, a heading left empty goes with its rows, and the switch you just pressed keeps the keyboard focus and its place. Saved values are untouched. Search still finds a hidden row and says what to turn on ("Needs Visual snow"; "Depends on Particles amount" for the dust rows with particles Off). Sodium's pages keep greying these rows: Sodium's options can hide a control but not a row.
- **Settings: names and descriptions.** The End's mist row is called Mist, like its neighbours (Motes, Sky glow); Particles' Density is called **Particles amount**; Mist distance names every mist it reaches; Particles amount's Off no longer says it takes the Nether's whole ambience (the ash haze isn't particles and stays); Visual snow says Snowy leaves and Snow on far terrain don't need it; Features (under Keep refining) no longer says structures and ravines aren't placed, as they have been since 1.2.0.
- **Settings: rows moved, on the owner's word.** **Mist distance** and **Mist layers** left Weather > Rain and snow for the Fog page's Mist section, after Mist banks and Mist wisp detail: they serve every rolling mist, not only rain's. **Snowy leaves** left Visual snow's "Leaves and grass" for a Leaves section of its own after the switch's rows, as it doesn't need the switch; the sub-heading left there is Grass. Sodium's pages follow. Saved values stay where they are.
- **Removed:** the eight Mac troubleshooting rows (hidden and read by nothing since 1.0.4) and a handful of unused code, among it the unused Coming soon state and folding a section by default, and the Dynamic clouds' cloud field, which nothing in the mod read since 1.3.0 (it lives on in the tests). A value an old file saved for the Mac rows is left there, unread. A choice whose own feature can't run is now tagged Unavailable (or Handled by the mod drawing it) instead of Coming soon.
- **Dust:** the two rows the owner asked for on 2026-12-07 (Above ground and Below ground, Off to Filthy, Clean and Dusty by default, by height from y 32 to y 64) came in 1.2.4 and are unchanged. Checked again in a game: 27 specks in the open at Clean against 344 in a lit room underground at Dusty, none with both Off.
- **The four water and glass notes of 2026-12-04 and 2026-12-07** (the slice missing from shore foam in an inside corner, foam darker over grass than over sand, dark streaks in a fish tank, effects lost looking out of a tank) were fixed in 1.2.4; the far land's part of the last is the fog fix above.
- Settings saved by 1.3.6 load unchanged (no new schema, nothing to migrate: moved and renamed rows keep their saved names). Stored far land is untouched.
- **Not tested:** OpenGL; the progress display's guard against a real fault (only by reading); the coarse accuracy readings' effect on the status figures.

## 1.3.6+26.4 (local)

The owner's notes on 1.3.4. A first part of this was handed over as a local build numbered 1.3.5, which was never published.

The owner's notes on 1.3.4's waterfalls: the streaky look of falling water, white foam on the steep water where a waterfall lands, and foam on a single block of water.

### Water
- **Falling water looks like vanilla's again.** Enhanced water no longer draws pale streaks and dark dashes down the sides of falling water; the sides keep LiteLights' ordinary water colour and light. Enhanced water still foams where falling water lands and throws up mist.
- **No foam on steep water.** Edge foam and the foam where falling water lands now show only on water no steeper than a gentle stream (up to about two and a half of flowing water's nine levels of drop a block). The slope round the foot of a waterfall on dry ground, water running over an edge and steeply stepping water get none; streams over flat ground and water a waterfall plunges into keep theirs.
- **Foam needs more than** (new, Water page under Edge foam; also on Sodium's pages; 0 to 16 blocks, 1 by default): only water with more than this many blocks of surface joined together gets edge foam or landing foam, so a lone block of water has none. Each block of surface counts once however deep; flowing and falling water count like still water. At 0 water of any size may foam.
- Settings saved by 1.3.4 load unchanged, with Foam needs more than at 1.

### Far terrain
- **Flying high, the land below you stays the game's own chunks (without Sodium).** Vanilla's renderer draws no chunk section more than the render distance above or below the camera, so from high up (150 blocks over the ground at render distance 8) the loaded land below and around you was left out and far land filled it. While far land is drawn that height limit is now lifted, so every loaded chunk within the render distance is drawn whatever the camera's height, and far land steps aside there as anywhere else. Checked at 150 blocks up on the plain stack: 148 chunks drawn by the game against none before, no gap at the edge.
- **With Sodium too, as long as Sodium's code is as expected.** Sodium has the same limit in three places of its own culling (the render distance in blocks above or below the camera, a sphere with Use Spherical Render Fog, and a floor one section more than the render distance under the camera). Three small mixins take them away while far land is drawn, so the land below is Sodium's own chunks within the render distance's circle, whichever fog shape is set; Sodium's settings are left as they are. They go in only if Sodium's classes are as they were written for (Sodium 0.9.4), check afterwards that they really took, and switch themselves off for the session on anything unexpected: the game starts and plays as normal, and far land fills the land Sodium leaves out under a high camera, as before. The log says once which it is ("Sodium's height limit is lifted ..." or "... stays as it is (why)"). Checked at 150 blocks up with Sodium 0.9.4: 148 chunks drawn by Sodium against none before, no gap at the edge; with the methods renamed for the test, the game played as before with far land below.
- **Far land comes in two to three times faster after joining a world.** Its meshes were handed to the background threads only when the tiles were chosen again, a few times a second, so the threads sat idle much of the time with a thousand tiles waiting. They are now topped up every frame. Rejoining a test world with 1,150 visited tiles plus predicted land at 2 km (render distance 8, two background threads, Sodium): half the far land in view was drawn 12.7 s after joining and all of it 14.8 s, and nothing was left to mesh at 15.8 s; on 1.3.4 a quarter of it was drawn after 30 s, with 1,690 meshes still waiting.
- **The pause before far land shows after joining or a teleport can end sooner.** Far land waits (up to 8 seconds) until the land round you is meshed at its own detail. It also waited for land hidden under the game's own chunks, which is meshed last, and the land round you was meshed behind distant land in view; now it waits only for land that shows, and that land is meshed first, after the coarse tiles' children it needs. On the test machine (two background threads, three other clients) the wait still ran its full 8 seconds; on a machine with more threads it should be shorter (not measured).
- **Not tested:** heights other than 150 blocks after the fix, render distances other than 8, Sodium versions other than 0.9.4 (the switch-off was tested by renaming Sodium's methods in the test client, and by unit tests on class layouts), the cost of Sodium culling and drawing down to the world's bottom, the cost of drawing the extra sections (they are at most the full height of the chunks within the render distance, as vanilla draws near the ground at render distance 12 and up), Sodium's spherical fog and fog occlusion settings one by one. The faster arrival on more than two background threads, without Sodium, on a large store such as the owner's, and its cost to the frame rate while land comes in (the threads are busier, the render thread does the same work).

### Visual snow
- **Snow on an open fence gate lies on its leaves.** It was drawn mirrored, on the side the leaves had swung away from, for every facing, in a wall or not. Shut gates were right and are unchanged.
- **No more spots left bare for good once the snow has covered the land (without Almanac).** The share of ground the visual snow follows was measured over every open spot, including spots by torches and lanterns where vanilla never lays snow and chunks beyond the server's simulation distance where no snow falls, so it never reached full and one block in 32 that takes the visual snow (slabs, stairs, fences and the like, scattered at random) stayed bare however long it snowed. Those spots are no longer counted, and a share within its last step now counts as full (with Almanac too).
- **Snow on more blocks:** any block that stops the snow without a full top now takes snow on it by its own shape: farmland (not while a crop grows on it), paths, chests, beds, cauldrons (empty ones), composters, lecterns, anvils, stonecutters, enchanting tables, daylight detectors, other mods' odd blocks. Blocks lit to 10 or more (lanterns, lit campfires and candles) and burning blocks stay bare.
- **Something thin hung over a top keeps off only what it covers.** A slab or stair under iron bars, a fence or a chain hung higher up was left bare; it is now snowed round what hangs over it. A roof, leaves or any block covering it whole still shelter it, and a block standing right on it still leaves it to the snow round that block's foot.
- **Walls under fences** were checked after a report of no snow on the wall's top: with vanilla walls and fences (a straight run, a corner, a lone post) the strips of wall top beside the fence (a sixteenth wide beside the post, two along the rails) are snowed in this build and in 1.3.4. Not found what differs in the reported case; see Not tested.
- **Not tested:** the walls-under-fences report with other mods (LambdaBetterGrass, Continuity) or resource packs, which the test machine doesn't have for 26.4; Almanac's shares near full; far terrain beyond sharing the share rule.

### Compatibility
- **Opal Shaders and Vectors are now declared incompatible**, as Iris is: the game won't start with either beside LiteLights and says why. Opal is a shader engine that switches Sodium off, and LiteLights has its own versions of the Vectors speed-ups it could use. Take both jars out of the mods folder before installing this build.

## 1.3.4+26.4 (local)

Everything since 1.3.2 (1.3.3 was a local build and was never published). The owner's notes after playing 1.3.2: far terrain switching itself off and on, a gap at the render distance's edge with some Sodium settings, Sodium's cloud options doing nothing beside Layered clouds, uneven seed generation, far land that seemed to be thrown away and made again, see-through patches in far cliffs and cave mouths, no snow on the steps of a stack of thin blocks, flat undersides and coarse steps on the largest clouds, and a slow change to the rain sky without Almanac. Also a round of small speed-ups.

### Far terrain
- **Far terrain no longer switches itself off and on.** When the video memory budget was full, letting go of the oldest meshes could fail (a mistake in how they were picked), and every such failure closed far terrain completely and opened it again a few seconds later. All of its land then had to be meshed again, which took minutes and looked like far land vanishing and coming back; it showed most behind the pause menu and when coming back to the game, as land kept building in the background. The meshes are now picked safely, and a single failure only skips a frame: far terrain is closed and opened again only after three failures in a row. Menus, the pause menu and the window being in the background never closed or skipped it, and still don't: far land is drawn behind every screen.
- **The log says when and why far land stops or starts being drawn** (`LiteLights: far terrain stopped drawing after ...` and `... drawn again after ...`, with the reason, the screen, whether the game is paused, whether the window has focus and the render distance), and why it is opened or closed for a world. At most 20 such lines a minute.
- **Stored far land is never thrown away or made again.** Far land is made once for each piece: from the real chunks when you visit them (which always replace the prediction), or from the seed and then refined; after that it is read from disk. Three things could lose stored land, which then had to be made again: closing far terrain cut its file work short (unsaved pieces were lost), predictions finished just as seed generation was switched off were dropped, and seed generation switched off and on could open its store while the old one was still writing to the same folder, losing pieces. All three are fixed: a store now opens only after the last one has closed, closing waits for work in hand, and finished pieces are always written.
- **Turning far terrain off keeps its land for a minute.** Turned back on within the minute, far land comes back at once as it was, without being meshed again. After the minute (or at once on leaving the world) everything is written to disk and let go, as before, and turning it on reads it back.
- **No gap at the render distance's edge with Sodium's Spherical render fog or fog occlusion.** Far land stepped aside wherever the render distance's circle reached, but with Sodium's spherical fog (Sodium Extra's Use Spherical Render Fog) Sodium leaves out low ground near the edge when the camera is high, and with fog occlusion it can stop short of the edge in a short fog; nothing filled what it left out. Far land now follows Sodium's own reach for both settings, read from Sodium's settings file within a second of a change. Nothing of Sodium's is changed or forced off.
- **No more see-through patches in far cliffs and cave mouths.** Where a cave, an overhang's shade or other open air under a cliff reached a tile's edge with rock across it, the tile beyond drew the rock's face only above the top of the hollow column, never beside the hollow, so the hollow showed the sky or land far behind through the cliff. A tile now looks at the open hollows in the columns across its edges, lit or in shade (worked out from the stored land of the tile beyond, not stored), and closes them with the rock's own faces, unlit where the hollow is in shade; closed caves, which the tile beyond walls off itself, get none. Testing found these holes at every level of detail from single blocks to 16-block voxels, in land predicted from the seed and in visited land, where the shade under trees at a tile's edge did the same. The closing faces add about 1 % to the finest levels' faces and almost nothing further out. Stored land is kept as it is: every tile gets the fix the first time it is meshed by this build, and visited tiles beside a cave that changes are meshed again.
- **Seed generation was filling evenly; what looked uneven was the drawing.** Predicted land is stored evenly all round the camera: checked in eight directions in test worlds and in the owner's own world (the same reach and detail every way, no side missing, and not ocean). What showed unevenly was far land being meshed again after each of the failures above, and meshes being made for what is in view and nearest first (land out of view counts as four times as far), which is kept as it was. The queue now keeps predictions behind meshes by a rank of their own instead of a very large number added to their priority, which only just kept their order.

### Sodium
- **Sodium's Clouds and Cloud Distance are greyed out while LiteLights' Layered clouds are on**, with a tooltip saying that they do nothing then and that clouds are changed with Clouds on LiteLights' Sky page. They work as normal the moment Clouds is set to anything else, without a restart. Only the menu changes: Sodium's saved values are left as they are. With Reese's Sodium Options' Disabled Option Visibility set to Hidden the two rows are hidden instead of greyed out.

### Visual snow
- **Snow on each step of a stack of narrower blocks.** Where a block stands on a wider one (a wall on a block, a fence post on the wall, a lightning rod on the post, iron bars on the rod), the top of the lower block shows round the upper one, and snow now lies on that ring, as deep as the snow around it and only where nothing higher up hangs over it; the top of the stack is snowed as before. Blocks of the same size stacked show no snow between them, only on the top one: five fence posts in a column, whatever their woods. A block as wide as the one under it or wider adds nothing, and an arm of a joined fence or wall covers the part of the ledge it runs over. "Narrower" is measured from what is drawn, not from a list of blocks, so it holds for walls, fences, bars, panes, rods, candles and other mods' blocks; a lightning rod counts as narrower than a fence post because its stem is drawn half as wide. The ring is drawn like the snow layers already shown, never through the upper block, and weeps over the edges of a full block under it with Snow over edges on. Under the Snow on blocks row; nothing new to set.

### Clouds
- **Without Almanac, the Layered clouds follow the rain much faster.** When vanilla's rain starts, the clouds close in over a few seconds and are the rain sky by the time the rain is at full strength, about five seconds, instead of taking half a minute or more; thunderheads build about as quickly once thunder starts. When the rain stops the sky clears a little more slowly, over about ten to fifteen seconds. Each change still fades in smoothly. With Almanac installed the clouds follow its regional weather at exactly the pace they did before.
- **Layered Clouds 1.7.0: the largest clouds no longer have flat undersides.** A tall cloud's underside lies lowest under its thick middle and rises raggedly toward the rim, with broad, shallow hollows; medium bodies get a lighter version and small clumps none. Nothing opens through a cloud, flat clouds give way under a lifted underside and a rain deck rises to meet it.
- **The largest clouds are drawn in steps as small as the small clouds'.** Every cloud was already built from the same boxes (8 blocks across, 4 high), but the larger bodies' surfaces ran in broad flat treads (about 28 columns wide) with tall walls at the rim (about 4.6 boxes), which made them look coarser. Their crowns now billow a box or two at a time (treads about 7 columns wide, rim steps about 3.3 boxes). The number, places, footprints and heights of the clouds are as in 1.6.0. The clouds have about 8 % more faces in clear and stormy skies and under 1 % more in overcast; memory and the share of sky covered are unchanged.

### Rendering
The speed-ups below change nothing you see or hear except the particle reserve, which changes which far particles give way when a kind of particle is at its limit.
- **Fewer texture reads with RGSS filtering.** With the game's RGSS texture filtering on, LiteLights' terrain shaders (with Sodium, without it, and far water) blended extra texture reads into every pixel even where their weight was zero, which is all ground close enough that a pixel covers a texel or less. They now skip those reads there. The picture is the same: in-game shots taken with and without the skip differ by no more than shots taken twice the same way (at most 2 levels out of 255 on under 0.03 % of the pixels). Measured with Sodium at 1920 x 1080, render distance 12, over a minute of alternating frames: the world took 0.880 ms of graphics time a frame with the skip against 0.901 ms without it (about 2 % less).
- **Far water and lava keep moving with Sodium's Animate Only Visible Textures.** That setting animates only the textures Sodium's own visible chunks use, so far water stood still whenever no near water was on screen (checked: two shots of far sea a second apart were the same before, and differ across the water now). Far terrain now tells Sodium, through its public API, which animated textures the far land it draws uses. Without Sodium nothing changes.
- **Advanced far shadows march past empty air.** Far terrain now keeps the highest point of every chunk beside its height map, and Advanced far shadows skip the height reads where the ray passes well over a chunk's highest point, and stop once the ray is over the highest land of all. The shadows are the same bit for bit (checked on 80,000 rays in a unit test, and in-game shots from the ground are identical); the march reads about a quarter fewer heights. Measured with Sodium at 1920 x 1080 and render distance 12, Advanced far shadows took 0.018 ms less graphics time a frame (1.349 against 1.367 ms for the world, about 1 %).

### Particles
- **The last quarter of each particle limit goes to particles near you.** When a kind of particle (weather, fire, ambient and so on) is near its limit, particles more than 16 blocks across from the camera are turned away once only a quarter of its room is left, so far-off drops no longer crowd out the ones you see largest. Splashes and ripples are never dropped, as before, and the drifting haze is left out. At the limit in a storm, about 2.5 % more drops stayed near the camera and 8 % fewer far away. Not a speed-up: two timing runs at the limit showed no difference in frame time either way.

### Game speed-ups
A new group in General, **Game speed-ups**, with three switches, each on by default. Each gives exactly what vanilla would.
- **Remember ambient particles per biome.** Every tick the game checks over a thousand random blocks for floating particles such as ash and spores, asking each block's biome which ones it has. The answer is now worked out once per biome each tick, and only when nothing but the biome can change it. In testing 98 to 99.8 % of these questions were answered from memory: about 20,000 a second without Sodium and 2,300 a second with Sodium and Lithium in an ordinary overworld scene, 9,000 and 1,000 in a basalt delta. Timed in game, the random display tick took 142 microseconds instead of 162 (overworld) and 145 instead of 159 (basalt delta), a saving of about 0.3 to 0.4 ms of each second.
- **Skip sound updates while standing still.** Every frame the game hands the sound system the camera's place and facing; it is now skipped when neither has changed and the sound system already holds them. Standing still, all of them were skipped (36 to 500 a second, one a frame); turning, two thirds or more, since the camera moves once a tick.
- **Faster block entity drawing lookup.** Each kind of block entity (chests, signs and so on) now remembers how it is drawn until the next resource reload, instead of looking it up in a table every frame. In a large field of chests and signs every one of its 270,000 lookups a second came from memory, at 3.2 instead of 4.7 nanoseconds each: about 0.4 ms of each second.

### Credits
- **Two of these were adapted from Vectors 1.6.0 by xsoras (MIT, as it was when retrieved), and four take only its ideas**: the RGSS read skip and the still sound listener reuse adapted code; far textures under Sodium, the near particle reserve, ambient particles per biome and the block entity lookup take only the idea. Each is described in CREDITS.md, and Vectors' MIT notice is in LICENSE.

### Upgrading
- **Settings saved by 1.3.2 load exactly as saved** (schema 6 still, no backup made). The three new Game speed-ups switches load on. Far land and predicted land stored by 1.3.2 load as they are: the files didn't change, nothing is thrown away or predicted again, and the hole fix and the far shadows' highest points are worked out from the stored land as it loads.

### Known issues
1.3.2's stand, and:
- When the video memory budget is full, far land is still made for what is in view and nearest first, so the land behind you or farther out can show coarser for a while.
- A stored piece of visited far land that can't be read (a damaged file) is still started afresh from the chunks seen next, as in earlier versions.
- Rejoining a world still writes a few visited pieces again from the same chunks (11 to 18 in testing, as in 1.3.2); nothing is lost.
- Snow on ledges was checked on one built scene at two layers with Sodium (pictures, unit tests); **not tested** beside LambdaBetterGrass, on other mods' blocks, with the vanilla renderer, or for its meshing cost (no timing; it adds a few sums per thin block standing on another, and drawing only where a ring shows).
- Two see-through spots were still counted in visited far land at the finest level after the hole fix (out of 5.4 million lines of sight), and where a finer piece of far land meets a coarser one a thin hollow may still show a sliver (not checked).
- From close under, a large cloud's underside can still look flat over its thick middle.
- The clouds' own boxes are no finer than before: a finer grid would take about four times the columns and memory.
- Skipping the particle extraction when there are no particles (looked at for this version) wasn't built: vanilla 26.4 already skips every empty group.
- **Not tested:** the game window in the background (the test harness keeps it active; nothing in far terrain reads it); far terrain closing a minute after it is switched off, in game (unit tests only); Sodium's fog occlusion in a short fog; Sodium Options API and Sodium Leaf Culling (no test stack had them); Improved Transparency on; the cost (no timing runs beyond the fill comparison, which was the same); any graphics card but an AMD one on Linux, and a real server.
- **Not tested, speed-ups:** the RGSS skip and far shadows from high up and over the sea, where shots differ by themselves from one to the next (the far shadows' sums are checked in a unit test); Improved Transparency on; a sound engine restart in game (unit tests only); any graphics card but an AMD one on Linux, and a real server.
- **Not tested, holes, clouds and rain pace:** the hole fix in the owner's own world and without Sodium, and its cost in time (counts only: about 1 % more faces at the finest levels, about 15 MB of memory typically and 70 MB at most); the first fill of far land was not timed with it. The rain pace with Almanac in game (a unit test pins it as unchanged).

## 1.3.2+26.4 (local)

### Under water
- **The land past the render distance no longer shows as a dark, mottled band.** Under water the game's own water fog hides far land, but three of LiteLights' passes laid after it still darkened it as if it were sunlit land: the Layered clouds' shadows (up to about four tenths darker, in the clouds' patches), far shadows and far ambient occlusion (the pits). Only LiteLights' own fog was taken back out first, and under water that fog is off. The fogged band came out darker than the water's sky behind it, and every gap in the far land's mesh (deep floors it leaves out, cave mouths) showed as a bright hole in it. The three now leave vanilla's fog alone, so fully fogged far land matches the sky around it and the gaps no longer show. The same holds with the Fog look set to Vanilla.
- **Clouds seen from under water are dimmed and take the water's colour**, and fade with the water's fog over the line of sight up to the surface; past the render distance's edge, where the near water's surface ends, they fade out with it, so no bright cloud shows beyond the surface's edge any more. Clouds seen from the air are unchanged.

### Clouds
- **Layered Clouds 1.6.0: larger clouds and fewer tiny ones.** In fair weather the Layered clouds are fewer and broader: tiny clouds are about a third as common, medium and large ones make up more of the sky, and the scattered specks at cloud edges are gone. Medium and large clouds are more often several steps thick while staying much wider than tall; the tall storm bodies are unchanged. A cloud on one level makes clouds on the level below it slightly less likely, so the levels stack less. How much of the sky is covered is the same as before in every weather. Skies in existing worlds will look different after the update.

### Docs
- The fill time for the land past Distance in seed generation (1.2.4's known issues) said about 22 minutes at Medium, 4 km and 64k; measured on 1.3.0+26.4 it is about 4.3 minutes (260 s for about 3,170 tiles).

### Upgrading
- **Settings saved by 1.3.1 load exactly as saved** (schema 6 still, no backup made); nothing was added or renamed. Far land stored by 1.3.1 loads as it is.

### Known issues
1.3.1's stand, and:
- The cloud shadows can't tell far land drawn with Fade into the fog off from near land, so under water with that setting off they also leave out the far land's render-distance share, which the water's own fog hides there anyway.
- **Not tested:** the cost (no timing runs; nothing new is drawn and no pass was added: the cloud shadows' pass, the far terrain pass and the clouds now read vanilla's fog values, and the clouds work out a few more sums per pixel); with Improved Transparency on; without Sodium in a picture; under water at night or in rain; and, as before, any graphics card but an AMD one on Linux and a real server.

## 1.3.1+26.4 (local)

### Far terrain
- **Water and ice no longer change colour where the near terrain meets far terrain.** Far water was blended over whatever lay behind it, which past the floors far terrain meshes is the sky or land far beyond, so a band of it came out paler than the near water at the render distance's edge (about 8 levels in blue at sea). It now shows the colour the near water would over the floor it stands in for, with the near water's own see-through (Improved Transparency's too). Far ice in the ring the near terrain already covers drew pale ice under the near ice, which stood out lighter; it now draws the water under the ice. Both showed with far terrain on, so at the new defaults too, with or without Sodium.

### New defaults
- **Visual snow is on, Shore run-up is 2 blocks, Shore water is Foam in, water out, far terrain is on and clouds are Layered** for new installs. Layered clouds and far terrain keep their Experimental tags.
- **Grass on all sides** (far terrain) **is on when LambdaBetterGrass is installed** and off without it. Until you pick a value yourself it follows LambdaBetterGrass being added or removed; once you pick one, it stays, either way. The settings file notes such a value under `installed_mod_defaults`.
- **The creator's recommended** (the first-time setup's last answer, also under General > Run first-time setup again) now also turns visual snow and far terrain on, beside the quality settings it already put back, Layered clouds among them.

### First-time setup
- **A second question: how should edges be smoothed?** After the computer's power, the setup asks for anti-aliasing: Off, FXAA, TAA, FSR 1 or FSR 3 (recommended). For FSR it asks the render scale too: 50 % (Performance), 59 % (Balanced), 67 % (Quality, the default) or, for FSR 3, 100 % (Anti-aliasing only: FSR 3 smoothing the edges at full size). FSR 1 has no 100 %, as at full size it only sharpens. The answer sets the Anti-aliasing and Upscaling rows on the General page: FXAA or TAA with Upscaling off; FSR 1 with TAA under it; FSR 3 leaves the Anti-aliasing row as it was, since FXAA and TAA stand aside under FSR 3.
- Players who already have a settings file aren't asked; General > Run first-time setup again leads through both questions. Escape on either changes nothing more. With LiteLights switched off on OpenGL the second question is skipped.

### Upgrading
- **Settings saved by 1.3.0 load exactly as saved** (schema 6 still, no backup made): LiteLights saves every setting, so a 1.3.0 file already holds all six and keeps them: visual snow, Shore run-up, Shore water, far terrain, Grass on all sides and Clouds stay as you had them (at 1.3.0's defaults: visual snow off, 1 block, Water, far terrain off, Grass on all sides off, Fancy clouds). A value a 1.3.0 file saved counts as your choice, so Grass on all sides doesn't start following LambdaBetterGrass on its own.
- **To get the new defaults:** General > Run first-time setup again, then the creator's recommended, turns visual snow and far terrain on and sets Layered clouds (and puts the other quality settings back to their defaults, as it always has). Shore run-up, Shore water and Grass on all sides are looks the setup leaves alone: set them on the Water and Far Terrain pages. Each row's reset button also gives its new default.
- Far land stored by 1.3.0 loads as it is.

### Known issues
1.3.0's stand, and:
- The anti-aliasing question always starts at FSR 3, 67 %, also when run again over other choices.
- Far water with Far terrain's water look set to Plain still blends the old way; a faint step (about 3 levels) can stay there.
- With the Fog look set to Vanilla, far water shows its own colour without the near water's blend, so a faint difference can remain at the edge.
- **Not tested:** Grass on all sides with LambdaBetterGrass installed, in game (no 26.4 test stack could load it; unit tests cover the rule); the anti-aliasing question with LiteLights switched off on OpenGL (it is skipped there by the same check as the rest of the setup); the edge with Improved Transparency on, in a picture; the cost of the far water change (no timing runs); and, as for 1.3.0, any graphics card but an AMD one on Linux and a real server.

## 1.3.0+26.4 (local)

### Minecraft 26.4
- **LiteLights 1.3.0 is for Minecraft 26.4** (Fabric Loader 0.20.1, Fabric API 0.169.2+26.4, Java 25; Sodium 0.9.4+mc26.4 if you use Sodium). It doesn't start on 26.3: 1.2.4+26.3 is the last version for 26.3, and that line is frozen.
- **Vulkan only:** on 26.4 LiteLights draws with Vulkan and switches itself off on OpenGL (see below).
- **Dynamic clouds are gone** (the owner's decision). Layered clouds and the vanilla-style Flat and Fancy clouds stay, and a saved Dynamic becomes Layered. The Cloud quality row went with them.
- **Overlays sleep until Continuity has a 26.4 build.** The overlays module is still in the jar but never starts, so no overlay textures are made; nothing stands in for it.

### Vulkan only
- **On 26.4 LiteLights draws with Vulkan only.** When the game runs on OpenGL, LiteLights switches itself off for that session as the game starts: the game looks exactly as it does without LiteLights, alone or with Sodium, and nothing of LiteLights runs. A toast on the title screen and one line in the log say so once. To turn LiteLights on, set Video Settings > Graphics API to Prefer Vulkan and restart.
- **Your settings are kept while it is off.** LiteLights never writes its settings file on OpenGL, so every setting is back on the next start on Vulkan, and far terrain doesn't start, so no far land is stored.
- **LiteLights' settings explain why** on OpenGL: its settings screen (key, Mod Menu or Sodium's button) and its one page in Sodium's Video Settings open a short explanation of how to switch to Vulkan instead of the rows.
- **Water in Sodium's translucent pass under Improved Transparency gets the clouds' shade** like everything else; it was left out to fit OpenGL's limit of 12 textures a draw.
- Gone with OpenGL: the Mac safety net that offered vanilla terrain shading after a launch froze in a terrain draw, and the wait after shadow redraws on OpenGL drivers without persistent mapping.

### Seed generation
- **Seed generation works on 26.4.** It follows 26.4's terrain step (noise, caves and the material rules in one pass, every solid block given its material by the rules, per-block biomes), and was checked block for block against the game's own chunks, eroded badlands and frozen oceans included. Predictions made by 1.2.4 are made again once, as the predictions folder is named for the sampler's version; the land you visited is kept as it is.
- **A predicted column's biome is the one a 26.4 chunk keeps at its top block** (the zoomed biome features and tints use) instead of the noise biome of its quart.
- **Faster:** the coarse levels (voxels of 8 blocks and up) find each column's ground round the generator's own estimate of it instead of sampling the whole height, and the near levels sample only a band of rows round the ground. Rough unit-test readings, single runs on this machine: level 0 86 to 63 ms a tile, level 1 166 to 147, level 2 221 to 111, level 3 190 to 98, level 4 253 to 133, levels 5 to 7 about a fifth less. Seed generation also no longer samples a 26.4 noise chunk twice.
- **A start-up check in single player:** a dozen columns are predicted and compared with the world's own generator before anything is predicted; when a mod changes the land in the generator's own code they differ, and seed generation stands down for that dimension (Off here, with the reason) instead of drawing land that isn't the world's.
- **Features in single player are shown the world's own level, guarded.** Feature code that asks predicted land for the server (Streams Reflowing's did on 1.2.4) now gets the integrated server's level; while features are placed, the real world refuses them its chunks, blocks, new entities and new saved data, and the log names any feature refused and what it asked for. On a server nothing changes. Not yet seen beside Streams Reflowing.
- **Structures are placed one at a time** across the workers, as the game's structure code isn't safe side by side; with C2ME loaded the game's own stay parallel. Mods' structures and feature code always take turns.

### Far terrain
- **Fade into the fog** (new, on by default): far land fades into the fog and the sky at its far edge, as near land does at the render distance. Off, it ends crisp against the sky; the haze and mist still lie over it. Costs nothing either way.
- **Far ambient occlusion** (new, on by default): valleys, the feet of cliffs and the edges of forests far away are shaded a little by the land round them, as the near land is by smooth lighting, so far hills read with depth rather than flat. Only on far land, faded in at the render distance; worked out at half resolution with the far shadows, and runs with Far shadows off too. Off, far land is lit evenly as before.
- **Beacon beams far away.** The beams of lit beacons now go on past the render distance, out to the far land's edge, in their colours, as wide on screen as the game draws its own and hazed by the same air; hills in front hide them. Far terrain notes lit beacons as it stores the land round them and keeps them in a small file beside the store, so they show again the next time the world opens. A beacon lit, put out or recoloured while its land is far away shows as it was when you last had it loaded.
- **The shade under a wide overhang is no longer a dark block.** 1.2.4 closed every stretch of dark air beside sky-lit air with a wall, so the shade under a floating platform or a broad arch drew as a solid dark block from afar. Dark air within 16 blocks of sky-lit air now counts as shade: its ground and ceiling are drawn as they are, unlit, and you see the light on the far side through it. Dark air straight under a cover 4 blocks thick or less (a platform, a roof, a canopy) is shade however wide it is. Shade under anything up to about 60 blocks across has no wall at all; a cave mouth shows its first 16 dark blocks before its wall. The 1.2.4 rule that keeps walls out of the sky over land stored without light stands.
- **Deep far water is capped where its light runs out,** so lit caves under a deep sea floor, and whatever lies beyond the missing floor, can no longer show through it: one level face of the sea floor's commonest block, in a deep floor's dim light, about 15 blocks under open water (8 at least). Water with nothing solid under it gets no cap. It merges into a few large quads per piece of far land.
- **No coarse boxes by the camera after a teleport.** For a moment after a jump, far land stood in with its coarse tiles for the land round you that wasn't meshed yet, which could show as large patches of rock or lava a few blocks off. Far land is now held back after a teleport, on joining a world and on entering a dimension, as Wait for detail holds it, until the land out to 256 blocks past the render distance is at its own detail (at most 8 seconds), then fades in; meanwhile the fog is the game's own.
- **No level swapping back and forth on a boundary.** A piece of far land that has split into finer pieces joins again only a tenth further off than where it split, so standing or walking about where land changes its detail no longer fades the same tiles back and forth.
- **Coarse far land is no longer left out of date by quitting.** The coarse pieces waiting to be made again after a change (two seconds after it, or behind a backlog) were kept in memory only, so quitting or a crash before then left them showing the old land until something under them changed again. They are now kept in a small file beside the store and made as soon as the world opens again.
- **A bound on chunks waiting to be stored.** While 256 copies of loaded chunks wait for far terrain's store (fast flight, a slow disk), no new ones are made; they stay due and are copied once it catches up, and a chunk leaving is always copied. Each copy holds a chunk's blocks and light, so the queue no longer grows without end.

### Terrain without Sodium
- **LiteLights shades terrain again without Sodium.** On 26.4 vanilla's chunks read their corners from a buffer instead of vertex attributes, so LiteLights' terrain shader failed and the game drew vanilla's instead: no sun shadows, sway, LiteLights fog, water shading or puddles on terrain for players without Sodium. The shader now reads the same buffer and everything is back, with vanilla's new water mask (no water inside boats) and, with Improved Fog, land fading into the sky at the far edge as vanilla's does where vanilla's fog applies (Fog look Vanilla, under water).
- **Sway no longer needs draw parameters** without Sodium: each vertex's corner now comes from the quad's own texture coordinates, which also keeps crops with mirrored faces swaying evenly.

### Fog and sky
- **With Improved Fog, land fades into the sky behind it** at the edge of the render distance, sun, stars and all, as vanilla's own terrain does on 26.4, on Sodium terrain, vanilla's terrain and far terrain alike. LiteLights' haze, mist and storm fog are unchanged. Without Improved Fog the edge fades to the sky's horizon colour as before, and below the horizon to the fog colour vanilla closes the sky with, so land seen from high up no longer ends in a paler line.
- **The sky closes where vanilla's does:** LiteLights' sky now follows vanilla's sky occluder under water (40 down to 20 degrees above the horizon) and below the world's floor (15 down to 10), not only in the open.
- **Vanilla's fog is back on Sodium terrain.** Under water and with Fog look Vanilla, land drawn through Sodium had no fog on 26.4: clear water all the way out and a crisp edge at the render distance. It now fogs and fades into the sky as vanilla's terrain does, and far terrain with Fog look Vanilla too.
- **The aurora and rainbows close with the sky:** under water, below the world's floor and just below the horizon they now fade out where vanilla's sky occluder closes the sky, instead of showing over it.
- **Newly loaded land fades in again with Sodium.** On 26.4 Sodium's own fog is no longer compiled into its terrain shader, and LiteLights' copy worked out Sodium's fade-in only together with it, so new sections appeared all at once. They fade in as before.

### Clouds
- **Layered Clouds 1.5.0:** the Layered clouds' storms lean and spread their anvils the way the clouds drift, and far fair-weather clouds thin toward the horizon when seen from below.
- The Dynamic clouds' credit went with them: the Clouds row no longer shows Simple Clouds' heart, and the mod's description no longer names it. CREDITS.md and the Credits page keep it as the idea behind earlier versions' Dynamic clouds.

### Shadows
- **Creatures cast sun shadows again.** After the first moment with nothing near to cast (no mob, item frame or held item in reach), the mob shadow map skipped the game's entity draws for the rest of the session, so mobs, the player's body and dropped items cast no shadow and vanilla's round shadow was hidden as well. Also in 1.2.x on 26.3. Each frame's entity draws are now gathered afresh.

### Working with other mods
- **Falling leaves are safe when particles tick on other threads** (AsyncParticles, Particle Core's parallel ticking). The leaves shared one scratch answer, one random and plain counters, so two leaf ticks at once could steer each other's leaves or spend the tick's extra leaves twice. Each leaf now gets its own answer, the tick's wind is published whole, the extra leaves are counted atomically, and a failure in LiteLights' leaf tick is logged once and turns only LiteLights' extra leaves off, never AsyncParticles' threaded animation tick.
- **Jump splashes and wakes for mobs out of view, beside EntityCulling.** Whether a player or mob is in water is now read from the water at its feet instead of from the mob's own in-water flag, which EntityCulling's tick culling leaves stale for mobs out of view while they still move. Before, such a mob could fall into water without a splash, and throw a late one when it came back into view.
- **Water particles follow the game's Particles setting** (Video Settings), on top of LiteLights' Particle amount: All as before, Decreased two thirds of the splash droplets, waterfall churn and bow spray, Minimal one in fifteen. A jump splash's ring, ripples and plume are always made, and no splash is ever held back because many particles are alive: the setting decides how many are made, never a limit.
- **Splash rings no longer vanish at the edge of the screen with box culling** (Particle Core's Bounding Box mode): the rings, the Advanced splash's square ring and its plume now have boxes as large as they are drawn, instead of vanilla's 0.2-block default.
- **Fire's soot and ember veins make fewer particle groups.** They were handed to vanilla in two submit orders of their own, and vanilla draws each order's particles as a group in both the solid and the translucent phase, so a fire in view added four groups (two of them empty). AsyncParticles draws the particles it builds on the graphics card at the end of every particle group, so they could be drawn up to three times, blended ones visibly. The soot now goes with the other particles and the veins add one solid group; the soot is still laid first and the veins over it.
- **Works beside Almanac 1.3.0+26.4,** which nests the same Layered Clouds 1.5.0: the Layered clouds are shared as before.

### Upgrading
- Settings saved by 1.2.4 load with nothing lost (settings schema 6; the file is backed up first as `litelights.json.schema5.bak`): a saved Dynamic becomes Layered, Far ambient occlusion is a new row and starts on, and every other saved setting loads as it was. Cloud quality and the other settings no longer used stay in the file, unread, until the next save; so do the hidden Mac troubleshooting settings. A `litelights-terrain-stall.txt` an older version left in the config folder is no longer read or removed.
- Far land stored by 1.2.4 and earlier loads as it is: its files are unchanged and are read by the same code. The new `coarse-due.txt` beside them is written only when something is waiting, and `beacons.txt` only when a lit beacon has been seen; a store without them has nothing waiting and no beams. Seed generation's predictions are made again once (see Seed generation); the land you visited is kept.
- On OpenGL nothing is upgraded: LiteLights stays off and leaves the settings file and far land exactly as they are, ready for the first start on Vulkan. To keep playing on OpenGL, stay on 1.2.4+26.3 with Minecraft 26.3.

### Known issues
1.2.4's stand, except that caves no longer show through deep far water and shade under a wide overhang is no longer a dark block (both changed above, but see the first item below), and that Streams Reflowing now gets a guarded level (not yet seen beside it). And:
- Shade under an overhang still reads as a dark block where it runs across pieces of far land under a cover thicker than 4 blocks (a wide arch of rock): the shade isn't followed across a piece's edge.
- Some far land ends in a hard pale edge against the fog where the stored land stops: the outward side of the last piece, lit by the sun. Not changed yet.
- After a teleport on a busy machine far land can still show coarse land by the camera if its own land isn't ready within 8 seconds.
- Taiga villages are left out of predicted land's features: their template asks the real world for a chunk, which the guard refuses (the log names it). They were left out on 1.2.4 too.
- Seed generation's features still leave out structure templates on servers, jigsaw pieces built from templates' block lists, and the ground the game shapes under structures.
- One seed generation run read lower accuracy than the port run (85.9 % of columns within a block, against 94.5 %). It reads as a different, larger sample, not a regression, but that wasn't proven either way.
- The overlays do nothing until Continuity ships for 26.4.
- The costs of this version's changes, far ambient occlusion among them, were not measured in game (no timing runs this round).
- **Not tested:** any graphics card but an AMD one on Linux (RADV), so no Windows, Mac or NVIDIA; a real server; far land fading into the fog at the far distance itself (the test world's stored land ends about 500 blocks out); far shadows on 26.4; the aurora and rainbows fading under water in a picture; vanilla's water mask inside a boat and the Use vanilla terrain shading fallback (they compile); the timing of new sections fading in with Sodium; bloom over lava at render distance 4 (the run timed out); features beside Streams Reflowing; AsyncParticles, Particle Core and EntityCulling (none was on a test stack); LiteLights switched off on OpenGL beside Almanac.

## 1.2.4+26.3 (local)

The owner's notes after playing 1.2.3: far terrain's first fill in five stages and further out, refining that keeps its trees, closed cave mouths and Grass on all sides; shore foam and fish tanks fixed; dust specks in two rows, above and below ground; rounder Layered clouds with a Cloud detail row; and Flat and Fancy clouds that close in and darken over a storm.

### Far terrain
- **The first fill runs in five stages**, coarsest first and then nearest first within each: the land near you (to 256 blocks past the render distance), the coarsest pass alone out to Distance, far land shown, coarsest to finest out to Distance, then coarsest to finest further out. The Wait for detail hold is the first two, the same tiles as before, so it never waits longer than 1.2.3 (176 s against 187 s at Medium and 4 km on the test machine). With Keep refining on, refining starts once the land out to Distance is done, and the land further out comes after it.
- **First fill** (new, under Wait for detail; 32k, 64k, 128k or As far as it wants; 64k by default): how far out the first fill from the seed goes, in blocks each way from you. Up to 1.2.3 it stopped at Distance (16 km at most); far land is still drawn out to Distance, and the land past it is made afterwards, ahead of travel. As far as it wants is 262,144 blocks. At Medium and 4 km, 64k is about 3,000 more tiles and 20 MB on disk; at Ultra about 50,000 tiles and 300 MB. The land past Distance is made at about the speed of the rest, about a quarter of a second for each of its coarsest tiles.
- **Refining passes is now Refining distance:** the same three choices, named by how far full detail reaches for the Detail you chose (at Medium 512 blocks, 1 km or 2 km; full detail stops at 4 km). Saved settings load as they were: a saved 1, 2 or 3 is the first, second or third distance.
- **Refining no longer removes trees.** Where the game's own tree features could not be placed on predicted land, decorated tiles still dropped their stand-in trees, so refining took the trees away. A biome whose trees all failed now keeps its stand-ins on that tile, Doing now says how many features were left out, and the log names the method that asked for a server. With Streams Reflowing installed the page now says under the seed rows that Features doesn't work beside it yet and the stand-in trees are kept.
- **Doing now is drawn while seed generation fills or refines:** the stages side by side with a tick, a dot or nothing and a thin progress bar each, and the counts, speed, time left and why it is held back as small chips under them, in the settings screen's own colours. The same information as before, in less text.
- **The server notice remembers its answer per server.** Generate or No. Generate is never asked again on that server; No is remembered and asked once more, the first time that server's LiteLights gives the seed after it, and the second answer is final. Escape closes it for this visit only. 1.2.3's "Don't ask again" answers carry over as Generate.
- **The notice and the page list the server's world-generation mods and data packs** in one comma-separated list with their versions, those missing here in red and those at another version here in amber. New **Server's world generation** and **This server's answer** rows and an **Ask again** button on the Far Terrain page (on a server). The seed is still never shown or logged.
- **Cave mouths, arches and overhangs no longer show the sky through the hill.** Where a cave's dark air met the lit air of its mouth (or the shade under an arch or overhang), far terrain left the dark part's walls out, so from outside you looked through the opening and out the back of the hill. The dark part is now closed with a wall of the land's own rock, unlit, at every level of detail, so a cave mouth, a river cave under a roof or a ravine reads as a dark hole in solid land, across the edge between two pieces of far land too when only one side of it is lit.
- **Grass on all sides** (new, off by default): far grass, mycelium and podzol show their tops on their sides where a slope goes on down in the same block, so far hills match near land drawn by LambdaBetterGrass instead of showing a band of dirt sides. Off, far land is exactly as before. It adds no faces and costs nothing either way; turning it over redraws far land from what is stored, and nothing on disk changes.
- Clear predicted land could start the new prediction while the old one was still being deleted, losing some of the new prediction's files; it now waits for the deletion. Visited land was never affected.

### Water
- **Shore foam no longer has a slice missing round a corner of the beach.** Where the beach met a spit or jetty at its level (water in the inside corner), the swash stopped along a straight line from the corner, leaving a dry wedge of beach behind it; off the end of a spit it left dry arms running in from its corners. The swash now runs round such corners.
- **Shore foam is as bright over grass as over sand.** The swash's foam took its brightness from the block's colour, so over a grass block (and anything else tinted by its biome) it was darker than over the sand beside it, by day and by night.
- **From inside a small body of water, the world outside keeps its fog and effects.** In a fish tank, a pool or a pond (up to 1,728 blocks of water, 24 across), the world beyond the water is drawn as from the air, with LiteLights' haze, mist, rain and particles, and the water's own fog lies only over the stretch of the view inside the water. Before, the whole view took the underwater look, so everything outside lost its fog and effects (and the far sky could show a flat blue band). Lakes and the sea keep the underwater look.
- **No more dark streaks and patches on the side of a fish tank.** Falling water's white streaks (Enhanced water) were drawn on any side of water more than a block under its surface, so the deep side of a tank, a pool or any still water seen through glass showed dark dashes and patches, at night and in shade most. They are now drawn only where the water really falls.

### Dust
- **Dust specks are two rows, Above ground and Below ground** (Particles page, under Dust specks; also on Sodium's video settings pages), each Off, Spotless (a tenth), Clean (a quarter), Tidy (half), Dusty (as many as before) or Filthy (twice as many). Above ground is Clean by default and Below ground Dusty, so there is less dust out in the open than before and as much in caves. The amount goes by height: Below ground's wholly under y 32, easing to Above ground's at y 64 and above; and wherever the sky doesn't reach (sky light under 8: a cave, even one high in a mountain, or a room) it counts as below ground. A quarry or ravine open to the sky deep down counts as below ground by its depth. With both rows at Dusty the specks are exactly as before. The Nether's ash and embers follow Below ground.

### Clouds
- **Rounder Layered clouds.** The clumps, heaps and tall clouds now billow: domed tops, sides that bulge and draw in toward the top, a flat underside right out to the outline and small irregular steps instead of flat-topped stacked tiers. The flat clouds keep their thickness, with curved outlines and softer corners. Sizes, amounts and the variety of outlines are as before; storm decks and domes are unchanged. Settings saved by earlier versions get the new shapes without being changed, and Largest clouds 100 %, Size variation 0 %, Tall clouds 20 % and Clear patches 0 % still give exactly 1.2.1's sky.
- **Cloud detail** (new, Sky page, under Clouds, with the other Layered rows; also on Sodium's pages; 50 to 300 %, 100 % by default): how far out the Layered clouds keep their full-size boxes before distant clouds are drawn with wider boxes and the smallest left out. 100 % is the distance every earlier version drew, so the sky is unchanged until the row is moved; more keeps the clouds finely drawn further out and costs the graphics card more. Shared with Almanac's screen like the other Layered rows.
- **Inside a Layered cloud the view closes in at the cloud's face.** It is clear a step outside a cloud, closes in as you cross its face and is fully veiled a step inside, rather than thickening gradually over tens of blocks. It counts every level's clouds where they overlap and changes with the clouds' own fade when they change around you, never all at once. The Dynamic clouds' inside is unchanged.
- **Flat and Fancy clouds close in and darken in a storm.** In rain the vanilla-style clouds now grow together until in full rain they cover the whole sky, and they darken with the rain and more with thunder. Before, they stayed the same even sky of clumps whatever the weather. With two Cloud layers the upper layer is darker still and in full rain closes in to cover all but a few breaks.
- **Flat and Fancy clouds are shaped more like Minecraft's own, only larger.** The clumps are about one and three-quarter times as large across as vanilla's, about twice as long as they are wide, with no lone specks or pinholes at any cover. In clear weather they cover about as much of the sky as vanilla's (28 %).
- **Beside Almanac, Flat and Fancy follow Almanac's storms the same way.** Almanac 1.2.3 gives vanilla-like clumps that run together into a whole deck over each storm, and LiteLights draws each cell as dark as Almanac says. The upper layer thickens towards a storm, ahead of the low clouds, and is darker than the cloud under it.
- Nests Layered Clouds 1.4.0, and needs at least that version of it.

### Upgrading
- Settings saved by 1.2.3 load with nothing lost (settings schema 5; the file is backed up first as `litelights.json.schema4.bak`): Dust specks off becomes both dust rows Off, on takes the new defaults; Refining passes keeps its choice as Refining distance; Cloud detail and First fill take their defaults; the server notice's answers carry over.
- Far land stored by 1.2.3 loads as it is: nothing stored changes, only the meshes made from it (cave walls, and grass sides with the row on).
- With Almanac 1.2.2 the Flat and Fancy low clouds keep that version's look, thin clumps and frayed decks, still darkened by its storm shading; only the upper layer is new. Almanac 1.2.3 works beside LiteLights 1.2.3 too, as 1.2.3's clouds.

### Known issues
1.2.3's stand, and:
- Caves seen through deep far water (Far water at Full) did not show in testing on the owner's stack, so nothing was changed for them yet; a place where they show is wanted.
- Refining with Features beside Streams Reflowing keeps the stand-in trees: Streams Reflowing's code asks predicted land for a server while features are placed, so every feature it wraps is left out (the page says so).
- A sky-lit cave that ends exactly on the edge between two pieces of far land, with rock across the edge, can still show a hole there.
- Shade under a wide overhang that no light reaches (under a floating platform, a broad arch) now draws as a dark block from afar, as a cave mouth does, where before it was see-through.
- A thin slit can show where a strip of Layered cloud sits beside a large cloud, and a lighter rectangle straight overhead from under a cloud.
- Far terrain's own fog still treats a camera inside a small tank as under water.
- On joining, predicted coarse tiles can show over far-off visited land for a few seconds, while the visited coarse tiles are rebuilt.
- The land past Distance takes a while: at Medium, 4 km and 64k about 4.3 minutes on two background threads, after everything else (260 s for about 3,170 tiles, measured on 1.3.0+26.4; this line first said about 22 minutes, an estimate from this version's 2.5 tiles a second).
- Almanac drawing the clouds alone (without LiteLights) cannot darken storm clouds cell by cell.
- The costs of this version's changes were not measured in game (smoke tests only, at the owner's word).
- **Not tested:** As far as it wants and 128k in a client run; First fill at High and Ultra; the notice on a server with mods at another version; the cave walls at night; Grass on all sides beside LambdaBetterGrass's other modes; the tank fix on OpenGL.

## 1.2.3+26.3 (local)

More refinements to the Layered clouds after 1.2.2 (storm domes, larger clouds, clear patches, eased fades), and the long lines in snowy weather fixed.

### Added
- **Clear patches** (Sky page, under Clouds, with the other Layered rows; 0 to 100 %, 30 % by default): now and then clear weather opens into a broad patch of open sky, a few hundred blocks to a couple of kilometres across, where the clouds of every level thin out together to none, with a soft, ragged edge. The patches drift with the clouds; most of the sky stays as cloudy as before. At 0 % there are none and the sky is exactly as before. Storms, their decks and the clouds they raise ignore them. Shared with Almanac's screen like the other rows.

### Changed
- **Storm clouds are broad domes, not towers** (Layered clouds). Over a storm the clouds now rise out of the deck as a few large, rounded, lumpy masses, still clearly wider than they are tall, like much bigger versions of the fair-weather clouds. A thunderstorm's are now about half as tall as the old thunderstorm towers stood (on average about 215 blocks over the clouds' floor, up from 180) and broader, so they stand out clearly over a rain storm's (still about 125, a little over half of the old rain towers). Fewer and bigger than the stepped towers before, and the fair-weather clouds a storm lifts stay wider than they are tall. The deck and its outline are unchanged.
- **The largest Layered clouds are larger and taller,** and tall clouds that reach up through the levels are a little more common. The thin clouds of the levels above are exactly as before, and so are the smaller clouds. This comes at the same row values, so settings saved by 1.2.2 (which saved every row) get it without being changed; Largest clouds at its top gives the most.
- **The Layered clouds fade instead of popping.** A change of weather, the sky drifting into reach or the camera moving now cross-fades over three seconds, easing in and out, rather than over one second at an even pace; a change made on the settings screen over one second (a slower fade still running is hurried to its end first, so the screen answers). The first clouds after joining a world, or after choosing the Layered clouds, fade in over two and a half seconds instead of appearing at once. A new sky in the same world (Almanac's weather arriving, another cloud height) or a jump across the world fades in over a second and a half on the pixels the old clouds fade out on, instead of switching. Changing Cloud levels fades the levels in or out like any other change. The clouds shown still stay until the next are ready.
- Settings saved by 1.2.2 load as they were and take the default Clear patches.
- Nests Layered Clouds 1.3.0, and needs at least that version of it.

### Fixed
- **No more long straight lines across the screen while flying up or down (or jumping) in snowy weather.** With Snow on far terrain, a snowy top of far land level with your eyes could draw as thin, sharp lines running from the far land up toward the top right of the screen, flickering as you moved. Seen on Vulkan and less often on OpenGL.

### Known issues
1.2.2's stand, and:
- The larger largest clouds are few (about the largest 3 % of clouds), so from the ground the default sky can look much as it did.
- A thunderstorm lifts fewer of the lighter fair-weather clouds in front of its domes than before.
- Cloud shadows on land and the water's cloud shade still switch at once when new clouds take over; only the clouds fade.
- While a jump or a new sky fades in (1.5 s), both sets of clouds are drawn.
- **Not tested:** the line fix while jumping on the ground; the settings rows by hand; the first-clouds and new-sky fades in pictures; 1 to 3 Cloud levels; sunset and night on the new shapes; Vulkan beyond quick starts.

## 1.2.2+26.3 (local)

Refinements after 1.2.1: the Layered clouds get density and size rows and are less common by default, and four faults seen in play are fixed.

### Fixed
- **The Layered clouds no longer vanish for a while after joining a world.** While the world's server was running behind (a new world generating its land, often for the first minute), every correction of the game's clock threw the clouds away and started them again, so they could stay gone until the server caught up. They now keep drawing through it, and when Almanac's weather arrives just after joining the clouds already shown stay until Almanac's are ready. The Dynamic clouds had the same fault with the clock and keep drawing through it too.
- **A tree close to you no longer shades far land:** with the sun low and behind you, a nearby tree (or anything a few blocks away) could darken a patch of far land much bigger than its shadow, and the patch moved with it. Far shadows (Screen space and Advanced) no longer take something near you for a caster when the far land's path to the sun only passes behind it on screen.
- **Rain, wall streaks and drips fade out right at the eye,** as snow does, measured at the point of each streak nearest the eye: a drop passing a few centimetres from the camera, as when flying up or down through rain, drew as a thin line across the whole screen. (These were not the long lines reported while climbing or dropping in weather; those came from far terrain's snow and are fixed in the next build.)
- **Layered clouds: a storm deck's walls take most of its underside's shade,** so from below its low walls no longer show as bright zigzag lines on the dark deck. Fair-weather clouds and the sides of tall storm clouds above the deck are as before.

### Added
- **Density and size rows for the Layered clouds** (Sky page, under Clouds, while Layered is chosen), for their ordinary clouds; storms, their decks and the clouds they raise keep their own shapes and amounts:
  - **Cloud density** (10 to 200 %, 100 % by default): how much of the sky the clouds cover.
  - **Share density between levels** (on by default): on, the density is shared out over the Cloud levels drawn (with four levels each has a quarter); off, every level has all of it.
  - **Largest clouds** (50 to 300 %, 200 % by default): how large the biggest clouds grow, against 1.2.1's largest. Larger clouds also stand taller, and there are fewer of them, so the sky stays as cloudy as the density says.
  - **Cloud size variation** (0 to 100 %, 60 % by default): from every cloud scaled alike to small puffs, middling clouds and a few very large ones in the same sky.
  - **Tall clouds** (0 to 80 %, 50 % by default): how much of the lowest level's cloud is tall clouds reaching up through the levels (about 20 % in 1.2.1); the level's flat clouds and smaller heaps make way for them.

### Changed
- **The Layered clouds are less common by default,** larger, more varied in size and more often tall: with four levels each level has half its 1.2.1 cover. Setting Cloud density to 50 % with sharing off, Largest clouds to 100 %, Cloud size variation to 0 % and Tall clouds to 20 % gives 1.2.1's sky exactly.
- **A change to these rows fades in** over a second, as a change of weather does, rather than redrawing the sky at once.
- Settings saved by 1.2.1 load as they were, with these rows at their defaults. With Almanac installed, its screen shows and changes these rows, as it does Clouds and Cloud levels.
- Nests Layered Clouds 1.1.0, and needs at least that version of it.

## 1.2.1+26.3 (local)

The last build of this round: FSR 3 settles better, far land costs the main thread less, and the line at the near ice's edge is gone.

### Changed
- **Far terrain chooses which land to draw off the main thread,** so less of each frame goes to it, and its slowest frames are steadier.

### Fixed
- **FSR 3 keeps its history through settings changes:** changing an unrelated setting (or previewing a time of day) no longer makes the picture start over; only a new world, a jump of the camera, or changing the upscaling choice or render scale does.
- **The heat shimmer runs after the upscale,** at the window's size, so under FSR 3 it no longer smears into FSR's history.
- **A glowing creature's outline no longer shimmers under FSR 3:** FSR 3 resolves it with the rest of the picture. Off, Bilinear and FSR 1 keep vanilla's outline.
- **A thin pale line along the edge of the near ice, seen from high up over frozen seas,** is gone.

### Known issues
- **Experimental:** Upscaling, Layered clouds, Keep refining and Custom shadow size.
- **Upscaling:** the mip bias reaches only LiteLights' own world shaders, so vanilla's other shaders and other mods' read their textures at the smaller size's detail; FSR 3 has the camera's motion only, so a moving mob, swaying plants, water or particles can leave a faint trail; bloom is a little softer at low scales; panoramas and frames with a vanilla post effect (spectating a creeper, spider or enderman) draw at the window's size; the block outline and hitboxes are softer after the upscale; with Sodium it was only checked by eye.
- **Sodium with Improved Transparency on OpenGL:** no cloud shade on water (the draw has no texture unit left for it).
- **Storm clouds:** natural storm decks don't draw from 3 to 4 km straight up; a young placed storm is still roundish from above; rain curtains read as a thin band from the ground, and as soft columns with Layered; with Layered, distant storms are hard to see from low ground.
- **Far terrain:** from high up, the near ice reads a shade darker than the far ice beyond it; predicted villages sit on unshaped ground, a few pieces off by 2 to 6 blocks in height; ocean monuments, cold ocean ruins and strongholds aren't predicted; on a server only structures without templates are; far snow's depth hasn't been checked in game; the stutter while seed generation fills is as before. Seed generation easing off when frames stutter is built but off, until a fair comparison shows it helps.
- **Not tested:** Vulkan and the Mac path for 1.2.0's later changes and this build's (Layered's water shade and curtains, Keep refining, the predicted features, FSR 3, the quick sunbeam rows, far terrain's tile choice off the main thread), a real server, and a weak graphics card.

## 1.2.0+26.3 (local)

A new cloud mode, upscaling, far land that keeps getting finer, snow on more blocks, and a cheaper frame throughout. Settings saved by 1.1.9 load as they were.

### Added
- **Layered clouds (Experimental):** a fifth choice on the Clouds row, between Fancy and Dynamic. Clouds in vanilla Fancy's crisp boxes, in up to four levels of sky with a finer grid than vanilla's, and tall stepped clouds and storms that reach up through the levels as one connected body. They follow the same weather, storms and wind as the Dynamic clouds, cast cloud shadows, shade water, hang rain curtains under distant storms with Almanac, and fade in and out with the weather instead of popping. A new **Cloud levels** row (1 to 4) sets how many levels are drawn; Cloud reach and Cloud shadows work with Layered too. Their plain code is the Layered Clouds library, included in the jar and shared with Almanac.
- **Upscaling (Experimental, Off by default):** a new Upscaling section on the General page draws the world smaller than the window and brings it up to the window's size, which saves GPU time on everything the world's effects shade per pixel. The HUD, menus and the hand stay sharp at the window's size. Choices: Bilinear (a plain stretch), FSR 1 (AMD's edge-aware upscaler and sharpening, after your anti-aliasing) and FSR 3 (AMD's temporal upscaler, which also does the anti-aliasing; FXAA and TAA stand aside while it is on). Render scale 50 to 100 % with AMD's Quality (67 %), Balanced (59 %) and Performance (50 %) marked; Sharpness for FSR, where 0 % skips the sharpening. FSR is ported from AMD's FidelityFX SDK (MIT). With Upscaling Off nothing changes.
- **Quick sunbeam edges and Quick sunbeam shadows** (Lighting page, Sunbeams, both off by default): two ways to make sunbeams cheaper that change their look a little. Quick sunbeam edges blends the beams in with a simpler filter; a thin glow can show along leaves against bright sky at Low and Medium. It saves about 0.04 ms of GPU time. Quick sunbeam shadows reads one point of the shadow map per step instead of four, for harder, grainier beam edges, and saves about 0.06 ms. Both measured at 2560x1440 in the heavy profile on an RX 9070 XT.
- **Keep refining (Experimental, off by default):** once seed generation's fill is done, it keeps going in the background in passes, each predicting the land a Detail step finer, and far land shows it as it arrives, up to full detail 4 km out. Rows for how many passes, how much of the background threads it uses, and the frame rate it pauses under; it pauses while the game's own server is busy too, and not while the game slows itself down when you are away. Each pass costs what the finer Detail costs to draw.
- **The game's own trees, structures and ravines on predicted land near you (with Keep refining):** before its passes, refining places the game's features (trees, ice spikes, boulders, icebergs, plants), its structures (villages, temples, igloos and more; on a server only those without templates) and its ravines on the land drawn at full detail round you, by the game's own rules and seeds, so they stand where the real ones will. Its own row, Features, on under Keep refining.
- **Land from your saved world:** in single player far land is also read from the world's own saved chunks, so land you played before shows far off without visiting it again. Read only, in the background. Its own row, on by default.
- **Far snow with depth:** on the nearest far land the season's snow raises the ground by its depth, up to half a block, walls and all.
- **Shadow redraw** on the Shadows page: **By sun movement** (the default, as before) with a **Redraw angle** (0.05° to 5°, 0.5° as before), or **Timed**, with a **Redraw interval** (0.1 to 20 seconds, 2 by default) counted from the end of the last redraw. Timed redraws only while the sun or moon moves, so with the daylight cycle off the shadows are never drawn again for nothing. Building nearby and moving out of the shadows' area redraw at once either way.
- **Detail: Custom (Experimental):** type the shadow map's size into the new **Custom size** row. It is rounded to the nearest multiple of 512 (5000 becomes 5120), from 512 up to 16384 or the largest this graphics card can make, and the row shows the video memory it takes (8192 takes 512 MiB, 16384 takes 2 GiB). A size the card can't make drops to the largest standard size that works, and the row says which is in use. Choosing another Detail and coming back keeps the typed size. In Sodium's Video Settings the size is a slider in steps of 512.
- **Mist wisp detail** (Fog page, beside Mist banks): the wisps drifting through the mist banks worked out for every pixel, as always (the default), or at the corners of each block face and blended between, which looks almost the same (the most difference is a faint speckle on water seen through the mist) and costs less: about 0.05 to 0.07 ms a frame at 1080p in forests and plains, more at 1440p. Shown while Haze and Mist banks are on; changes at once.
- **Far terrain's API for other mods:** reads (drawn, distance, highest land), invalidating an area, block rewrites as chunks are stored and providers that add a mod's blocks to predicted land, through the entrypoint `litelights:farterrain`.

### Changed
- **Storms from above are as irregular as from the side:** a storm's outline wanders in broad lobes and bays, its top rises and falls across its whole body, and a thunderstorm's head is a cluster of uneven rounded turrets rather than one round top. Rain still falls only under cloud.
- **Storms are no longer round from above:** with Almanac 1.2.0 or later, a storm's cloud takes Almanac's own outline, a heart with two or three lobes bulging out of it and bays between, the same for every player; its rain still falls where it did.
- **Almanac's storms grow at their own pace:** each storm's clouds grow and fade as that storm does, and a long front clears the sky in a band along it rather than in a wide circle.
- **The thunderstorm's tower is tall and broad again,** reaching the top of the sky and nearly as wide as the storm under it, with an uneven, billowing head.
- **Rain curtains under distant storms:** with Almanac's regional weather, a storm's rain hangs as a grey veil between its base and the ground, seen from the side and from far off.
- **Cloud shadows fall on water,** near and far, with the Cloud shadows row: the water darkens and the sun's glint goes under a cloud's shadow.
- **Fewer fair-weather clouds round Almanac's storms:** the heaped clouds thin out near a storm, so it stands in clearer sky.
- **With Almanac, Flat and Fancy clouds gather where Almanac's weather is:** a deck over each storm, darker than fair-weather cloud, frayed at its edge, and thin clumps elsewhere, drifting with Almanac's wind and matching Almanac's own clouds cell for cell; the second layer is broken cloud over the storms. The setting still says Flat or Fancy, and without Almanac 1.2.0 or later nothing changes.
- **One Clouds setting with Almanac:** with Almanac 1.2.0 or later installed too, LiteLights draws the clouds and Almanac's Clouds row shows and changes LiteLights' Clouds and Cloud levels rows. Almanac's own saved choice is kept for when LiteLights is removed.
- **Dynamic clouds cost less:** they look only at the heights the sky holds cloud at and stride over the parts of the sky where no cloud can be, so a fair-weather sky costs noticeably less to draw, among the clouds most; the picture is the same. Low leaves out the clouds' finest fringe.
- **Snowy leaves is a choice: Off, Tops only or Whole block**, one row on the Visual Snow page in place of Snowy leaves and ground's switch and the leaves' look. Whole block is still the default; a saved on comes through as Whole block, off as Off, and a picked Tops only stays Tops only. Tops only no longer needs Visual snow on, and far leaves follow the choice.
- **Visual snow on more blocks:** unlit campfires (and soul campfires) carry snow on their logs, and lose it when lit; doors (on the top edge), trapdoors and fence gates in every state, open or shut, carry snow that fits the state; standing signs (facing square on), wall signs, hanging signs, upside-down stairs and shelves carry snow on top, following their shape.
- **Vines, glow lichen, sculk veins, hanging roots and cave vines** no longer keep the snow off the ground under them: where the ground under them is open to the sky, the snow lies there with the plant showing through.
- **Snow round a plant is as deep as the snow around it:** grass, flowers and saplings in a snowfield stand in the field's snow, two or three layers deep with Almanac, not in a dip one layer deep.
- **Sunbeams cost about half as much and look the same.** Every Sunbeam quality now draws its beams in one pass instead of one layer per slice, with every sample where it was before. At 1920x1080 the default Medium takes about 0.12 ms of GPU time instead of 0.24 (0.09 where beams show most), Ultra 0.55 instead of 0.85; at 2560x1440 with everything at its highest, Ultra takes 0.9 ms instead of 1.35. Measured on an RX 9070 XT.
- **No sunbeam work once no beam could show:** deep into a thunderstorm the beams fade toward nothing, and they are now skipped once what they could add is below one step of brightness, instead of being drawn at full cost for the rest of the storm.
- **The shading LiteLights adds to the world is cheaper, and looks the same.** Work that can't show at a pixel is skipped there: caustics and the beach swash above every water surface near you, the snowy look of plants while no plant near you stands in snow, the render-distance haze colour short of the fade, the ground mist's wisps where they have long since averaged out, shadow lookups past the shadow distance, on terrain no sky light reaches, and in the mob map where the land's shadow is already full, the fluid sprite checks on blocks that can't be water, lava or ice, and the half of pixel lock a face doesn't need.
- **Bloom, TAA and heat shimmer do less for the same picture:** bloom reads a pixel's depth only where the pixel could glow, TAA skips the reads it only needs where its history isn't trusted, and heat shimmer draws nothing (and copies nothing) while the hot air is out of reach or out of view.
- **Shadows cost less processor time.** The shadow casters of a chunk section are built nearly three times as fast (63 instead of 180 microseconds a section in a forest), and sections are no longer built again when their light arrives, which happened to nearly every section on the way into new land. Nothing about the shadows looks different.
- **Shadows take less of the game's main thread:** finding which nearby blocks changed and need their shadow shapes rebuilt no longer looks through every pending change each frame, and creature shadows no longer replay particles, text and outlines, which never cast. The picture is the same.
- **LiteLights takes less of the game's main thread each frame:** the passes after the level bind LiteLights' settings once instead of twice, the creature shadow map isn't drawn while there is nothing to draw into it, and a handful of things worked out every frame (the time of day's grade, the weather at the camera, the sea's colour for the waves) are worked out again only when they change.
- **Ocean waves cost less in the background:** the shore's distances are worked out about a fifth faster by the sea, and over ten times faster inland, where there is no water to work out.
- **Far terrain costs less every frame.** With the camera still, the work far terrain did on the main thread every frame (choosing the tiles, building their draw lists, following where the near land is drawn) is done only when something changes, and finding a tile in the store no longer slows down as far land fills in. In the heavy profile at 2560x1440 its main-thread time fell from about 0.4 ms a frame to 0.1 with the camera still, from about 1.1 to 0.35 while flying, and at Ultra while land fills in from 4 to 15 ms a frame to under 2.
- **Far land skips shadow lookups it doesn't need:** past the shadow distance, where the shadows have faded out to nothing, far land no longer looks them up. The picture is the same; the saving is small.
- **Less main-thread work while land fills in from the seed:** new far land no longer makes far terrain choose its tiles every frame, and seed generation works out what to predict next on a thread of its own instead of the main one. The slowest frames while filling are about as before: they come from the processor being shared with the background threads, not from the main thread's work.
- **Seed generation is faster again at high Detail:** full-detail land is made together with the level above it from one sampling of the terrain. At Ultra, 4 km, everything is predicted in about 11 minutes instead of 12.5, and Wait for detail ends after 44 s instead of 59.
- **Far ice blends with far water:** ice over water far away is shaded as near ice is, its own colour over the water's with the sky, the sun and, near the render distance, the land reflected, instead of a flat pale patch.

### Fixed
- **Flying in and out of clouds is smooth:** the fog inside a cloud thickens and thins over a moment as you enter and leave, instead of the whole screen flipping in a frame, and it no longer pulses as you fly along a cloud's edge.
- **Particles, glass and distant fireworks no longer flicker against a nearby cloud:** where the clouds hide what is behind them no longer jumps from frame to frame.
- **Clouds no longer flicker after a hitch or at a distance while you travel:** a frame that takes long no longer throws away the clouds' smoothing, and the change from the near to the far clouds no longer jumps about once a second while you move.

### Upgrading
- Settings saved by 1.1.9 load with nothing lost: Snowy leaves and ground's switch and the leaves' look become the new Snowy leaves choice, the file is backed up first (`litelights.json.schema3.bak`), and the new rows start at their defaults.
- Storm outlines, grouped Flat and Fancy clouds and the shared Clouds row need Almanac 1.2.0 or later; with an older Almanac or none, the clouds are as they were.

### Known issues
- **Experimental:** Upscaling, Layered clouds, Keep refining and Custom shadow size are new and marked Experimental.
- **Upscaling:** the mip bias reaches only LiteLights' own world shaders, so vanilla's other shaders and other mods' read their textures at the smaller size's detail; FSR 3 has the camera's motion only, so a moving mob, swaying plants, water or particles can leave a faint trail; the heat shimmer can smear a little under FSR 3; a glowing creature's outline shimmers by up to a pixel under FSR 3; bloom is a little softer at low scales; panoramas and frames with a vanilla post effect (spectating a creeper, spider or enderman) draw at the window's size; FSR 3's history starts again on any settings change and on a scale change; the block outline and hitboxes are softer after the upscale; with Sodium it was only checked by eye.
- **Sodium with Improved Transparency on OpenGL:** no cloud shade on water (the draw has no texture unit left for it).
- **Storm clouds:** natural storm decks don't draw from 3 to 4 km straight up; a young placed storm is still roundish from above; rain curtains read as a thin band from the ground, and as soft columns with Layered; with Layered, distant storms are hard to see from low ground.
- **Far terrain:** a thin line at the edge of the near ice, from high up; predicted villages sit on unshaped ground, a few pieces off by 2 to 6 blocks in height; ocean monuments, cold ocean ruins and strongholds aren't predicted; on a server only structures without templates are; far snow's depth hasn't been checked in game; the stutter while seed generation fills is as before.
- **Not tested this round:** Vulkan and the Mac path for the later changes (Layered's water shade and curtains, Keep refining, the predicted features, Upscaling's FSR 3, Quick sunbeam edges and Quick sunbeam shadows), a real server, and a weak graphics card. The two quick sunbeam rows had no run of the settings screens either.

## 1.1.9+26.3 (local)

### Changed
- **Settings that do nothing with the current choices are left off the page** instead of shown locked: on the Sky page, Cloud reach, Cloud shadows and Cloud quality show only with Dynamic clouds, Cloud layers and Cloud distance only with Flat and Fancy, Cloud height only while clouds are on. They come back as soon as the choice allows, keep their values while away, and still count in "settings changed" and Reset all. The row you are changing stays where it is on screen. Search still finds them, greyed, with why they are hidden ("Hidden on its page: Dynamic clouds only").
- **Distant fireworks are a town's show at a real place in the world,** a kilometre and a half to three kilometres away in the night's direction, instead of sparks painted on the sky behind the clouds. Bursts are a real size (60 to 90 blocks across), so a show looks small and far off, and always go off under the clouds' bases, over the land there and never inside it. The show stays put while you walk or fly, the land in front of it hides it, cloud in front of it (seen from above the clouds) dims it by how much the cloud lets through, cloud behind it no longer covers it, and haze, fog and rain dim it as they dim distant land. The same nights have shows as before, with the same colours and sparks; the settings preview puts one in front of you.
- **The rainbow shows in front of distant clouds and land,** as real raindrops along the line of sight would, and fades out over anything nearer than a few hundred blocks, so it is never painted on a tree or wall beside you. Its shape, colours, timing and strength are as they were.
- The aurora, the stars, falling stars and meteor showers are unchanged, beyond the clouds.
- **Storm clouds are no longer a disc with things on top.** A storm is one irregular mass: a lobed outline that wanders out past the storm's edge in bays and bulges, a low shelf at its edge sloping up to a range of merged towers, highest off its middle. A thunderstorm's tower stands there with lesser turrets on its shoulders. Vanilla rain's deck rises and falls in hills and towers on top. Rain still falls only under cloud.
- **Heaped clouds are soft and fluffy again:** rolling billows like 1.1.3's, big forms carrying smaller puffs, with soft vapour edges and gentle hollows, instead of packed cellular lumps.
- **Fair-weather clouds are bigger:** heaped clouds are about one and a half times as wide, fewer of them small, with their masses grown together into one body.

### Fixed
- **No dry gap under raised clouds with Almanac's regional weather.** With Cloud height above Almanac's storm tops (rain storms reach 200 to 240, thunderstorms 250 to 320), the rain, snow, mist and rain sound stopped at the storm's top while its cloud was drawn higher, so flying up to it crossed dry air. The weather now reaches the drawn cloud: into the Dynamic clouds to the top of the cloud the rain falls from, up to the Fancy or Flat layer, as before with clouds off. Lowering the clouds takes no rain away.

## 1.1.8+26.3 (local)

### Changed
- **Settings rows read name, control, reset, cost:** the cost badges sit in a column at the right edge, all one width, so they line up down the page. Each row's name now runs up to its own control, so names beside a switch show in full; docked at 1920x1080, row names cut short across all pages went from 12 to 2. A locked row shows a small lock where its cost would be, with the reason when you point at it and in the description box. Experimental and Temporary follow the name, as the word when the name still fits, otherwise as the small flask.
- **The dusting under roofs and awnings reaches a little further in** (four blocks where it was three), under roofs up to eight blocks above the ground (six before) and onto doorsteps of slabs and stairs, **and is a little lighter**, so the ground shows through more.

### Fixed
- **Grass stayed green in snow with some resource packs:** a pack that gives short grass or tall grass extra variants (Vanilla Experience+ does) left those variants out of LiteLights' plant looks, so White grass in snow (and the plants' sway) missed them. Every variant a pack gives a block is now seen.
- **A plant beside a single snow layer stood in a hole with LambdaBetterGrass's better snow on:** LambdaBetterGrass draws its snow in a plant only with snow on two sides or more, and LiteLights stood aside wherever there was snow on one. It now draws its own snow there.
- **The ground at the foot of a stack of fence posts, walls or panes is snowed** like the ground beside it, while the posts below the top take no snow of their own.

## 1.1.7+26.3 (local)

### Changed
- **Clouds have stranger, clearer shapes from the side:** fewer, bigger masses with sky between them; towers, anvils, boots, arches, chains, crowns, leaning stacks and rings among ordinary lopsided heaps, as big as clouds were in 1.1.4 and more of them. No thin upright slivers or streaky tower sides.
- **Seed generation is much faster at high Detail,** and fills the land near you first. It works out far less of the rock inside the land, which nobody sees, and uses more of the processor by default, so at Ultra the whole fill takes about half as long as in 1.1.4 or less. The land it predicts is the same.
- **Seed generation fills in three steps** (the owner's order): first the land near you, out to 256 blocks past the render distance, at its full detail; then everything else at low detail; then the rest refined to the Detail you chose. It follows you as you travel, and Doing now says which step it is on.
- **Wait for detail is short at every setting.** It holds far land back only until the first two steps are done, which take the same time at Medium, High and Ultra: higher Detail now only means more refining after far land has appeared, never a longer blank wait.
- **Background threads:** Auto uses more of a big processor (half its threads less two, up to eight: six on a sixteen-thread processor, two on eight), and the row adds 6, 8 and All but 2.
- **Far lights are softer:** each glow is half as bright at its middle and twice as wide, fading out evenly with no bright core and no edge, and many lights together no longer add up to a white blotch.

### Fixed
- **A speckled edge on clouds while you move.**
- **Far lights showing through water.** Lights below the sea level (lava, lit caves and other lights under the sea and under lakes) no longer glow through the water from afar. Lights in dry land below the sea level, such as a lit ravine open to the sky, don't show from afar either now.

## 1.1.6+26.3 (local)

### Changed
- **Idea credits are a small heart beside the feature's name** instead of a line of text under the row: point at the heart, or move to it with Tab, to read the credit, word for word as before. The Overlays and Far Terrain pages' credits are a heart beside the page's first heading instead of a note at the top. The Credits page is as it was.
- **Clouds are odd shapes, and there are more of them:** heaped clouds are built of several masses (lopsided heaps, towers, rafts with a turret, chains, arches, rings, forks, streamers, shelves, torn clusters), and fair weather has about twice as many heaped clouds. Storms are as they were.
- **Cloud rows that do nothing are locked and say why:** with Dynamic clouds, Cloud distance (Minecraft's own) says "Flat and Fancy only"; with clouds off, Cloud height says "Clouds are off"; the rows for Dynamic clouds only say so. Cloud height says what it means with Dynamic clouds.

### Fixed
- **Clouds shimmering at their edges while you walk, sprint or turn,** and a rim of cloud or sky round leaves and block edges in front of them.

## 1.1.5+26.3 (local)

### Changed
- **Visual snow has a page of its own** (Visual Snow, beside Weather), with its rows in sections: On blocks, Under trees and roofs, Leaves and grass. The Weather page keeps what falls and hangs in the air; More snow in snowstorms stays there, under Weather details. Every setting keeps its saved value.
- **Snow on far terrain is far terrain's own row,** on by default, and no longer needs Visual snow: with far terrain on, far land shows Almanac's snow as it lies now. It shows on the Far Terrain page and at the end of the Visual Snow page, one setting in both places. A choice saved before carries over (on stays on, off stays off).
- **Far snow by place follows Almanac's snow nodes:** each place is one of Almanac's points every 256 blocks, eased between them as Almanac eases the snow of loaded chunks, so far land carries the same snow as the near land that replaces it, from the camera out. Only places within the far land's reach are asked about.

### Fixed
- **Far land showed the snow where you stand instead of where storms laid it,** or none at all: most places were unknown to Almanac and took the snow where you stood, so standing in snow whitened all far land, and far land at a storm's snow turned bare as you came near it. With Almanac's next release (or its far-snow-111 build) far land shows each place's snow; beside Almanac 1.1.0 or 1.0.0 too, as far as they can tell. A place Almanac doesn't know yet keeps the snow it last had, else the average of the places known.
- **Snow over edges** no longer weeps down grass blocks (their own snowy side does it), snow, glass and glass panes of every kind, or leaves.
- **Visual snow only on the top of a column:** in a stack of fences, walls, panes, slabs or stairs only the top one is snowed, as real snow would lie; a block under another gets none.
- **White grass in snow** whitened grass standing between real snow layers only when the visual snow's own snow lay at its foot; it now whitens whenever snow lies beside it, and two-block grass whitens whole.


## 1.1.4+26.3 (local)

### Changed
- **Heaped and storm clouds are clumpy:** cumulus, towering cumulus and storms are built of rounded lumps packed together, big lumps carrying smaller ones, with shaded clefts between, so they read as cauliflower heads rather than smooth blobs, as soft as before. Their sides break into lobes, their tops stack a little higher, and their undersides hang in pouches of differing depth all along instead of lying level. The wispy and thin clouds are as they were.
- **The Dynamic clouds cost a little less:** at Medium about 0.35 milliseconds a frame on a strong graphics card at 1440p (0.6 flying among the clouds).

### Fixed
- **A straight upright line down the side of some big clouds,** where a cloud's thin edge stood out in front of the rest as a sheer wall.

## 1.1.3+26.3 (local)

### Changed
- **The Dynamic clouds are soft and volumetric** instead of built of cubes: amorphous, billowing clouds with heads on their tops, sides that bulge and lean, and bases flat only where a storm's are, lit through their own depth by the sun or the moon, with light glowing through thin edges. They are larger and much taller: fair-weather cumulus are about as tall as they are wide, towering cumulus reach twice as high, and the sky has four levels the cloud types reach into, from low heaps and stratus through stratocumulus and the middle-height alto clouds to wisps and veils at the top. A rain storm is one great mass from just over the cloud floor up through the third level; a thunderstorm is one tower nearly as wide as its storm, from the floor to the top of the sky, spreading into an anvil. Fair weather is a random mix of most of the types and is spread more evenly over the sky, with fewer long stretches of empty blue. Flying into a cloud is a white-out, whatever the Fog setting.
- **Cloud bases sag and billow** instead of lying on one level: from below a cloud is lumpy, and from the side its underside curls round like the rest of it.
- **Cloud shadows** switch only the clouds' shadows on the land; the clouds shade themselves either way.

### Added
- **Cloud quality** (Sky, Clouds; with the Dynamic clouds): how finely they are drawn. Low is lightest, Medium (the default) costs about 0.4 milliseconds a frame on a strong graphics card at 1440p (0.7 flying among the clouds), High a little more, Ultra draws them at full resolution.
- **Altostratus, cirrocumulus and cirrostratus** among the Dynamic clouds' types.

### Fixed
- **The Dynamic clouds flickering while the sky changed:** far patches of cloud blinked out and back every second while a rain deck closed in.
- **Seeing cube faces from inside a cloud,** some of them missing.

## 1.1.2+26.3 (local)

### Fixed
- **Seed generation on servers with terrain mods.** On a server without LiteLights, with the seed entered and the same terrain mods on both sides (Tectonic, for one), seed generation stopped at once with "Couldn't start: Registry Loading". Your game now reads the mods' own world-generation data as the server does, so it predicts, and the land matches what loads. If something still can't be read, the page names the mod or data pack instead of "Registry Loading".

### Added
- **Wait for detail** (Far Terrain page, under Seed generation; on by default): the first time seed generation fills a world, far land stays hidden, with the game's own fog at the render distance, until the land past it is predicted close to its own detail, so the coarsest level never shows up close; then far land fades in. About two and a half minutes at the default settings on a fast machine, longer on a slower one or with terrain mods. Later, and in worlds already filled, far land shows at once.
- **Doing now** (Far Terrain page, under Seed generation): what seed generation is doing right now, in plain words, with how much is done, at which detail, how fast, and roughly how long the rest takes.

### Changed
- The Far Terrain and About pages no longer carry the note about Voxy and Distant Horizons. With either installed, LiteLights still leaves its terrain alone, and the Far shadows row says why it is off.
- **Predicted here** shows how much is predicted and its size on disk; what seed generation is doing moved to Doing now.

### Known gaps
- **Seed generation:** a terrain mod that changes its terrain through its own settings (Tectonic's, for one) only matches the server when your settings for it are the server's; mods that register world-generation data some other way than Fabric API's can still fail to read, and the page then names them. The other seed generation gaps are 1.1.1's.
- The other known gaps are 1.1.1's.

## 1.1.1+26.3 (local)

Two far terrain fixes on top of 1.1.0, found in game just after it was released.

### Fixed
- **Far terrain: holes in far hillsides.** Far land a few hundred blocks out and further, where a voxel is two blocks or more, could be drawn as loose flat tops at different heights with the sky showing between them, worst at the furthest level. Hillsides are now steps with their sides drawn.
- **Far terrain drawn under the land loaded round you.** Far land didn't step aside in most loaded chunks: inside the render distance near ice looked solid and patchy, chunk by chunk, near leaves looked solid, and with seed generation on predicted land, with its stand-in trees and coarse blocks, stood over the real land for a while after you arrived. Far land now steps aside wherever the game draws its own chunks. A far terrain store from 1.1.0 is read as it is.

### Known gaps
- **Far terrain:** a thin pale straight line can lie on far sea some hundreds of blocks out; near water has fine grain and the floor of deep water under it where far water is smoother; far plants past the Detail distance are left out; far lights are faint at a few hundred blocks; far ice has no reflections; lakes away from sea level can sit up to a voxel off where two levels meet; no cloud shadows on near or far water.
- **Seed generation:** no ravines, no features other than trees (ice spikes, boulders, flowers), no structures (villages appear when visited); trees are stand-ins placed where LiteLights chooses and move when the real chunks arrive; coasts are the least accurate, and filling all 4 km to full detail takes several minutes.
- The other known gaps are 1.1.0's.


## 1.1.0+26.3

The first public release since 1.0.0. It brings together everything built since then (the local builds 1.0.2 to 1.0.15, each listed below) and goes out with **Almanac 1.0.0**. If you last played 1.0.0, this is what's different.

### Added
- **Far terrain of LiteLights' own** (Far Terrain page; Experimental, off by default): the land you have visited, drawn far past the render distance (1 to 16 km, 4 km by default) with the game's own block textures and biome colours, in LiteLights' light, haze and fog, with far shadows on it. Out to 512 blocks (at Detail Medium) slabs, stairs, fences, walls, panes, doors, torches, lanterns and chests keep their shapes, and grass, ferns and flowers stand as crossed cards out to 256 blocks. It is made from the chunks your game has already received, so nothing is generated and nothing is asked of the server, and it works in single player and on any server. It is kept inside the world's save in single player (`<world>/litelights/far/`) and under the game folder's `litelights/servers/` on a server, a few kilobytes a chunk. With it off nothing runs, nothing is stored and nothing is drawn.
  - **Far water:** **Full**, the default, carries the near water on past the render distance (the same colour and depth, the land and sky reflected, the sun's glint); **Plain** is a flat colour by depth, a little cheaper.
  - **Far lights:** at night villages, lava, lit caves and other strong lights far away glow as soft points.
- **Seed generation** (Far Terrain page; Experimental, off by default): far terrain also shows land you haven't visited yet, worked out on your computer from the world's seed with the game's own terrain maths: hills, seas, rivers and lakes, each biome's ground and colours, snow and ice, and stand-in trees. Land you visit always replaces it, and if what you visit turns out different (a wrong seed, other terrain mods), LiteLights stops predicting there and says so. In single player it uses the world's own seed; on a server, enter the seed on the page or run `/seed` if the server lets you.
- **The seed helper:** the same LiteLights jar in a dedicated Fabric server's `mods` folder (beside Fabric API) only sends players whose LiteLights asks the world's seed and what makes the server's terrain, so their seed generation works and can tell whether it matches. None of LiteLights' graphics loads on the server. Narrow it to operators or named players, or switch it off, in `config/litelights-seed-helper.json`.
- **Dynamic clouds** (Sky, Clouds, a new choice; Experimental; Fancy stays the default): big clouds of real height built from LiteLights' own cloud field: fair-weather cumulus, towering congestus, layers, a rain deck in rain and thunderheads in storms. They grow, shrink and drift smoothly, reach 8 km by default (Cloud reach, 384 to 16,384 blocks), sort against far terrain, and every LiteLights player on a server sees the same sky. The weather eases in with them: the sky closes over before the first drops, and flying over the clouds leaves the rain below them.
- **Cloud shadows** (Sky, Clouds; on with the Dynamic clouds): the clouds' shadows drift over the land, near and far.
- **Visual snow** (Weather page, a new section; off by default): snow LiteLights draws on the land as it lies, without placing a block. Snow on stairs, slabs, walls, fences, panes and trapdoors, with plants standing in it; snow over block edges; even snow under trees and snow under overhangs; snowy leaves whole or on top only; white grass in snow; more snow in snowstorms; and snow on far terrain. With Almanac it builds up to a second and third layer and thaws with Almanac's own snow; without it, vanilla's one layer.
- **With Almanac 1.0.0's regional weather, storms you can see coming:** the Dynamic clouds draw Almanac's storms where they are, each a dark rain deck growing, travelling with the wind and shrinking away, a thunderstorm towering through it. A storm's cloud arrives before its rain, the rain falls under it and nowhere else, and the sky clears behind it. The rain, snow and thunder you see and hear under them are Almanac's where you stand. With Fancy clouds the weather where you stand follows Almanac's storms too.
- **Far snow by place:** with Almanac's regional weather, far land shows the snow each place has (Almanac's layer rules, up to three layers by default), so a storm's snowfall shows where it fell, not wherever you happen to stand. Close to you far land still takes the snow where you stand, as the near snow does, so the two meet without a line.
- **Mist distance and Mist layers** (Weather, Rain and snow; for Mist style: Mist field): how far the rolling mist reaches (32 to 256 blocks) and up to four layers of it.
- **Cloud height and Cloud distance** on the Sky page (Cloud height is Sodium Extra's when that mod is installed).
- **A Far Terrain page** with every far terrain setting in one place.

### Changed
- **Needs Almanac 1.0.0 or newer for the shared features** (the weather following Almanac's seasons, the visual snow's layers, far snow and the storms). Beside an older Almanac the game starts, those parts are off, and the log and the chat say why. Without Almanac everything else works as before.
- **Snowy leaves whiten the whole block** nearby, and plants standing in snow turn white.
- **Far shadows** stay, on LiteLights' own land past the shadow distance.
- **The Mac troubleshooting switches are gone** from General > Compatibility; every terrain part is always in. Use vanilla terrain shading and the offer after a frozen launch stay.
- The mod is now built from modules (an internal API, the core, far terrain and the clouds), all in the one jar. Nothing you see changes.

### Removed
- **Voxy and Distant Horizons support was dropped in 1.0.8.** LiteLights has far terrain of its own now. With either installed, LiteLights leaves their terrain exactly as they draw it, keeps Far shadows off, and says so on the Far Terrain page, the Far shadows row and the About page. The rows that only acted on their terrain are gone; their saved values stay in the settings file.

### Fixed
- **Rain cutting holes in the mist** (Rain and snow: Enhanced), and **smoke cutting holes in the clouds**.
- **A square shadow under you when flying high** over the clouds in daylight.
- **The whole Mist field brightening and dimming** with the light where you stand, and **haze and ground mist dimming** under a tree or an overhang.
- **Puddles on slopes and edges:** a puddle only forms where none of the columns around it is lower.
- **An older Almanac no longer stops the game.**

### Experimental and off by default
Far terrain, seed generation and the Dynamic clouds are Experimental. Far terrain off, seed generation off, Fancy clouds and Visual snow off stay the defaults, so a game that doesn't turn them on looks and runs as before.

### Known gaps
- **Far terrain, found just before release and not fixed yet:** the coarsest, furthest level can show holes, with the land there drawn as separate flat planes; and with seed generation on, the coarsest level's predicted land can be drawn over land that is loaded right now.
- **Far terrain:** a thin pale straight line can lie on far sea some hundreds of blocks out; near water has fine grain and the floor of deep water under it where far water is smoother; far plants past the Detail distance are left out; far lights are faint at a few hundred blocks; far ice has no reflections; lakes away from sea level can sit up to a voxel off where two levels meet; no cloud shadows on near or far water.
- **Seed generation:** no ravines, no features other than trees (ice spikes, boulders, flowers), no structures (villages appear when visited); trees are stand-ins placed where LiteLights chooses and move when the real chunks arrive; coasts are the least accurate, and filling all 4 km to full detail takes several minutes.
- **The Dynamic clouds:** voxel steps on the heads seen at a low angle; bands on a thunderstorm's tower; a rain deck seen from just over its top at noon is a bright field of steps; cloud shadows darken what is already in shade.
- **Almanac's storms in the Dynamic clouds:** a storm seen from outside is a grey slab with white towers more than a dark mass; no rain curtains under a distant storm; a thunderstorm's anvil is a ragged star rather than a smooth shelf; LiteLights' fair-weather layers aren't thinned near storms; between Almanac's storm top and the drawn cloud's top you are inside cloud with nothing falling.
- **Visual snow:** on snowy ground the snow on blocks can't be told from the snow behind it; far snow has no height (it is a look on the far land), and far stairs and slabs whiten flat; far snow by place is worked out every 512 blocks, so its edges are soft.

### Upgrading from 1.0.0
Every saved setting carries over. Far terrain and its store are new; a far terrain store saved by one of the local builds (1.0.11 to 1.0.15) is read as it is.

## 1.0.15+26.3

A local build on top of 1.0.14, for the author's own testing. It goes with Almanac 0.4.0, now the oldest Almanac it works with.

### Added
- **The Dynamic clouds draw Almanac's storms** (with Almanac 0.4.0's regional weather on, its default): each storm is a dark rain deck where Almanac says it is, growing, travelling with the wind and shrinking away with it, and a thunderstorm towers through it with its anvil spreading on top. You can see a storm coming from kilometres off, its cloud arrives before its rain or snow, the rain falls under it and nowhere else, and the sky clears behind it as it goes. Between the storms are LiteLights' own fair-weather clouds, and everyone on the server sees the same sky: the same storms in the same places. The clouds ride Almanac's wind and stand still when its weather does. A storm an operator places with `/weather` closes in over half a minute, and one cleared away breaks up, instead of popping.

### Changed
- **Under Almanac's storms, the rain, snow and thunder you see and hear are Almanac's where you stand**, under clouds that are really there, so they begin when the storm's rain reaches you and stop when it has passed, with no waiting for a deck to close.
- **Needs Almanac 0.4.0** for everything the two share (0.4.1 recommended: with the weather standing still, a storm placed with `/weather` gets its clouds only from 0.4.1); beside an older Almanac those parts are off and the log and chat say so. With Almanac's regional weather off, on a server without Almanac, or without Almanac, the clouds are as in 1.0.14.

Experimental: far terrain with seed generation, and the Dynamic clouds. Fancy clouds, far terrain off and Visual snow off stay the defaults. With Fancy clouds the weather where you stand follows Almanac's storms as before.

## 1.0.14+26.3

A local build on top of 1.0.13, for the author's own testing. It goes with Almanac 0.3.0, now the oldest Almanac it works with.

### Added
- **Seed generation** (Far Terrain page, a section of its own under the switch; Experimental, off by default): far terrain shows land you haven't visited yet, worked out on your computer from the world's seed with the game's own terrain maths: hills, seas, rivers and lakes, each biome's ground and colours, snow and ice where it is cold, and stand-in trees. No chunk is generated and nothing is asked of the server beyond the seed. Land you visit always replaces it, and if what you visit turns out different (a wrong seed, other terrain mods) LiteLights stops predicting there and says so in the chat. In single player it uses the world's own seed and slows down by itself whenever the game's own server is busy. Not shown yet: ravines, features other than trees (ice spikes, boulders, flowers) and structures; the trees are stand-ins placed where LiteLights chooses. Its rows: the switch, Predicted here, Seed, Server seed and Clear predicted land.
- **The seed helper:** the same LiteLights jar in a dedicated Fabric server's `mods` folder (beside Fabric API) does only one thing there: it sends players whose LiteLights asks the world's seed and a list of what makes the server's terrain, so their seed generation works and can tell whether it matches. None of LiteLights' graphics loads on the server. Sharing the seed is the server owner's choice: narrow it to operators or named players, or switch it off, in `config/litelights-seed-helper.json`; offline-mode servers don't share it unless allowed. On a server without it, enter the seed on the Far Terrain page or run `/seed` if the server lets you; before generating, a notice says what can't be checked or doesn't match.
- **Far water** (Far Terrain page, a new row): **Full**, the default, is the near water carried on as before; **Plain** is a flat colour by depth with the sky's sheen, easing in from the near water over 96 blocks past the render distance. Plain costs a little less (15 to 20 % of far water's own share); both follow the Water page's colours and reflections.
- **Visual snow** (Weather page, a new section; off by default): snow LiteLights draws on the land as it lies, without placing a block, with a row for each part.
  - **Snow on blocks:** stairs, bottom slabs, walls, fences, panes and closed trapdoors carry snow on top, lying on each step and along each top; flowers, grass, bushes, saplings, fences and the like stand in it. As deep as the snow around them, and on as many of them as the snow covers of the ground around. With Almanac it builds up to a second and third layer and thaws with Almanac's own snow; without it, vanilla's one layer. Idea by LambdAurora (LambdaBetterGrass); with its better snow on, the blocks it covers keep its snow.
  - **Snow over edges:** snow weeps a little way down the side of a block under any snow's edge, in a ragged line with short drips. Idea by Snownee (Snow! Real Magic).
  - **Even snow under trees** and **Snow under overhangs:** the dusting fades evenly inward from the snow around a tree, and snow blows a little way in under roofs and eaves, never through walls or doors.
  - **Snowy leaves:** whole block (as before) or tops only, near and far. **White grass in snow:** grass and ferns standing in snow turn white; flowers keep their colours above it.
  - **More snow in snowstorms:** more flakes at every Weather density, most in a blizzard.
  - **Snow on far terrain:** with Almanac, far land, visited or predicted, shows the season's snow as it lies now, in the same layers as the snow near you, and clears with the thaw. It is a look on the far land, without height.

### Changed
- **Needs Almanac 0.3.0** for everything the two share (the visual snow follows its snow layers); beside an older Almanac those parts are off and the log and chat say so.
- **The Dynamic clouds' fields** thin out a little more toward a formation's edge.
- **Credits:** the Credits page, the Clouds and Cloud shadows rows and the Far Terrain page credit the ideas behind the Dynamic clouds (Simple Clouds, ProtoManly's Weather, Create: Sky), far terrain (Voxy, Distant Horizons) and seed generation (Voxy SeedGen).

### Fixed
- **Far water under near water:** from just over the sea a line, and patches from the air, where far water showed under the near water at the render distance; and a brighter band of near water all round the render distance. Far water now steps aside wherever the near renderer really draws water, by vanilla's or Sodium's own rule, and hands over to it without a step.
- **Far water over deep sea** no longer shows the sky or distant land through it where the near water has its dark floor, and the land's reflection in it fades out past the render distance instead of stopping at 256 blocks.
- **Far land read its blocks' materials from the wrong place** (since far terrain came in 1.0.11): every far block counted as plain ground, so far ice took the season's snow and far leaves ignored the Snowy leaves choice. Far ice now stays clear of snow, far leaves whiten whole or on top as chosen, and far land is lit by each block's own material as near land is.

Experimental: far terrain with seed generation, and the Dynamic clouds. Fancy clouds, far terrain off and Visual snow off stay the defaults.

## 1.0.13+26.3

A local build on top of 1.0.12, for the author's own testing. It goes with Almanac 0.2.0.

### Added
- **Cloud shadows** (Sky, Clouds, a new row; on with the Dynamic clouds): the clouds' shadows drift over the land, near and far. Not on water yet: lakes and seas stay sunlit under a cloud, with only the floor of shallow water darkening.

### Changed
- **The Dynamic clouds** (still Experimental; Fancy stays the default) look like clouds rather than stacks of blocks: billowing heads on their tops, rounded sides that curve under at the base, smooth shading over the cubes' steps, and in rain a deck with heads on its top and an uneven underside. Storm anvils are grey underneath rather than black, and night clouds are moonlit blue-grey.
- **They reach 8 km by default**, in wider cubes further out, so from a mountain or a plane the sky goes on to the horizon, over far terrain too, and they sort against far land by depth both ways. Cloud reach now goes from 384 to 16,384 blocks. A Cloud reach of 1,024 saved by 1.0.10 to 1.0.12 is kept as it is; set it higher on the Sky page to see the full sky.
- **Flying over the clouds you leave the rain below them:** no rain or snow falls over the top of the cloud it falls from.
- **Inside a cloud with vanilla's fog** (Fog look set to vanilla's) the view whites out as it does with LiteLights' fog.
- **Thunderheads catch up with real lightning:** a bolt seen while the towers are still building makes them build faster.

## 1.0.12+26.3

A local build on top of 1.0.11, for the author's own testing. It goes with Almanac 0.2.0.

### Added
- **Far water** is LiteLights' near water carried on past the render distance: the same colour, darkening with depth, the sea floor showing through where it is shallow, the sky and the land around reflected, the sun's glint. It used to be an opaque, purple surface drawn over the near water.
- **Blocks in their own shapes far away:** out to 512 blocks at Detail Medium, slabs, stairs, paths, farmland, fences, walls, panes, doors, trapdoors, torches, lanterns and chests keep their own shapes, and grass, ferns, flowers, saplings and bushes stand as crossed cards out to 256 blocks. Past those distances slabs and stairs are whole blocks again and thin blocks and plants are left out.
- **Far lights** (Far Terrain page, on): at night, villages, lava, lit caves and other strong lights far away glow as soft points, hazed by the air. Off, far lights show only as the light on the blocks around them.
- **Stored here** and **Video memory in use** on the Far Terrain page, kept up to date while the page is open.

### Changed
- **The edge of visited land** carries its wall of rock on down past any lit cave, so lava-lit caves no longer show under it from outside.
- **Far terrain fills in faster:** after a jump or on joining a world the land round you is at full detail first, coarse stand-ins elsewhere; a world opened again is complete in about 4.5 seconds, and chunks the game sends again unchanged are no longer stored and meshed again.
- **Clear far terrain for this world** is now **Clear far terrain** (its description says it is for this world and dimension); with no world's far terrain open it does nothing.

### Fixed
- **Far land was black on Vulkan from about y 700 up.** The haze's height formula overflowed looking far down from high up; it is now written so nothing overflows, and gives the same haze everywhere else.
- **Coarse far tiles no longer flash for a frame** over far and near land while chunks round you are stored.
- **The page's status after Clear** showed the old numbers until the page was opened again.
- **Far water over open sea** was drawn over the near water out to the coast; the near water now reaches the render distance and far water starts past it.
- On OpenGL with an AMD card the game could stop a few seconds into a far view with far water and lights (`command stream overflowed`).

## 1.0.11+26.3

A local build on top of 1.0.10, for the author's own testing. It goes with Almanac 0.2.0.

### Added
- **Far terrain** (Far Terrain page; Experimental, off by default). LiteLights' own far terrain: the land you have visited, drawn far past the render distance with the game's own block textures and biome colours, in LiteLights' light, haze and fog, with far shadows on it. It is made from the chunks the game has already received, so nothing is generated and nothing is asked of the server; it works in single player and on any server, and fills in as you travel. Land visited while it is off isn't recorded. Snow layers and carpets show on the block under them, and glowing blocks glow.
- **Its rows:** Distance (1 to 16 km, 4 km), Detail (Low to Ultra, Medium), Video memory (Auto or a fixed amount), Background threads (Auto or a number), a status line with what is stored for the world, and **Clear far terrain for this world**. In single player it is kept inside the world's save (`<world>/litelights/far/`), so it goes with the world's backups; on a server, under the game folder's `litelights/servers/`. A few kilobytes a chunk.
- **Not there yet:** plants, fences, torches, panes and other thin blocks far away (slabs and stairs are whole blocks, so far forests are leaf blobs on bare ground); far water is an opaque surface, not see-through; far lights glow on their blocks but aren't points of light. Those are the next rounds.

### Changed
- With far terrain off nothing runs, nothing is stored and nothing is drawn: the game looks and runs as in 1.0.10.

## 1.0.10+26.3

A local build on top of 1.0.9, for the author's own testing. It goes with Almanac 0.2.0.

### Added
- **Dynamic clouds** (Sky, Clouds, a new choice; Experimental). Big clouds of real height, built from LiteLights' own cloud field: fair-weather cumulus of every size, towering congestus, layers, and in rain a deck closing over the whole sky, with thunderheads in storms. They grow, shrink and drift smoothly, rising and widening out of the cloud already there instead of popping in, and every LiteLights player on a server sees the same sky. No cloud comes lower than vanilla's cloud height. Fancy stays the default.
- **The weather eases in with the Dynamic clouds:** while they are chosen, the rain, snow and thunder LiteLights shows and plays ease in and out with their clouds, and so do sandstorms, haboobs and the snow gathering on leaves: the sky closes over in about half a minute, the first drops fall under a darkening sky, and in single player the clouds gather before the rain. With Almanac they gather only once the rain has begun, as on a server, because Almanac's rain reaches some climates and not others: where it doesn't reach you, the sky stays clear. The server's weather is untouched, so with Almanac the server can lay snow on the ground a few seconds before the first flake LiteLights draws. With any other cloud choice the weather is shown exactly as in 1.0.9.
- **Cloud reach** (Sky, Clouds): how far the Dynamic clouds reach, 384 to 1,024 blocks.

### Changed
- Cloud layers is greyed out with the Dynamic clouds, which have no layers.

## 1.0.9+26.3

A local build on top of 1.0.8, for the author's own testing. It goes with Almanac 0.2.0.

### Changed
- **Works with Almanac 0.2.0, and needs it:** Almanac 0.2.0 replaced its seasonal biome copies with a climate table, and LiteLights now reads the season's climate from it. Rain and snow by season, snowy land in winter, the aurora over cold land, dry places and their sandstorms, and weather on glass follow Almanac's seasons again. Almanac 0.2.0 is the oldest LiteLights works with.
- **An older Almanac no longer stops the game:** beside one, LiteLights' weather goes by each biome's own climate, as without a seasons mod. The chat says so once when you join a world, and the log as the game starts. Update Almanac to turn the seasons back on.

### Removed
- Support for Almanac before 0.2.0, including far snow's timed thaw and forming (nothing has drawn far snow since 1.0.8).

### For developers
- An interleaved A/B timing tool (`-Dlitelights.ab=…`). It flips one option every few frames in the same scene and reports frame time and the GPU timers for each side. Off, it costs nothing.

## 1.0.8+26.3

A local build on top of 1.0.7, for the author's own testing.

### Removed
- **Voxy and Distant Horizons support was dropped in 1.0.8.** LiteLights is getting far terrain of its own, and keeping up two other far terrain mods beside it would cost every later change. The code is in LiteLights' history up to 1.0.7, so either could come back later. With Voxy or Distant Horizons installed, LiteLights now leaves their terrain exactly as they draw it (their own fog and light), keeps Far shadows off, and says so on the Far Terrain page, the Far shadows row and the About page. If you used either for far land, it is unshaded by LiteLights until LiteLights' own far terrain arrives.
- The rows that only acted on their terrain: Far terrain and Seasonal snow on far terrain (Fog), Water on far terrain, Far caustics, Far depth colour and Far edge foam (Water), and Calculate distance (Shadows). Saved settings load as before; the values of the removed rows stay in the file.

### Changed
- **Far shadows** (Shadows and Far Terrain pages) stay, on LiteLights' own land past the shadow distance, unchanged.
- The mod is now built from modules (an internal API, the core and a far terrain module), all in the one jar. Nothing you see changes.

## 1.0.7+26.3

A local patch on top of 1.0.6, for the author's own testing. It goes with Almanac 0.1.6.

### Added
- **Mist distance and Mist layers** (Weather, Rain and snow; for Mist style: Mist field). Mist distance sets how far the rolling mist reaches over the ground, 32 to 256 blocks (112 as before). Mist layers stacks up to four layers of it, the first always on the ground, each further one on the one below and a little thinner.
- **Plants standing in snow turn white** (part of Snowy leaves and ground): grass, ferns and flowers with snow layers on two or more sides, as snowy grass, whether LambdaBetterGrass draws its snow through them or not.

### Changed
- **Snowy leaves whiten the whole block** nearby: sides and underside with the top, where the snow used to creep down from the top edge. Leaf blocks one to three under the top of a canopy take more of it than before.
- **Far snow takes leaves and plants whole:** where snow lies on a far column, the sides of its leaf blocks, and of grass and flowers standing in it, turn white with their tops.
- **Far snow melts as it forms, by Almanac's cover (with Almanac 0.1.6):** it shows the season's snow between Almanac's bare lines and its snow lines on the share of columns the cover says, scattered column by column, and animates nothing of its own. The thaw is no longer a timed change in patches, so far land, loaded land and land that loads lose their snow together. With an older Almanac nothing changes.

### Fixed
- **Snow on far land under water** (Voxy): no snow is painted where Voxy's water lies over the land, or anywhere below the sea's surface.
- **Far lamps turning green in rain:** with Almanac, far ground lit by a lamp was read as brightly orange in the dim light of rain (and tinted like a leaf, green in most seasons), because its colour was taken against the sky's light alone. It is now taken against the light the far mod lit it with, block light included.
- **The whole Mist field brightening and dimming with the light where you stand:** it was lit by the light level at the camera, so a torch or a tree overhead changed all of it at once. Its light now comes from the open sky around the camera and eases over a few seconds.
- **Haze and ground mist dimming under a tree or an overhang:** how much sky the camera sees is now the most found at the camera and a few blocks around and above it, so only a cave or a closed room darkens them.

## 1.0.6+26.3

A local patch on top of 1.0.5 for far snow, for the author's own testing. It goes with Almanac 0.1.5.

### Changed
- **Far snow forms on scattered columns, the way vanilla's snowfall lays it,** instead of in spreading blobs. Each column has an evenly spread threshold of its own, so the share of white columns is Almanac's snow cover, the same share the land near the player holds (with Almanac 0.1.5). Further out than a column can be told apart, the land whitens evenly by that share. The thaw still goes in patches.
- The far snow's progress moves smoothly between the sixteenths of a layer Almanac sends, instead of in steps.

### Fixed
- **Far snow starting again just as it finished.** When a snowfall covered its ground, the cover stopped counting as part way and the far snow fell back to a timed guess (about 40 %), then filled in a second time. It now goes to full cover and stays.

## 1.0.5+26.3

A one-fix local patch on top of 1.0.4, for the author's own testing.

### Fixed
- **Rain cutting holes in the mist (Rain and snow: Enhanced):** LiteLights' own rain, splashes, drips, smoke and other plain particles were drawn in vanilla's translucent particle layer, which writes depth, so the mist behind each raindrop was cut out round it, as smoke used to do to the clouds. They now have a layer of their own with vanilla's look and no depth writes, and blend over whatever is behind them.

## 1.0.4+26.3

A third local patch for the author's own testing: unit tests, the offline shader compile, and a look at the game (far lamps and far depth colour on Voxy and Distant Horizons, the settings screens). It includes 1.0.2 and 1.0.3.

### Added
- **A Far Terrain page:** every far terrain setting in one place, under headings named after the pages they live on (Fog, Shadows, Water). They are the same settings: a change on either page shows on the other. LiteLights' own screen only; Sodium's Video Settings keeps them on their pages.
- **Cloud height and Cloud distance** on the Sky page. Cloud distance is Minecraft's own setting (the one Sodium's Video Settings shows). Cloud height is Sodium Extra's when that mod is installed, read and written in place, and otherwise LiteLights' own (64 to 512 blocks, 192 by default).
- **Far snow follows Almanac 0.1.4's cover:** with Almanac 0.1.4, far snow that is forming shows on the share of the land the snowfall has reached, the same share as near land, and stays there while the snowfall pauses or after rejoining, instead of running on a clock.

### Fixed
- **Far lava, glowstone and lanterns looked dull and blue at night:** blocks that give off light are left out of shadows and the night tone nearby, glow hotter and bloom. Far ones were shaded and night-toned like the ground around them. With the far mods' own data (1.0.3), a far block at light level 15 is now treated the same way, and on Voxy it gets bloom.
- **Far depth colour on Voxy was full of streaks and blotches:** Voxy draws water without depth, so its surface was guessed from the shore around it. Voxy's water pass now records its surface's distance, and far water is found and measured from that. It also replaces the before-and-after colour comparison that found the water.
- **Smoke cutting holes in the clouds:** vanilla draws clouds after particles, which have already written their depth, so a puff of smoke in front of a cloud cut its whole square out of it. LiteLights' clouds are now drawn before the particles (classic transparency only).
- **Puddles on slopes and edges:** a puddle only forms where none of the eight columns around it is lower.

### Changed
- **The Mac troubleshooting switches are gone from General > Compatibility.** They are hidden on both screens and no longer read, so every terrain part is always in. Saved values stay in the file. The safety net that offers vanilla terrain shading after a frozen launch still works.

### Not found
- **Voxy's far grass colour differing with Far terrain on:** not reproduced in the test scene (no Almanac there). With Almanac, far grass is tinted toward the season's colour by a rule that guesses grass from a pixel's colour, which is the likely cause.
- **Lamp-lit far ground** is a little bluer at night with Far terrain on than as the far mod draws it. That is the night tone, by the same rule as near ground at the same light levels; only the light-giving blocks themselves were treated differently.

## 1.0.3+26.3

A second local far terrain patch for the author's own testing: unit tests, the offline shader compile and a look at the game on the Voxy and Distant Horizons stacks, no full test matrix. It includes everything in 1.0.2.

### Added
- **Voxy's and Distant Horizons' own face and light for each far pixel:** LiteLights now changes the text of both mods' terrain shaders as they load them, so each opaque far pixel also says which way its face looks and how much block light it had when the far mod saw it. Voxy writes them into a texture of LiteLights' beside its colours (with its sky light too); Distant Horizons carries them in the alpha of its opaque colours, which LiteLights puts back to 1 before Distant Horizons uses them. Far terrain is then lit with a real face, where LiteLights used to work one out from the depths around the pixel, and with its real block light, so torch-lit and lava-lit far land keeps its light under the sky's shadows and the night tone. Far snow lands on real top faces.
- Each change looks for the exact shader line it replaces. With another Voxy or Distant Horizons version whose shaders differ, nothing is changed and far terrain is lit as in 1.0.2. `-Dlitelights.farData.voxy=false` and `-Dlitelights.farData.dh=false` switch each off.

### Fixed
- **Far shadows marched from the sea floor:** before translucent terrain the depth under water is the floor's, so far shadows for water at sea level were worked out from down there. They are now worked out from the water's surface.

### Known, not fixed here
- With Voxy, LiteLights' own water turns see-through toward the edge of the loaded land (to meet Voxy's water), so the sea floor and the shadows on it show through there, most with a low sun.
- Distant Horizons has room for the face and the block light only; its sky light is still taken as full. With LiteLights' fog set to Vanilla, Distant Horizons' own fog blends into that alpha and the data isn't read.
- Everything listed under 1.0.2 still stands.

## 1.0.2+26.3

A local patch for far terrain, built for the author's own testing: unit tests, the offline shader compile and smoke runs only, no full test matrix.

### Fixed
- **Far water flickering as you move (Voxy and Distant Horizons):** with Water on far terrain on, the whole far water surface could flicker while walking or looking around. Far water is now a calm mirror: its waves, which are smaller than a pixel out there, fade out between 96 and 256 blocks, the sun's glint widens with distance, and far shadows no longer shade the reflection. Land is no longer reflected in Voxy's far water (the trace that found it flickered); the sky and the sun still are.
- **Dark patches under Voxy's water with Far terrain on:** Voxy draws its water without depth, so its water was lit with the sea floor's slopes and the sea floor's far shadows, which showed through as patches that looked half drawn, or like cloud shadows on the sea. Water is now found first and lit as flat water under the open sky.
- **Bloom showing through blocks with Distant Horizons:** Distant Horizons' fade pass clears the picture's alpha to 0 wherever its own clouds lie, even behind blocks, and LiteLights read 0 as its brightest glow mark. Glow marks no longer use 0, and 0 is never read as a glow.
- **Distant Horizons' clouds casting far shadows:** its own clouds are drawn into the textures LiteLights shades, so they were lit, fogged and marched as land. Everything above the top of the world now casts no far shadow and gets none, and is never taken for snow or water; it keeps LiteLights' light and haze.
- **A pale ring where the sun's shadows hand over to far shadows:** over the last tenth of Reach the sun map's shadows thin out while far shadows fade in, and the two were multiplied, so halfway through the band a shadow was lighter than on either side of it. The far shadow now only adds what the thinned-out map left out.
- **Natural and Enhanced water against Voxy's water:** near the border of the loaded land, LiteLights' water colour now hands over to vanilla's (the texture times the biome's tint), which is what Voxy draws beyond it, as its depth look already did.

### Added
- **Lights on far terrain keep their light at night:** Voxy and Distant Horizons keep each block's light from when they saw it, so torches, lava and lit windows are already in their terrain. LiteLights used to shade and night-tone all far terrain as if only the sky lit it, which dimmed them. Whatever is brighter than the sky alone could make it is now left as the far mod drew it.

### Known, not fixed here
- Far shadows on Voxy's and Distant Horizons' terrain still come from what is on screen, so they fade at the screen's edges while turning, in Advanced too, and trees and buildings out there cast none. That needs the far terrain's own geometry.
- With Distant Horizons, its fade pass also sets alpha to 1 on nearby ground, which may take the glow off torches and lava there. Not checked.

## 1.0.1+26.3

### Changed
- **Far snow forms as fast as the snow near you, with Almanac 0.1.3.2:** when a snowfall whitens the land, the far terrain now takes Almanac's own snow-forming time (about ten minutes at the default random tick speed, and quicker or slower with the `randomTickSpeed` game rule), less the minute or two of snowfall before the far land starts to change, so near and far land finish whitening together. Before, far land took Almanac's whole thaw time to whiten (two in-game days by default) and lagged far behind. Melting still takes the thaw time. With an Almanac 0.1.3 or 0.1.3.1 server, far snow forms over Almanac's suggested 12,000 ticks; with 0.1.2 nothing changes. Almanac 0.1.2 and later all still work.

### Fixed
- **A square shadow under you when flying high:** flying over the clouds in daylight, a large dark square could lie on the land below, off toward where your shadow would fall, and follow you around. It came from Creature shadows, whose shadow map covers 48 blocks round you and reaches only so far below: land deeper than that, from about 70 blocks under you early in the morning to about 190 at noon, was counted as in shadow. That land is now lit unless a creature in the map really shades it. It showed most with a long render distance or Voxy and Distant Horizons, where the land that far down is in view.

## 1.0.0+26.3

### Added
- **A safety net for the Mac freeze:** if the game ever stops responding for over 10 seconds while it draws the world's blocks (which happens on some Macs), the next launch asks on the title screen whether to use Minecraft's own block shading for that session. Everything else in LiteLights stays on, and your saved settings don't change; the launch after that starts as usual. To keep it, turn on Use vanilla terrain shading (General page, Mac troubleshooting).

### Changed
- **Turning shadows off gives their video memory back:** after Shadows (or Creature shadows) have been off for a few seconds, the shadow maps and shadow shapes are freed: about 200 MB at Sharpest and 590 MB at Ultra. Turning them back on fills the shadows in again over a moment. Shadows paused under water keep theirs.
- **Sodium's pages grey rows at once:** in Sodium's Video Settings, a row that depends on another setting now greys the moment you change that setting, as on LiteLights' own screen, instead of after Apply. Turning particles off greys Enhanced fire, its rows and every storm's cloud particles; turning Enhanced fire off greys Ember veins and Burn marks.
- **Overlay exports keep the next reload quick:** exporting an overlay pack no longer throws away the overlays already built, so the next resource reload reuses them (about 35 ms at 256x instead of about 3 s).
- **Overlay builds use less memory with very large packs:** textures larger than your Largest overlay size are scaled down as they load instead of being held at full size for the whole build, and identical overlay sets in one build are drawn once. The overlays look the same.
- **Weather particles take much less of each frame.** LiteLights now works out ahead of time, between ticks, which particles could be on screen, and builds the rest of each frame's particles on one or two helper threads while the game draws the world, instead of all on the main thread. In a blizzard at the highest particle settings the main thread's share drops from about 8 ms a frame to about 2, and at the defaults from about 0.7 ms to about 0.3; a thunderstorm at the highest settings from about 5 ms to under 1.5. Nothing looks different: the same particles are drawn in the same order, also while you fly fast and turn quickly. Uses two helper threads on CPUs with 8 or more threads, one with 6 or 7, none on smaller CPUs.
- **The particles no longer make a hitch worse.** After a hitch (loading chunks, joining a world), and on slower CPUs at the highest settings, the game used to wait for the particle thread on every catch-up tick; now the particles skip that tick instead (they pause for a moment) and the game carries on.
- **Snow costs less to spawn:** in a blizzard at the highest settings the main thread spends about a third of what it did placing new flakes, with the same number of flakes.
- **Hanging lanterns swing in blizzards and sandstorms** as hard as the wind there blows, not only in rain and thunderstorms.
- **Snowy leaves follow the world's snow with Almanac:** standing in mild land next to a snowing taiga, the taiga's canopies now frost while it snows there, as Almanac's own snow does, instead of starting from nothing when you walk in.
- **Smoother far snow when the season turns:** the far-terrain snow's work on a change of season now runs in the background; the game no longer pauses for a few milliseconds (up to about ten on a busy computer) each time the season changes or you travel a kilometre. While a world's far map arrives, the far grass and leaf colours are worked out at most four times a second instead of for every piece of the map.
- **Weather in modded dimensions:** rain and snow, their fog and storms, puddles, weather on glass, snowy leaves and lightning in the clouds now all agree on whether a dimension has weather (where the game has weather, under an overworld-style sky). The overworld, the Nether and the End are unchanged.

### Fixed
- **The material texture now really retries after a failed build:** the log said "retrying in 5 s" but nothing did, so water, ice, glint, ores, puddles, sway and weather on glass could stay without their materials until the next resource reload or world change.
- **Creature shadows that can't get their video memory now switch off with a note and a Retry on their row,** instead of stopping the game.
- **A stray shadow after changing dimension:** a shadow shape built for the dimension you just left could, rarely, land in the new one.
- **Translucent blocks are always drawn,** even if one of LiteLights' steps before them fails.
- **One broken block model in a resource pack no longer turns every overlay off.** A model the game can't load either (an upper-case name, a face without a texture, a value of the wrong kind) leaves out only that block's overlays, which the Overlays page lists under Left out; the game draws that block with the missing texture as before. The log shows the problem once, with the details.
- **One broken LambdaBetterGrass file in a resource pack no longer turns edge variety off for the session:** that file is skipped, as LambdaBetterGrass itself skips it.
- **An overlay build that takes too long now says so:** the Overlays page shows it failed, with Retry, instead of claiming overlays that weren't loaded, and a build that finishes after the reload stopped waiting isn't reported as built.
- **A failed overlay export is logged** and leaves no half-written `.zip.part` file in your resource pack folder.
- **Your settings file is never replaced by the defaults after a failed read.** If `litelights.json` can't be read (locked by a virus scanner or a sync tool, say), or is broken and can't be moved aside, LiteLights runs on its defaults for that session without saving, and the log says why, so the file keeps your settings for the next start.
- **Unreadable overlay settings are never lost:** if your overlay settings can't be read (a typo in a hand edit), the defaults are used, the Overlays page now says so and where the unreadable copy is kept in `litelights.json`, and a second unreadable load keeps its copy beside the first instead of replacing it.
- A failed overlay build is logged once instead of twice.
- **Far depth colour on Voxy** (Water page, Experimental): far water now looks like a deeper version of the same water, darkening toward the same deep blue as LiteLights' water nearby, instead of turning a dull grey with the sea floor showing through. It grows in gradually past the edge of the loaded land, so the stepped band that followed the loaded chunks at grazing angles is gone.
- **Far caustics on Voxy:** the rippling light on shallow far water no longer breaks up into scattered bright pixels far away; it softens and fades out before it gets smaller than a pixel.
- **Far edge foam on Voxy:** foam no longer outlines trees, trunks and banks that stand in front of the water or above it on screen, especially when looking across water at a low angle; it only draws where far land meets the water at the waterline. It no longer draws a thin line along the edge of the loaded land over the sea either.
- **The world you left no longer stays in memory:** leaving a world for the title screen kept parts of it (its chunks, entities and biomes) in memory until the next world was drawn, and far snow kept the overworld while you were in the Nether. All of it is now let go at once, and the particle helper threads stop at the title screen.
- **A change of season could pop on far terrain** instead of melting or snowing in in patches, when it came while far snow was still filling in the map.
- **Weather before Almanac's first season sync:** while Almanac had nothing to say yet (just after joining, outside the overworld, or with Almanac only on your game), LiteLights asked the wrong place and could get the weather wrong at biome borders and at the edge of the loaded land, and could keep that answer for hours. It now uses each biome's own weather until Almanac answers, and picks Almanac's answer up as soon as it comes.
- **Snowy leaves far away** could get a faint speckle of snow the moment snow started to settle, and didn't fade out fully where the snowy leaves end about 128 blocks away: snow now comes in smoothly from none at every distance.
- **Weather on glass and the desert heat shimmer with Almanac** now tell the kind of place by the season's version of the biome, like the rain and snow do.
- Far snow no longer runs in modded dimensions, where Almanac has no map.

## 0.9.10+26.3

### Added
- **Seasonal snow on far terrain** (Fog page, Far terrain, on by default; shown only with Almanac installed, and needs Almanac 0.1.2 or later): with Almanac on your game, Voxy's and Distant Horizons' far terrain follows Almanac's season instead of keeping the snow it had when the far mod last saw the land. Far plains turn white in winter once it has actually snowed, and green again in spring and summer even where the far mod saw them under snow; deserts never get snow, mountain tops keep theirs all year, and snowy biomes lose theirs in summer when Almanac's server lets them. When the season turns, the far snow comes and goes in block-shaped patches that spread and join, over as long as the snow near you takes to thaw, and a new snowfall whitens the far land as it falls. Land Almanac's map hasn't reached yet stays as the far mod drew it. Without Almanac nothing changes.
- **Far grass and leaves follow the season** (part of Seasonal snow on far terrain, with Almanac): Voxy and Distant Horizons keep the grass and leaf colours of the day they last saw the land, so far forests stayed summer green into the fall and far meadows kept fall's olive in spring. Far grass and leaves are now tinted toward Almanac's colours for the season wherever Almanac's map reaches, so the far land meets the land near you without a seam of colour. Sand, dirt, stone, wood, spruce forests and the deserts and badlands are left as the far mod drew them.
- **Ore sparkle motion** (Lighting page, Glint section, right under Glint on ores and crystals, also in Sodium's Video Settings): what makes the sparkles on ores and crystals twinkle, worded like Water sparkle motion. **Gentle** (the default): they twinkle slowly by themselves and stay as they are while you look around or walk. **Still**: the sparkles shift only as you move, as they did in 0.9.9, now slowly, and now and then one flares by itself. Amethyst, diamond and emerald blocks follow it too. Greyed out while Glint on ores and crystals is off.

### Changed
- **Almanac 0.1.3 support** (Almanac 0.1.2 still works): with Almanac 0.1.3 on the server, far snow forms in patches over the same time as the snow near you does (Almanac 0.1.3 builds new snow up over its thaw time instead of laying it at once), and leaving and joining a world, or coming back from the Nether, part way through a thaw or a snowfall picks the far land's change up where it is, the same for every player, instead of jumping to its end. LiteLights asks Almanac 0.1.3 itself what falls where, rather than working it out from Almanac's rules. Almanac older than 0.1.2 is no longer accepted: the game says so at startup.
- **More snowflakes:** snow falls about half as thick again at every Weather density and particle amount, with Enhanced and Vanilla+ alike, and blizzards (thunder where it snows) show about 1.7 times the flakes they did. Blizzards had been held back by the particle limit and now show every flake they ask for; the limit for weather particles is higher at every setting, so a thunderstorm now gets all the rain it asks for too (about a fifth more drops, more at the highest settings). Snowflakes no longer fill part of the view as big pale squares when one drifts right past your eyes: they fade out within the last block or two. Snow mist, the storm fog, the Mist field, sandstorms and ordinary rain are unchanged.
- **Ore and crystal sparkles are about ten times calmer:** a sparkle now takes a couple of seconds to come and go, and each one flares by itself every 20 to 50 seconds instead of every 2 to 5. With Still, moving the view swaps the sparkles a tenth as fast. They still stop with the pause screen.

### Fixed
- **Sandstorms in summer deserts with Almanac:** while it rains elsewhere, a desert or badlands in its dry season (spring to fall) now has its sandstorm, and a haboob in a thunderstorm, with Almanac on your game or only on the server (Almanac 0.1.2 or later). Plains, beaches and oceans in their dry mid summer get the darker sky but never sand.
- **Weather follows the seasons with a seasons mod.** With Almanac, LiteLights drew rain over snowy plains in winter and a sandstorm over a desert's winter rain, because it asked each biome for its all-year climate. Rain and snow, their mist and splashes, weather on glass, puddles, rainbows, storm and snow fog, blizzards, sandstorms, drifting sand, the desert's heat shimmer, snowy leaves and the aurora's strength now follow the season and the region: snow in winter plains, rain in a winter desert and no sandstorm there, rain on snowy plains in summer. This works with Almanac on your game or only on the server, and with other seasons mods that change vanilla's own rain and snow (such as Serene Seasons and Fabric Seasons, which haven't been tested). Without a seasons mod nothing changes.

## 0.9.9+26.3

### Added
- **Falling leaves on the wind** (Particles page, Falling leaves, on): falling leaves now ride LiteLights' wind, the same one the rain and the swaying grass follow. On a calm day they fall nearly straight down with their gentle sway; when the wind picks up, and in storms, more of them let go, in gusts you can see roll through the trees, and they are carried sideways. Cherry petals drift with the wind instead of always the same way. Spruce trees, which never dropped any, now drop leaves in their own colour too, and so do modded trees built on plain leaves. The extra leaves follow your particle amount. With the Falling Leaves mod installed, LiteLights leaves falling leaves to it. Idea from Falling Leaves by Fourmisain.
- **Leaves under trees** (Vegetation page, Forest floor, on): the small leaves that float on water near trees now lie on the ground under and around trees too, on grass, dirt, podzol, moss and paths, coloured like the tree above them: green under an oak, pink under a cherry, a few of them yellowing or brown. Ground that already has leaf litter, snow, sand, water or a roof over it is left as it is. It has its own switch; leaves on water keep theirs (Water page, Floating leaves).
- **Puddles** (Weather page, Weather details; on by default): puddles form on open ground in the rain, as thin sheets of water like the film the ocean waves leave on the beach, in the colour of your Water colours setting, catching the sky, with small rings where the drops land. They lie in the same low patches every time, on grass, dirt, paths, stone, gravel, bricks, planks and the like, never under a roof, an overhang or a tree, and never on sand, snow or farmland. They show within the first minute of rain and are full after two and a half, bigger and sooner in a thunderstorm; after the rain they stay for a minute, then shrink from their edges and dry up over about four. None form where it snows or never rains. Joining a world in the rain, they are already there. The weather preview shows a rain's puddles at once.
- **Rainbows** (Weather page, Sky events; on by default): now and then, when rain or a thunderstorm clears during the day, a rainbow appears opposite the sun, with a fainter second bow outside it and a darker band between, grows in, stays a couple of minutes and fades. It is likelier after a thunderstorm; about a third of the rains that clear by day bring one you can see. Like real ones, they show best in the morning and late afternoon: with the sun high, most of the bow is below the horizon. Everyone on the world sees the same rainbow at the same time. Behind clouds, not in the Nether or the End, and not where it snows or never rains. The Sky event preview has a Rainbow too (it previews noon with it). Idea by AppleNButter (You Must Have The Rain).
- **Snowy leaves and ground** (Weather page, Weather details; on by default): in biomes where it snows, the leaves of trees open to the sky frost over while it snows: the brighter parts of the leaves turn white first, on the tops of the leaf blocks, then down their sides, with the gaps between the leaves left as they are, like snow caught in the canopy. Spruce and other conifers hold more snow than oak and birch, and the leaves under the top of a tree take less. The bare grass and dirt under the trees, where vanilla leaves no snow, takes a light, patchy dusting, thinner near the trunk; it covers the leaves under trees there. The snow builds up over the first couple of minutes of snowfall, stays for half a day after, and thaws over about ten minutes of a long dry spell. None under roofs, outside snowy biomes or in the Nether and the End. The weather preview's Snow shows it at once on any trees. Idea by IMB11 (Snow).
- **Shore water** (Water page, with the Ocean waves rows after Shore run-up, also in Sodium's Video Settings): how the water the ocean waves run up the beach looks. **Water** is the clear sheet of sea water it has always been (the default, so nothing changes unless you pick another). **Foam** turns it into foam all the way up the sand and all the way back, thinning into patches as it drains. **Foam in, water out** runs up as foam and, as the wave turns to slide back, the foam clears over a fraction of a second into the clear sheet, which drains as before. The foam follows Wave foam's thickness, stays on the wet sand the wave has reached and costs nothing measurable.
- **Lightning in the clouds** (Weather page, Storms; on by default): in a thunderstorm, flashes flicker inside LiteLights' clouds, lighting a patch of both cloud layers from within, often twice or three times in quick succession and now and then crawling across the sky as they flicker. Most come with no bolt at all, and the far ones glow low over the horizon. Each flash lights the fog, the storm haze, the sky and the land a little, from its direction, and vanilla's own bolts light the clouds above them. The flashes are worked out from the world's seed and the game time, so everyone on a world sees the same flash at the same moment. With vanilla's **Hide Lightning Flashes** on (Accessibility), nothing brightens the screen or the land and only a faint glow is left in the clouds. Idea by comedy (Squall).
- **Branching lightning** (Weather page, Storms; on by default): vanilla's lightning bolts are drawn as jagged strikes from the cloud base to the ground, with forks that thin and fade, a bright core and a soft glow, flaring at each strike and dimming between strikes. Same place and timing as vanilla's bolt, but seen up to 256 blocks away (vanilla's stop at 64) and no longer hidden when its foot is behind a hill; off draws vanilla's. Idea by Moth_SKW (Tempestra).
- **Swaying lanterns** (Vegetation page, Sway, on): hanging lanterns swing gently in LiteLights' wind, barely on a still day, harder and gustier in rain and thunderstorms, each a little out of step with its neighbours. A lantern on a chain swings with its whole chain from the top, so the two never come apart, and a long chain swings slower and wider than a short one. Soul and copper lanterns and modded lanterns swing too; standing lanterns stay put. Hanging signs swing with their text, on ceilings, on chains and on walls, and loose chain ends sway. The light stays where the lantern hangs. It works on Sodium and without it, also on Macs, and stops on the pause screen. Idea by Rilith (Swinging Lanterns).
- **Heat shimmer** (Lighting page, on by default): the air wavers gently over lava, fire, lit campfires, furnaces and magma blocks, and over open desert and badlands ground around noon in clear weather. It is strongest just above the heat and fades a few blocks up, with slow rising ripples; over a Nether lava sea it shows most. Nothing past about 48 blocks, and never on your hand or the HUD. It stops with the pause screen. Idea from Lava Particles | More's heat waves.
- **Glint on ores and crystals** (Lighting page, Glint section, on by default): the ore in ore blocks twinkles in its own colour (gold, diamond cyan, emerald green, redstone red, lapis blue, copper, iron, a faint grey-white for coal, white quartz, Nether gold) while the rock around it stays as it is. It needs no sunlight: the sparkles catch a light from your side and flare now and then on their own, so ores are easier to spot in a dark cave, and they show from most angles. Amethyst (blocks, budding amethyst, clusters and buds) and diamond and emerald blocks sparkle too, more sparsely. Only the faces you can see sparkle, and it fades out from about 24 to 48 blocks. Which part of a texture is ore is worked out from your resource packs each time they load, so it follows a pack's own ores; modded ores in the `c:ores` tag drawn on stone, deepslate or netherrack count too. The Ground glint sliders tune it.

### Changed
- **Two more recommended mods:** Visuality by PinkGoosik and Subtle Effects by MincraftEinstein, for more small particle details alongside LiteLights'. They're listed on the About page (with whether they're installed), in Getting started, on the Particles page and in the credits.
- **Glint on sand and stone no longer covers ores,** which have their own row now; it is unchanged otherwise and stays off by default.
- **A dimmer aurora over spruce forests:** the dappled forest, taigas and other spruce and pine forests too mild for snow now get the aurora too, at about half the strength it has over snowy land (as a taiga already had). The old growth pine taiga goes up from a quarter to half; modded biomes in the Conventional coniferous tag count as well.

### Fixed
- **The aurora fades in and out at biome boundaries** instead of vanishing the moment you step out of a cold biome: how strongly it shows now follows the land around you, changing over about 30 blocks either side of the boundary, and eases over a few seconds, so flying or teleporting across fades too.
- **Ocean waves go round the corners of blocks.** The water running up over a low island or beach stopped short of each outer corner, leaving a small dry triangle on every corner, and in inner corners the surf and the wash up the sand fell short or came out weaker. The waves, their foam and the wet sheet now follow the blocks' outline round outer and inner corners just as they do along a straight edge, on islands, stepped beaches and beside walls. Straight shores look as before.

## 0.9.8+26.3

### Added
- **A rare big meteor on meteor shower nights:** now and then (about once in two or three shower nights) a meteor twice the size of the others crosses the sky, slower and with a trail three times as long, its hot white head fading into red or blue. The Meteor shower preview shows one every twenty seconds or so.
- **First-time setup:** the first time the game starts with LiteLights, a small panel over the title screen asks how powerful your computer is: Integrated graphics / Old computer, New non-gaming PC, Older or budget gaming PC, or Top of the line gaming PC. Point at an answer to see who it's for, with example processors and graphics cards. Each answer sets LiteLights' quality and distance settings to suit (shadow detail and reach, far shadows, clouds, sunbeam quality, reflection detail, anti-aliasing, particle and weather amounts and distances, and a few more); colours and other looks stay as they are. The large **Use the creator's recommended** button keeps LiteLights' own defaults, and so does closing the panel. The lowest answer keeps every effect, each at its lightest; the top one turns nearly everything up as far as it goes, except Mist style, which stays Mist field. It is asked once. To ask again, use **Run first-time setup again** on the General page.
- **Calculate distance** (Shadows page, under Reach, also in Sodium's Video Settings; only while Voxy or Distant Horizons is installed): sets Reach to your render distance in blocks (render distance 12 gives 192 blocks), which is where the far terrain begins, so the sharp shadows nearby fade into the far terrain's shadows right there and the two read as one set. A longer Reach left a ring of far terrain just past the loaded land with no shadows at all; a shorter one ends the sharp shadows early. Press it again after changing the render distance. Reach goes up to 512 blocks, so past 32 chunks it stops there.

### Changed
- **New defaults** (for new installs; see Upgrading): the sky's colours are Computed (was Vanilla); grass, plants and leaves sway (was still); water colours are Enhanced (was Vanilla); clouds have two layers (was one); rain, snow and sandstorms have Light fog, while thunderstorms, blizzards and haboobs keep Normal; Hide shimmer on outlined items is on; Foam motion is Drifting (was Stationary) and Ocean waves is on (was off), and neither is marked Experimental any more; Shadow reach is 192 blocks (was 256).
- **The Mist field lies on the land and reaches further.** The mist, dust and haze layer now follows the ground wherever you look instead of lying as one flat sheet at the height of the ground you stand on: it fills valleys, climbs hills, gathers thicker and higher in hollows, rises in among trees and in slow, drifting banks, and no longer lags behind while you sprint over uneven land. It no longer switches off when you fly more than about 24 blocks up: from the air you look down on the mist lying in the land. It reaches more than twice as far (about 110 blocks, was 48) and fades smoothly into the fog and haze in the distance. Rooms and caves stay clear as before. It costs a little more on the graphics card (under a third of a millisecond at 1080p on a fast card) and a little on the processor while it is drawn.
- **3D puffs and Classic billboards keep up when you sprint or fly:** the faster you move, the more of the mist and dust is spawned ahead of you, and flying high the mist below spreads wider instead of stopping. Standing still nothing changes.
- **Heavy storms look heavier.** Thunderstorms, blizzards and haboobs used to read calmer than their light versions, because their thicker fog and mist hid the rain, snow and sand. The storm fog and the Mist field now stay thinner in the first dozen blocks or so around you while the distance closes in as before, so the storm's own particles show in front of it; mist the fog already hides no longer draws a pale band over the distance. A blizzard's flakes are a little larger, a shade greyer against the white-out and gather closer around you, and thunderstorm rain falls harder.
- **Much less dust in calm deserts:** with no sandstorm or haboob, the drifting sand, the wind's grit, the low dust drifts and the dust specks in a desert's open sun are cut to about a fifth of what they were. Sandstorms and haboobs are unchanged.
- **A quarter less everyday dust:** dust specks (in sunbeams, by windows, in caves) and the drifting sand and grit outside deserts spawn 25 % less.
- **More vibrant sunsets and sunrises with Computed sky colours,** and no more brown at the end: a little more saturated and warmer while the sun is low, then, as it goes down, an afterglow of deep reds, magentas and purples along the horizon fading up into a clear twilight blue, with clouds catching the pink from below, instead of an orange that dimmed into brown before night. Sunrise does the same in reverse. Noon and night look as before, and so do the Vanilla colours.
- **Sunbeams reach as far as the sun's shadows** (the Shadow reach, 192 blocks by default) instead of stopping at 72 blocks, and fade out gently with distance, so walking toward a beam it grows nearer instead of a wall of light sliding along ahead of you. They cost a little more on the graphics card (about 0.02 ms at the default Medium quality and 0.1 ms at Ultra, at 1080p on a fast card).
- **Wakes:** boats leave a little less foam again (about a fifth less at full speed, a tenth to a fifth less when slower) and players swimming a little more (about a quarter more at a surface swim, a little more when sprint-swimming). The waves themselves are unchanged.
- **Distant fireworks are smaller, quieter and come with pauses.** The bursts are about 60 % of their old size, with smaller sparks and flash. Instead of a burst almost every second, a fireworks night now sends one up every 4 to 12 seconds or so, usually alone, now and then a quick pair or three: about 9 a minute instead of 45. Every player on the world still sees the same show, at the same moments. The far-off bang is about a third as loud. The settings preview is a little busier (a burst every few seconds) and still shows its first burst half a second after you choose it.
- **Meteor showers look like falling stars.** A meteor shower night (still one night in five, the same nights as before) now fills the sky with the falling stars' streaks: about 27 a minute across the whole sky, on top of the night's own falling stars. The radiant showers and the green fireballs are gone. The Meteor showers setting, its place on the Weather page and the Meteor shower preview stay as they were, and so does your saved setting; Falling stars hasn't changed.
- **A more natural aurora.** The curtains fold in broad, uneven sweeps instead of rows of small, regular humps along their lower edge, and the lower edge and the rays are a little softer. It is just as bright overall.

### Fixed
- **The water running up the beach comes with the wave** (Ocean waves): it starts up the sand as the front of the wave's foam reaches the waterline and runs up with it, then slides back after it, instead of following a beat behind the foam. At every Shore run-up and in storms.
- **The aurora and distant fireworks no longer bob with the camera.** With View Bobbing on they moved against the stars and the sun with every step, as the sun did before 0.1.3; now they stay put with the rest of the sky. Falling stars and meteor showers were already steady.

### Upgrading
- **Your saved settings don't change.** The new defaults only apply to a fresh install, and to a setting your `litelights.json` doesn't have yet. LiteLights writes every setting into that file, so if you played an earlier version you keep exactly what you had, old defaults included; nothing is migrated or overwritten. To try the new defaults, change those settings yourself, or use Reset on their rows.
- The first-time setup isn't shown to players upgrading, since they already have a settings file. It can be run from the General page at any time.

## 0.9.7+26.3

### Added
- **Shader loop safety caps, aimed at the Mac freeze:** the few loops in LiteLights' shaders whose length comes from data sent each frame (water and ice reflections, and the blur of enchantment outlines on items in the world) now stop at a fixed limit well above anything a setting asks for. If that data ever arrives corrupted, which the game's renderer can let happen on drivers without persistent mapping such as Apple's OpenGL, a shader can no longer loop until the graphics driver gives up. Nothing looks different and nothing gets slower. This isn't confirmed to fix the freeze on the friend's M4 Max, and it froze there with reflections off too, so it most likely isn't the whole story. The caps are on by default, with a switch on the General page under Compatibility (Shader loop safety caps), also in Sodium's Video Settings; we do not recommend disabling them. Changing it reloads resources once you close the settings. The log's "shaders ready" line now says whether the caps are on.
- **Burn marks has its own switch** on the Particles page, beside Ember veins (also on Sodium's Particles page). It is on by default and, like Ember veins, needs Enhanced fire. Before, the soot came and went with Enhanced fire itself.
- **Mac troubleshooting switches:** for tracking down the freeze on some Macs, the General page's Compatibility section ends with a "Mac troubleshooting" group (also in Sodium's Video Settings). "Use vanilla terrain shading" draws blocks with vanilla's own shading, as if LiteLights' block shaders weren't there; seven more switches each leave one part of those shaders out: water, lava and ice surfaces; caustics and shore swash; weather on glass; shadows and light on blocks; glow, glint and night tone on blocks; fog on blocks; and sway. They are for finding which part a Mac's graphics driver can't build, and players whose game runs should leave them alone: by default every part is in and nothing looks or runs differently. A change reloads resources once you close the settings, and the log's "shaders ready" line now ends with what the shaders left out ("all terrain parts in" by default). The README has the steps to follow on a Mac.
- **Shore run-up** (Water page, with Ocean waves): how far the waves run up the beach after they break, from 1 block (the run-up so far, and the default) to 2 blocks, in quarter blocks. It sets a fair day's run-up; rough seas still run further, up to about three blocks in a thunderstorm, as before. The water never runs over a wall, up a step or onto low ground behind a sea wall. Synced with Sodium's Water page; greyed out while Ocean waves is off.
- **Wave foam** (Water page, with Ocean waves): the ocean waves' foam thinner or thicker, from 25 % to 200 % (100 %, the look so far, is the default): the breaking crests, the whitecaps, the band of surf and the foam on the water running up the beach. Edge foam and the foam on wakes keep their own width. Synced with Sodium's Water page; greyed out while Ocean waves is off.
- **Foam only against blocks** (Water page, with Edge foam, on by default): edge foam now lines the water only where a block stands beside it, a shore, a wall or an island. Thin flowing water that simply runs out on flat ground, such as a spring spreading over a shelf or the fringe of a pool, no longer gets pale foam lines along its edges. Turn it off for the edge foam as before. Synced with Sodium's Water page; greyed out while Edge foam is off.
- **3D puffs** (Mist style): the drifting puffs of rain and snow mist, sandstorm and haboob dust, Nether ash haze and End mist can be drawn as rounded clouds instead of the flat pictures turned to face you that they used to be: each one a rounded cloud with real depth, worked out for every pixel. They melt into the ground and walls they touch instead of being cut off by a hard line, leave no line where they cross water, keep still as you turn and look around, fade in and out where they are instead of popping up, look right from above, and you can walk or fly through one without it sliding past or vanishing. Their edges break up into wisps that drift with the wind, the puffs gather into thicker and thinner patches instead of one even sheet, and each one takes the wind a little differently. Storms read the same at a glance: the colours and how much air the haze fills are matched to before. They cost more to draw than the old flat puffs in heavy rain and blizzards, where there are hundreds of large ones (a few milliseconds a frame at 1080p on a fast card; sandstorms cost about the same as before). Mist style also has **Classic billboards**, the old puffs, which now also fade into what they touch and no longer roll with the camera.

### Changed
- **Shadows and weather keep up with `/time set` and fast time:** after a jump in the time of day (`/time set`, `/time add`) the sun's shadows are redrawn in one frame and snap to the new sun, instead of being redrawn over a few frames and gliding in with Gliding shadows. While time races (`/tick rate` above 20, `/tick sprint`) they are redrawn every time the sun moves, and frost, snow and sand on glass, the storm fog and the sunbeams' thunder fade move on in game time, so they keep up. Sky colours and colour grading already follow the time at once. In normal play nothing changes.
- **Far shadows default to Advanced** (was Screen space): far shadows on Voxy's and Distant Horizons' land, and past the shadow distance, come from the loaded land instead of only what's on screen. New installs start at Advanced; a settings file that already holds Screen space or Off keeps it.
- **Ocean waves seen from high up or far off:** the open sea's swell no longer shows regular stripes. The swell now rises and falls in patches that drift with the wind, like gusts across grass or cloud shadows, with calmer stretches and higher groups between them, and its crests wander a little so no two run straight and parallel for long. Waves too small to see from where you are fade out instead of beating against the screen's pixels into stripes, and the pixel-art steps of the swell's light and foam give way to their average where a texel is smaller than a pixel. Close up the sea looks as it did. Ocean waves stays Experimental and off by default.
- **Foam and waves as one surface:** a passing wave's light and shading now lie over the foam, the surf's and the edge foam alike, instead of the foam pasting over the wave.
- **Textured foam:** the waves, their foam, edge foam and the foam on wakes have a faint pixel-art grain on the 16-per-block grid, so they no longer read as flat colour.
- **The water running up the beach** takes the sea's own colour: the Water colours palette you chose (Vanilla, Enhanced or Natural) and the biome's water tint, instead of one fixed blue-green.
- **Wakes:** a boat's foam trail and foam patches are about a fifth smaller (its waves are unchanged), and swimming leaves a clear wake: a player swimming at the surface now makes a small V with some foam, and sprint-swimming a larger one, still well under a boat's. Wake strength still scales them all.
- **Glint has four sliders instead of one:** on the Lighting page's Glint section (and Sodium's Lighting page), Glint softness is replaced by Water glint softness and Water glint intensity, and Ground glint softness and Ground glint intensity, where "ground" is everything else that glints: ice and snow, metal and glass, sand and stone. Glint under water follows the water sliders. Each starts at 50%. Water at 50% looks as the old Glint softness did at 80%, as bright as before; ground at 50% is the old 0% softness, small sharp sparkles, at half the old brightness. Each slider has room both ways: water goes from the old sharpest to softer than the old slider went, ground from crisper than anything before (rarer, sharper sparkles, and smaller ones with pixel-locked glint off) to the old softest, and both intensities from none to twice their default.
- **Mist and haze are now a Mist field by default** (new setting: Weather, Rain and snow, Mist style; also in Sodium's Video Settings). Instead of separate flat puffs, one low, rolling layer of mist hugs the ground, drawn along with the fog: rain and snow mist, sandstorm and haboob dust, the Nether's ash haze in basalt deltas and the End's mist over the islands. It drifts with the wind, gathers thick in some places and thins in others, stays out of rooms and caves, and is lit and fogged like the puffs it replaces. In heavy rain and blizzards it is the lightest of the three styles on the graphics card (about half a millisecond at 1080p on a fast card).

### Fixed
- **Ember veins could be hidden under the soot** on the blocks right next to a fire: the top of the block a fire burns on, and the wall a fire clings to. Which of the two was drawn last changed from one game start to the next, so in some games the soot covered the veins there. The soot is now always laid first and the veins glow over it. Improved Transparency made no difference either way.
- **Burn marks and ember veins were drawn over the flames** of fire burning against a wall: the flames there stand a hundredth of a pixel out from the block, and the soot and the veins lay further out. Both now lie on the block face itself, under the flames, with Improved Transparency on or off, with Sodium and without. The fire looks as before.
- **Frost, snow and sand on windows could darken the glass** where the glass is partly see-through: stained and tinted glass, glass drawn blended (Improved Transparency), and the half-clear pixels along a window's frame that mipmaps and resource packs make (Continuity's connected glass keeps its clear pixels black). The colour of the clear part, never meant to be seen, was mixed into the weather and darkened it, with a dark fringe where the weather thins out. The weather is now laid over the glass as one layer over another, so it covers or lightens the glass as intended. Ordinary clear glass looks as before.
- **Everything stands still while the game is paused.** Water, waves and foam, wakes, caustics, sway, glint sparkles, the sky's events and the aurora, fog drift, the storm fog's easing and weather on glass kept moving behind the pause menu in singleplayer. They now freeze and carry on from where they stopped when the game resumes. Multiplayer never pauses, so nothing changes there.
- **The player cast screen-space far shadows:** in third person, with Far shadows on Screen space and the sun low behind and to one side, the player's own body and held item threw a shadow over the far land. The player is now left out of the trace; other mobs are unchanged. Advanced, the default, never had this.
- **Screen space far shadows could look as if the sun cast a shadow:** the land at the very edge of the render distance, which the distance fade turns the colour of the sky (brightest round a low sun), was taken as something that blocks the sun. Only land that still reads as land casts far shadows now.
- **The last row of a settings page could be nearly impossible to click** when its description was long: pointing at it made the description box under the list grow, the list moved the row up out from under the pointer, and the row kept jumping away. Pointing at a row never moves it now. The box grows only as far as the room below the row it describes, and a description that doesn't fit there scrolls in the box. Move the pointer into the box to read it in full: the box grows and the row stays just above it. The list also scrolls a little further than before, so a page's last row can always be brought up clear of the largest box. Docked, full screen and in small windows.
- **Foam on and around ice:** ice is no longer treated as a shore. No edge foam lines an ice sheet or an ice roof over water, no surf breaks against it, and the water running up the beach no longer draws on ice or reaches the beach behind an ice sheet.

### Upgrading
- Every saved setting carries over. The new switches start at their defaults: the loop caps, Burn marks, Foam only against blocks and every terrain part on, vanilla terrain shading off. Shore run-up and Wave foam start at today's look.
- **A Glint softness you changed carries over to Water glint softness**, at the place on the new slider that looks the same (your 80% becomes the new 50%, 40% becomes 25%, 100% becomes 64%). If you never changed it (15%), you get the new defaults. The other three glint sliders start at 50%. The old value stays in litelights.json, and the file is backed up first as `litelights.json.schema2.bak`.

## 0.9.6+26.3

### Added
- **Start-up notes in the log, for the Mac freeze:** LiteLights now writes about ten lines starting "LiteLights:" between start-up and the first frames of a world: the graphics driver, how long the shaders took, and each step of the first world frame (the sun shadow map, the post pipelines, LiteLights' set-up, drawing the level, the mob shadow map, the post chain) with its time. Each comes once per game session (the shader line once per resource reload), and nothing is written per frame. If one frame takes over 10 s in that time, one warning names the step and shows where the game is stuck. A log from a game that freezes now says how far it got (see Known limitations in the README).

### Changed
- **Faster:** LiteLights makes about a quarter less garbage for Java to clean up, most of it while chunks load: shadow meshes reuse their memory, and each chunk section is copied once per frame instead of up to seven times. Nothing looks or behaves differently. On a fast graphics card frame times stay the same; slower processors keep the saving.

## 0.9.5+26.3

### Compatibility
- **Older Fabric versions:** LiteLights now needs Fabric Loader 0.19.3 or newer (was 0.19.5) and Fabric API 0.160.5 or newer (was 0.166.0). 0.160.5 is the first Fabric API for the 26.3 release, and every Fabric API for 26.3 needs Loader 0.19.3 itself, so these are as low as 26.3 allows. LiteLights is now built against them, and the oldest pair passed the in-game checks.
- **OpenGL 4.1 (macOS):** everything LiteLights draws was checked against OpenGL 4.1 core, the newest macOS has. Every shader reaches the driver as plain GLSL 3.30 with no extensions, and nothing LiteLights calls needs more than 4.1. The full game checks passed on a Linux driver made to look like a Mac's (GL 4.1, the missing extensions taken away, no clip control, Apple's depth workaround on). This build hasn't been tried on a real Mac. 0.1.7 froze on one (an M4 Max) as the world appeared, with nothing in its log; these checks found no cause for that, so it may still happen (see Known limitations in the README).
- Sway on the vanilla renderer (without Sodium) still needs OpenGL 4.6's draw parameters, which macOS never has; its row now says so plainly: "Needs OpenGL 4.6 (draw parameters) or Sodium". With Sodium, sway works on OpenGL 4.1.

### Fixed
- **False shadows on drivers without persistent mapping** (macOS's OpenGL 4.1 among them): blocky dark patches could appear on the ground and on water and stay until the next shadow redraw. The game's fallback for such drivers can hand a draw another draw's data, and the shadow map kept the wrong result. LiteLights now waits for the GPU after drawing shadow casters on those drivers, only in the few frames of each shadow redraw. Other drivers draw exactly as before.
- **A failing effect could flood the log.** An effect that failed after its own check each frame (the water scene copy is the one seen) was cleared by the next frame's skipped run, so it failed again at "attempt 1" every other frame with a full stack trace: over 100,000 errors in five minutes, a log of hundreds of megabytes and a slow game. A success reported while an effect waits to retry no longer clears its failure, water's scene copy counts as the success it is, and the waits grow again as intended (5 s, 10 s, 20 s, up to 5 min).
- The water scene copy no longer breaks for good if only its second texture failed to allocate.
- Far water on Voxy checks that the driver has the OpenGL 4.3 and 4.5 functions it calls before calling them; without them it finds the sea by its height, as when Voxy's pass can't be read.

### Upgrading
- Nothing in the settings changes: every saved setting carries over.

## 0.9.0+26.3

The first public release, on GitHub. The mod is the same as 0.1.8+26.3; only the version changed. Every saved setting carries over.

## 0.1.8+26.3

### New
- **Wakes** (Water page, its own Wakes section, on by default): boats and swimmers leave wakes behind them. A boat at speed draws a V of crests that spread out behind it, cross other wakes, bounce off the shore and islands and fade over a few seconds, with churned foam along its trail; a turning boat leaves a curling trail, and its paddles send out small rings. Players and mobs swimming at the surface leave a smaller V, and anything falling into the water (players, mobs, items, arrows) sends out a ring. A fast boat throws spray from its bow (it follows the Particles amount). The wake tilts the reflections and the sun's glare and lights its crests on the 16-per-block grid, with pixel-art foam, in the style of the edge foam and Ocean waves. Drawn within about 30 blocks of you. **Wake strength** (25 to 200 %) and **Foam on wakes** go with it. Synced with Sodium's Water page. With Wakes (or Wakes Reforged) installed, the rows say "Handled by Wakes" and LiteLights' wakes step aside. Wake idea by Goby56 (Wakes).

### Licence
- **LiteLights is now MIT licensed** (it was All Rights Reserved), the overlays module included. `LICENSE` holds the MIT text and ships in the jar's `META-INF` beside `CREDITS.md`, and `fabric.mod.json` says `MIT`.
- `LICENSE` also has a Third-party content section for the few things that aren't THENATHE's own: the core shaders in `shaders/core/` (modified from Minecraft's, still Mojang's and not covered by the MIT grant), the soft rain splash sprites and the mod icon (both from vanilla's textures, used as free use), Big Water's CC0 textures and Dave Hoskins' "Hash without Sine".
- Dave Hoskins' full MIT copyright and permission notice now sits above his three hash functions in `shaders/include/noise.glsl`, as his licence asks.
- Nothing changes in game, and every saved setting carries over.

### Fixed
- **Deep water with Improved Transparency** no longer shows a faint purple tint. Seen from above, deep water over a pale bottom (sand, dirt, white blocks) let the bottom show through too strongly in red, most with the Natural and Enhanced palettes and in the 0.1.7 release too. It now looks the same as with classic transparency, at any depth, day and night, with or without Large water textures, on Sodium and the vanilla renderer.
- **Enchantment outlines in first person with Punchy!** (and other first-person animation mods that draw their own arm and held items). Punchy! holds items in third-person poses in place of vanilla's hand, which the first-person outline didn't count as held, so items in hand had no outline at all. The outline now follows Punchy!'s items through swings, sprinting and idle animations, in both hands. Without such a mod nothing changes. Punchy! is listed under Works with on the About page.

## 0.1.7+26.3

### Upgrading
- Every saved setting carries over from 0.1.6. The Weather page was regrouped and Polar lights renamed, but every setting keeps its id, so nothing on that page is reset or migrated. The new storm rows start at Normal and Follow density, which look exactly like 0.1.6.
- Overlay settings carry over. Masonry blocks that still had 0.1.6's default, Receive only, move to the new Bricks style (the brick and tile blocks only; smooth, cut and polished stone keep receiving only). A masonry block you set to anything else, or added yourself, stays as you set it. The cracked bricks and tiles, the nether, red nether, quartz and resin bricks join the Masonry group as Bricks.
- Rain on glass (Drops or Streaks) is gone with the shader-drawn drops. A saved choice still loads; the value stays in the settings file, unread. Every other setting carries over.

### New
- **Bricks edge style** (overlays module) for brick and tile blocks: the overlay is cut out of the block's own texture along its mortar lines, so whole bricks reach into the neighbour in a stepped, running-bond edge, some courses one brick further than others. The brick size is read from each texture (a resource pack's own bricks are followed); vanilla's courses are a quarter or half a block high, and a texture whose pattern can't be read uses the nearer of the two. It's the default for brick and tile masonry and can be picked per block in the hierarchy editor.
  - Brick and tile blocks of one group merge into each other both ways (stone bricks and bricks, deepslate bricks and tiles) and spill onto the group's smooth, cut and polished blocks.
  - Where brick masonry meets rock (stone, deepslate, blackstone, netherrack, end stone, sandstone, terracotta and the rest of the rock groups), the bricks merge into the rock instead of the rock spilling over them, so a wall looks built into the stone around it. Grass, soil, sand and snow still spill onto bricks.
- **Fog and cloud particles for each storm** (Weather page, Storms): Rain, Thunderstorm, Snow, Blizzard, Sandstorm and Haboob each have their own two rows under a sub-heading with the storm's icon.
  - **Fog density:** Light, Normal (the default, the fog as before), Dense or Very dense. The denser levels close the view in much further, in the storm's own colour: grey-blue in rain, darker in a thunderstorm, white in snow and blizzards, sand-coloured in sandstorms and haboobs. Very dense is a true white-out or brown-out.
  - **Cloud particles:** Follow density (the default, as thick as Weather density says) or Off, which leaves out the storm's large soft particles (the mist puffs of rain, thunderstorms, snow and blizzards, the dust clouds of sandstorms and haboobs) and keeps its raindrops, snowflakes and sand grains. Turning them off doesn't thicken the fog.
  - Mist in rain and snow stays: it is still the switch for all of the mist in rain and snow (the thicker haze, the mist along the ground and the puffs), and the four mist rows under Storms need it on. Sandstorm and Haboob rows need Sandstorms. With Immersive Storms installed, the Sandstorm and Haboob fog rows say "Handled by Immersive Storms"; with Particle Rain or Immersive Storms, their cloud rows say which mod draws the sandstorms.
- **Falling stars** in the settings screen's sky event preview, after Distant fireworks.
- **Ocean waves** (Water page, Experimental, off by default): long, gentle swell lines roll across the sea in the direction the wind blows. Within about twenty blocks of the shore the waves turn to come straight in, as real waves do, sharpen, break into a band of foam that rushes in, and run a little way up the beach as a thin sheet of water and foam before sliding back, leaving the sand dark for a moment. It works on sand, gravel, stone or any other shore at the water's level. The swell's shape tilts the reflections and the sun's glitter, so it reads as the surface moving. Rain makes the sea rougher and faster, thunderstorms roughest, with whitecaps out at sea and surf breaking further out; a still dawn is nearly calm. Only oceans and other large open water get waves: ponds and rivers stay calm, and so does flowing water (Streams Reflowing's currents too). Drawn in the shader on the 16-per-block grid; the water itself doesn't move. Synced with Sodium's Water page.

### Changed
- Overlays no longer draw a lone corner where a softer block touches only at a diagonal. Bands and the corners where two bands meet are unchanged.
- **The Weather page is regrouped:** Rain and snow (Rain and snow, Weather density, Weather distance, Spread or fill, Mist in rain and snow), Storms (Storm atmosphere, then the six storms), Weather details (Rain drips, Wall streaks, Drifting sand, Sandstorms), Weather on glass, and Sky events. Sodium's Video Settings has the same groups, a group per storm ("Storms: Rain" and so on).
- **"Thunder sandstorm" is now "Haboob"** in the weather preview and the new storm rows. Hover over it for a word on the name.
- **"Polar lights" is now "Aurora borealis"**, in the Weather page and the sky event preview.
- **Rain on glass is the wall streaks now.** The drops, runners and trails drawn on glass are gone, and the wall streaks that run down stone and brick walls in the rain run down glass blocks and panes too, half as often again as on a wall, on both faces of free-standing glass and on a pane's centred faces. A window under its roof stays dry inside. They follow the Wall streaks row; with Particle Rain installed its streaks take over as before, and with Weather Glass installed the streaks leave glass to it. Rain drips are unchanged.
- **Frost, snow and sand gather along the edges of each window.** A window is all the glass joined in one plane (blocks of any colour side by side, or panes that connect), not each block, with or without Continuity's connected glass. The band is thin on a single block and wider on larger windows, up to about ten pixels at 16x, and fills in the corners in a rounded curve. Frost grows from the corners first; snow lies twice as deep along the bottom and piles higher where there is ground or a ledge below; sand is a little deeper at the bottom. Flat tops still fill with snow and sand. The stuck snowflakes, sand specks and the light rime over the middle of a pane are gone.
- **Snow and sand on glass have texture and stay outside.** Snow and sand along a window's edges are drawn in the snow and sand blocks' own pixels (a resource pack's too), fixed to the glass: snow a shade cool, bluer toward its inner edge, with the odd sparkling pixel, and sand grainy, with lighter and darker grains, a broken inner edge and loose grains just past it. They land only on the side of the glass that is outdoors: the outside of a window, also under an eave, awning or porch roof up to three blocks deep, and both sides of free-standing glass. The inside of a room gets none of its own; from inside you see the snow on the outside through the glass. Frost now keeps to the outdoor side by the same rule: thinner under an eave or a porch roof, on both sides of free-standing glass, none on the inside of a room, where you see the outside's frost through the glass instead. How fast it grows is unchanged, and glass with water against it still gets none. Frost is now crystalline: slightly uneven pixels, the odd brighter crystal, and feathery diagonal crystals growing in from its inner edge. Frost and sand bands are a little thinner than snow's (about a fifth thinner than before), still fuller in the corners.
- **A grander aurora.** The aurora is now several tall curtains of light hanging where a real one would, a few hundred kilometres to the north between about 100 and 300 km up: arcs low along the horizon, nearer bands standing high, and on strong nights bands overhead whose rays meet near the top of the sky. The curtains fold back and forth, brightest where a fold turns edge-on, are made of fine vertical rays gathered into bundles, drift and ripple slowly, and now and then a brightening runs along a band. Colours follow photographs of strong displays: a magenta lower fringe, a touch of yellow-green where it meets the green, the green body fading upward, and faint red-violet tops. Brighter than before, still a soft glow that the stars shine through.
- **Meteor showers are easier to see:** more meteors (about 27 a minute instead of 19), brighter, wider, with trails nearly twice as long and a bright head; one in ten is a fireball with a green head. Showers come one night in five instead of one in seven.
- **Distant fireworks are easier to see:** bigger bursts with more and larger sparks, longer trails, a bigger flash and a soft glow in the burst's colour, a little higher over the horizon. Fireworks nights come one in six instead of one in ten, and the show runs a little later into the night.
- **Falling stars are more common and brighter:** every night now has some (about 2.5 a minute), and busy nights (two in five) about 5 a minute; before, only two nights in five had any, about 3.3 a minute. Streaks are brighter, a little wider and longer.

### Fixed
- **Overlays beside LambdaBetterGrass follow what it draws on each side.** Where it draws a grass, podzol or mycelium side with the block's top on a slope, sand, stone, diorite and other sides beside it now get a band of that top only, with no strip of dirt, and so do connected podzol and mycelium sides beside grass; dirt, coarse dirt and other soil beside it get the grass's fringe over their top corners, as a grass block's side shows. Its partial blends in fancy mode are left as it draws them, and spread nothing. Sides it changed never get the grass's own dirt-and-fringe band, but moss, pale moss and snow still spread over them, blended or not. Grass it draws snowy under a fern or short grass among snow no longer spreads green, and no grass step continues below a blended corner. Its mode and better layers switch are followed as they change, with no reload. Without LambdaBetterGrass, or with it off, the overlays are exactly as before. With plain overlays (and exported packs) only the moss and snow change applies: Continuity's own method can't tell what a neighbouring side looks like.
- Overlays on a face drawn in two layers, such as a grass block's side, were emitted twice; they are drawn once now.
- **Overlays no longer vanish with Sodium's block face culling.** On Sodium 0.9.2, Continuity's overlays (grass spilling onto sand, and the like) on blocks with an open side could disappear for a whole chunk section at once, usually from about 20 blocks away, and come back when you moved or turned block face culling off. That's a bug in Sodium 0.9.2 (fixed in its 0.9.3 betas) that files those overlays under the wrong side of the block. LiteLights now files each overlay under the side it's drawn on. Nothing extra is drawn, and there is nothing to set: the fix runs by itself on Sodium 0.9.2 with Continuity installed. The new **Compatibility** section at the end of the General page shows it as **Overlay face culling fix**, marked Temporary: Active where it runs, otherwise Not needed with the reason (no Sodium, no Continuity, or a Sodium that is already fixed), or Switched off if Sodium's internals ever don't match or the fix hits an error.
- **Crash with Wakes and Improved Transparency.** With Wakes 1.4.1 installed and Improved Transparency on, the game crashed a few seconds after a boat or a swimmer made a wake near you ("Close the existing render pass before creating a new one!"). Wakes draws its wakes with render types that have no Improved Transparency pipelines, which vanilla 26.3 can't draw in its transparency passes. LiteLights' entity shadows no longer ask for those pipelines, and the wakes are now drawn after the transparency passes, as they would be with Improved Transparency off, so they show and nothing crashes. This also stops the same crash in vanilla's own passes, which happened with Wakes and Improved Transparency even without LiteLights. General's Compatibility section shows this as **Wakes transparency fix**, marked Temporary: Active while Wakes is installed, Not needed without it, and Switched off if the wakes' pass ever fails (the wakes then stay hidden instead of crashing). There is nothing to set.
- A LiteLights effect that fails while drawing now only switches itself off and tries again a few seconds later, as it was meant to: before, a failure in the middle of a draw could leave the game's rendering in a broken state and crash the game on the next frame. Its settings row shows the problem and a Retry button meanwhile.
- The far-off bang of distant fireworks was never heard: it was played too far away for its own volume. It now sounds from the burst's direction, at about half the volume of a near one.
- The settings screen's sky event preview showed its event where tonight's schedule put it, often behind you or low behind the trees, so meteors and fireworks could look as if nothing happened. A previewed event now shows straight away in the part of the sky you're looking at (beside the docked panel), and also while it really rains.

### Testing
- New QA modes `wakes17`, `failpass17` and `crash17-costs` sail boats with Wakes 1.4.1 under Improved Transparency, force a failure inside the entity shadow pass to check the game goes on and the feature comes back, and time the wakes' extra pass (within noise).
- New sky QA modes (`sky17-*`) take before and after pictures of the aurora, meteors, fireworks and falling stars, press every sky event preview choice, listen for the far-off bangs and time the aurora's GPU cost (about 0.04 ms, up from 0.01 ms).

## 0.1.6+26.3

### Upgrading
- Every saved setting carries over from 0.1.5, with nothing reset or migrated. The new options start at their defaults, and Foam motion starts at Stationary, the foam as before.
- Breath on glass was only in 0.1.6 test builds and was never released. A settings file from such a build still loads; the value stays in the file, unread.

### New
- **Weather on glass** (Weather page, on by default; idea by duffopuffo, Weather Glass): rain lands on the outside of glass blocks and panes, stained ones included, gathers into drops that now and then run down and leave a wet trail, and dries about 30 seconds after the rain stops. Glass under a one-block overhang gets a little wet, the inside of a window stays dry, and from inside you see the drops on the outside, where they really are. The drops are a few pixels to a block in the colour of the rain that falls (vanilla's rain blue under Vanilla and Vanilla+, LiteLights' paler rain under Enhanced), fixed to the glass, and running drops leave an unbroken trail like a rain streak, so the glass still reads as clear.
  - **Rain on glass:** Drops (default) or Streaks, thin trickles running down like falling rain.
  - **Glass weather detail:** 16x (default, vanilla's pixel size) or 32x.
  - **Frost and snow on glass** (on): where it is cold enough to snow, frost grows in from the glass's frame (with Continuity's connected glass, from the frame of the whole window), snowflakes stick, and in snowfall snow piles up along the bottom outside wherever there is ground or a ledge below.
  - **Dust on glass** (on): after a sandstorm, sand settles on windows in deserts, and red sand in the badlands, until rain washes it off.
  - Weather on glass costs nothing while no glass near you is wet, frosted, snowy or dusty. It works with every Rain and snow setting, Vanilla included. With Weather Glass installed, LiteLights' weather on glass steps aside and its rows say "Handled by Weather Glass".
- **Rain drips** (Weather page, on; drip and streak ideas by pigcart, Particle Rain): water drips from wet roof edges, ledges and leaves and splashes where it lands, and keeps dripping for a while after the rain, tapering off as things dry. They stay with Particle Rain installed, which has no drips.
- **Wall streaks** (Weather page, on): where rain hits a wall of stone, bricks, concrete and the like, short streaks of water run down it, more on the side the wind drives the rain against. With Particle Rain installed its own water streaks take over and the row says so. Like rain drips, they work with every Rain and snow setting, Vanilla included, and need particles on.
- **Foam motion** (Water page, Experimental): Stationary (the default, foam as before) or Drifting, where foam on flowing water (streams, rapids, the water below a waterfall) slowly travels downstream with the current, faster where the water runs faster, and the foam where a waterfall lands trails a little way downstream. Foam on still water, and where the foam lies along the waterline, stay as they are. It follows the game's own flow, so Streams Reflowing's currents carry it too.
- Weather Glass is listed under Works with on the About page, and Weather Glass and Particle Rain are on the Credits page.

### Changed
- Continuity's connected glass now counts as glass for LiteLights everywhere (glint on metal and glass, weather on glass).
- **Softer rain splashes:** under Vanilla+ and Enhanced, vanilla's saturated blue rain splashes are drawn as LiteLights' soft splashes: the same shapes, a little smaller and see-through, tinted to the rain (vanilla's rain blue under Vanilla+, where they stay more opaque so they read against the ground, LiteLights' paler rain under Enhanced). Under Vanilla, and while Particle Rain draws the rain, vanilla's splashes stay as they are.

### Testing
- The test tools (not part of the mod) now resend the test lab's chunks once their light is done, so the first views of a test session no longer show the lab partly dark. New checks cover weather on glass, drips and streaks in each Rain and snow mode, the soft splashes, and foam motion.

## 0.1.5+26.3

### Upgrading
- **Jump splash** is now a choice: a saved Off stays Off, and On becomes Advanced, the new default. The settings file moves to schema 2 (a copy of the old file is kept beside it).
- **Glint on land** is replaced by a switch per material; its old value stays in the settings file but is no longer read, so the new defaults apply: glint on water, ice and snow, metal and glass, and not on sand and stone.
- Every other setting carries over from 0.1.4, including the pixel lock switches that moved to other pages.

### New
- **Jump splash: Off, Basic or Advanced** (Water page, default Advanced). Basic is the old splash. Advanced throws a pixel-style square ring of water-blue and white that spreads from exactly where you land, and water that shoots up and falls back, both larger for harder landings. With Wakes installed, only your own splash is LiteLights' as before.
- **Water colours: Enhanced** (Water page, between Vanilla and Natural; Vanilla stays the default): Natural's colour, depth and light over the water texture's own pixels. It uses the texture actually drawn, so a resource pack's water, Big Water's and Streams Reflowing's keep their look; LiteLights' large water textures only stand in for vanilla's own water there.
- **Glint by material** (Lighting page): Glint on water, on ice and snow, and on metal and glass (on), and on sand and stone (off; when on, only a rare, tiny glimmer with the sun low). **Water sparkle motion**: Still (sparkles shift only as you move), Gentle (default, they also drift slowly with the waves) or Lively.
- **Preview buttons for weather and sky events.** The settings screen's footer now has three buttons, each stepping through its choices with a click: time of day (Dawn, Noon, Dusk, Night), weather (Rain, Thunderstorm, Snow, Blizzard, Sandstorm, Thunder sandstorm, on any biome) and a sky event (Aurora, Meteor shower, Distant fireworks, which bring the night with them). They only change what LiteLights draws: your world's time and weather stay as they are, no real rain or thunder starts, and everything goes back when the screen closes.
- **Tone curve** (Colour Grading page): Vanilla-friendly (the default, as before), ACES-style, AgX-style or Hable filmic. Works with grading off too.
- **Grade templates** (Colour Grading page): fill the grade sliders in one click with LiteLights default, Film print, Portra-style, Teal & orange, Bleach bypass, Technicolor-style, Golden hour or Neutral, for all four times of day or the whole-day grade. Nothing locks: move any slider afterwards and the row says Your own.
- **Biome haze tint** (Fog page): from a neutral haze in every biome (0 %) to each biome's own colour, such as the desert's orange (100 %, the default).
- **Sunset glow** (Fog page): how much the haze warms and glows toward a low sun, from none to twice the built-in look.
- **Getting started** at the top of the General page: what LiteLights is, four mods that go well with it, and a few tips.
- **Weather distance** (Weather page): how far around you rain, snow and blowing sand reach, Near (the usual distance, default), Medium, Far or Very far. **Spread or fill** beside it: Spread keeps the same amount and spreads it over the wider area, Fill keeps it as thick as at Near all the way out, which draws more and can lower your frame rate.
- **Particle distance** (Particles page): the same steps and the same Spread or fill choice for fireflies, dust specks, pollen and spores, and the Nether's and the End's floating particles.
- **Enchantment outlines on held weapons and items in third person and in other players' and mobs' hands** (up to 64 blocks away). Dropped items and item frames still have none.
- **Trim-coloured outlines** (Outlines page, on by default): enchanted armour with a trim glows in the trim material's colour, piece by piece, also for trims from mods and data packs. Untrimmed armour and weapons keep the glow colour.
- **Hide shimmer on outlined items** (Outlines page, off by default): hides the game's enchantment shimmer on the items and armour that get an outline; the outline stays.
- **TAA is ready** (no longer Experimental or Coming soon): Anti-aliasing on the General page offers Off, FXAA or TAA. TAA blends each frame with the last few, which calms shimmering on distant detail and thin edges and keeps block textures crisp. Nothing seen through water or glass doubles while you turn or move, mobs and particles don't leave trails, and moving pictures keep most of their detail. It works with Voxy and Distant Horizons, on OpenGL and Vulkan, with Improved Transparency, view bobbing, the time-of-day preview, screenshots and window resizing. It costs about 0.16 ms a frame at 1920x1080 on a fast graphics card (Medium).

### Changed
- **Shade shows on water from every angle.** A shaded patch of water now reflects a dimmer, cooler sky and no sun, the same way shade darkens land (Darkness and Extra darkness included), so shade no longer nearly vanishes when you look across the water from near its surface. Reflections of trees and buildings keep their own light. Ice and the water on far terrain do the same.
- **Glint reworked:** water's sparkles follow where you look from and drift slowly with the waves, each fading in and out over about a third of a second, instead of flickering white static across the whole lake; far water gets a soft sheen around the sun's reflection instead of tiny dots; no material glints on faces turned away from the sun.
- **Streams Reflowing:** while its waterfall spray is on, LiteLights' waterfall mist, foam and droplets step aside (the white falling water and the foam where it lands stay). It is listed under Works with on the About page.
- The water surface's pixel lock follows the water texture's own pixels, also for resource packs with 32 or more pixels to a block.
- The pixel lock switches moved to the pages of the effects they lock: shadows to Shadows, caustics and the water surface to Water, glint and sunbeams to Lighting. The Pixel lock master switch stays on General. Your settings carry over.
- In the docked settings panel, Experimental settings now show a small flask tag (its tooltip says Experimental) where the full word doesn't fit.
- **Fewer fireflies:** about half as many on a warm night, and Sparse keeps more of them than of the other particles, so Full no longer swarms.
- Weather density's row says "Handled by Particle Rain and Immersive Storms" when both are installed, since they then draw everything it would thicken.
- Blizzards and sandstorms are lighter on the graphics card: mist, dust clouds and snowflakes are drawn only as large as their picture (about half the pixels they used to ask for), and puffs the storm fog hides completely aren't drawn.
- Outlines in the world (worn armour, items held in third person) are as thick as the first-person outline would look from that far away, so distant ones are thin instead of as wide as the one in your hand.

### Fixed
- A held sword or other item no longer looks see-through in front of lava, fire, glowstone and other glowing blocks: their glow stays behind it.
- Ember veins disappear the moment their block burns away or is broken, instead of glowing in empty air for a few seconds; they still fade slowly on a block that is left when its fire goes out.
- **Shore foam only where water meets a solid block at the waterline.** It no longer traces the outline of overhangs, docks, bridges, roofs or branches above the water; the water under them is water, and foam shows where it really meets a wall or a post. Far edge foam follows the same rule.
- Sky events (polar lights, meteors, far-off fireworks) no longer get painted over by the sky with Computed sky colours.

### Testing
- The test tools (not part of the mod) run a release's checks faster and the same way every time: one pre-generated test world, several checks in one game launch, shared shader caches, and one command for the seven standard mod setups, with extra Sodium beta runs when the beta or the code that steps aside for other mods changed, and a search for the mod that makes a setup fail.

## 0.1.4+26.3

### Upgrading
- **Settings renamed in LiteLights' own wording**, in the settings file and often on screen too. On screen, for example: Light rays are now Sunbeams, Water reflections Reflections on water, Shore foam Edge foam, Boost Extra darkness, Sky style Sky colours (Vanilla or Computed), Distance Reach, Resolution Detail (Fastest, Fast, Sharp, Sharpest, Ultra; was Potato, Low, Medium, High), Shadow mode Light model (Relit or Shadows only), Weather visuals Rain and snow (Vanilla, Vanilla+ for the old Enhanced, or Enhanced for the old Custom, still the default), and particle Amount Density (Full, Sparse, Off). Another 26 renamed settings, the colour grade's sliders among them, keep their labels and only have new ids in `config/litelights.json`. The full list is in the README.
- **Upgrading keeps every setting that wasn't renamed. A renamed setting starts at its default** and isn't carried over: its old value stays in `config/litelights.json` under the old name but is no longer read.
- Because of the renames, the new defaults apply to anyone upgrading: shadow Detail Sharpest (was Low, now called Fast), Colour grading By time of day (a gentle orange-and-blue grade at dawn and dusk), and the new Weather density at Medium.

### New
- **Shadow detail Ultra** (8192, about 530 MB of video memory) for graphics cards with memory to spare. If a card can't hold the chosen detail, a smaller one is used and the Shadows page says so.
- **Shadow offset** (Shadows page, Experimental): Contact, Detailed, Balanced (default, the old look) or Clean, trading the shadows of small things at the ground against speckles on slopes.
- **Sunbeam quality** (Lighting page): Low, Medium (default), High or Ultra. Sunbeams no longer smear or halo across leaves and edges, even at Low.
- **Far water by translucency:** water on Voxy's and Distant Horizons' far terrain is found by what they draw over the ground in their translucent pass, not by sea level, so lakes and rivers at any height get the far water look. Distant stained glass or ice can count as water. If the far mod changes so the pass can't be read, the sea is found by its height as before.
- **Three Experimental far water extras** (Water page, all off by default): **Far caustics** on the bottom of shallow far water, **Far depth colour** (far water darkens and takes on its tint with depth, like the water nearby) and **Far edge foam** along far shores. Each is its own switch; with all three off nothing of theirs runs.
- **Ember veins** (Particles page, under Enhanced fire, on by default): wood, leaves, wool and other burnable blocks joined to a fire glow with slowly pulsing orange cracks, most often next to the fire and rarely four blocks away, and fade a few seconds after the fire goes out. They glow through the real bloom.
- **Weather density** (Weather page): Light (the old amount), Medium (default, twice as many rain drops, snowflakes and grains of blowing sand), Heavy or Dense. Mist, dust clouds and snow and sand fog only thicken a little. Rain and snow follow it with Enhanced rain and snow; blowing sand always does.
- **Enchantment outlines on worn armour** (Outlines page, On worn armour, on by default): enchanted armour worn by you in third person, other players and mobs within 64 blocks. A **Diffusion** slider goes from a crisp line to twice as soft (50 % is the old look).
- **About page:** a status overview of every mod LiteLights works with, recommends or can't run beside (installed version, what LiteLights does with it, a Modrinth link when it's missing), and a View the credits button in place of the credit text.
- Settings rows can carry a small tag such as "Experimental" beside the cost badge.

### Changed
- **Extra darkness** (was Boost) now reaches nearly black shadows in full sun at 100 %. 0 % looks as before, and torches and other block light stay as bright.
- Vanilla's round shadow under mobs and players is hidden while LiteLights draws their real shadows. "Mob and player shadows" is now called Creature shadows.
- Dawn and dusk no longer turn brownish: cleaner haze, low-sun light and a later night tone, plus the new default colour grade by time of day (set any slider back to neutral by hand).
- **Fire:** smoke lasts about twice as long, leaning and spreading as it rises and thinning out instead of stacking into a column; with many fires, smoke and embers share the fire particles fairly. Fire's own fake glow (the soft warm halo around flames and campfires) is gone; fire glows through the real bloom alone. Burn marks only lie on the full, solid face under a fire (or the wall it clings to), exactly covering it: never in the air, on plants, carpets, snow layers, slabs or leaves, never over an edge. A mark goes the moment its block is removed, and fades slowly after its fire goes out.
- **Weather:** rain, snow and blowing sand now fill the whole circle around you, not mostly the view. Sandstorms blow much faster, their grains streaking past, and fill the air above and around you instead of mostly skimming the ground. Distant snowflakes melt into a blizzard's air.
- The Credits page's entries wrap and grow to fit at every GUI scale and window size, and the description box under the settings list grows to fit the whole description (scrolling only past a maximum height).
- The Dynamic Overlays credit is removed everywhere; Continuity (Pepper_Bell) is still credited for drawing the overlays. Dave Hoskins' "Hash without Sine" (MIT) is credited in the noise shader and CREDITS.md.

### Fixed
- Grass, flower and fern shadows now sit under their plants instead of a fraction of a block to the side.
- The settings page follows option changes at once: rows that show only for a choice (Edit time of day under By time of day) appear and go, and sub-switches grey out, whether the change comes from the page, a reset or Sodium's Video Settings. Before, the row only appeared after opening and closing a dropdown.
- Sunbeams, above and under water, fade out slowly as thunder builds (storms, blizzards, sandstorms) over about 25 seconds and come back as slowly after it clears, instead of popping.
- Shore foam no longer draws a straight line (sometimes with a right-angle corner) across open water about 100 to 130 blocks away, where the water's column map ends. Foam only ever draws against land that is really there, and foam, floating leaves and caustics fade out at the map's edge instead of stopping in a line.
- Rain, snow and blowing sand no longer look thin for a moment after turning quickly.
- Blizzards show their snowflakes again: their mist no longer uses up the room the flakes need.
### Compatibility
- Big Water 1.2.0 doesn't run on Sodium 0.9.3-beta.5 (Big Water calls a Sodium method the beta renamed; this happens without LiteLights too). Use Sodium 0.9.2 with Big Water. The About page says so on Big Water's line.

## 0.1.3+26.3

### Fixed
- The sun, moon, stars, the Realistic sky and the light rays no longer jump about while walking with View Bobbing on. Water reflections and glints follow the bobbing view too, so a tight glint no longer flickers with each step.
- With Voxy, trees, leaves and plants near the border of the loaded land no longer turn the colour of the fog: LiteLights' own land was being hazed a second time as if it were Voxy's.
- Overlays: grass spilling onto a block's side no longer shows a few pixels of bright default green in dark biomes; every overlay from a tinted source takes the biome's colour.

Upgrading from 0.1.2 or earlier keeps every setting.

## 0.1.2+26.3

### Fixed
- With Voxy, a dark band stood along the border where LiteLights' land meets Voxy's sea, with Far terrain on or off: LiteLights' deep-water look (darker and less see-through with depth) ended at the border against Voxy's lighter, see-through water. LiteLights' water now hands over to Voxy's look over the last part of its own land.
- Shore foam no longer draws along the edge of the loaded land, where water meets chunks that aren't loaded (it showed as a thin bright line at the border, and at the render distance's edge without far-terrain mods).
- Water on far terrain no longer darkens Voxy's far sea (the near water now matches Voxy's instead); it keeps the sky and land reflections and the sun's glint.

## 0.1.1+26.3

### New
- **Far terrain** (Fog page, on): Voxy's and Distant Horizons' far terrain gets LiteLights' haze with biome colour and height falloff, ground mist, storm fog, End tint, light model and night tone, so it meets the nearby land without a seam in haze or brightness. Distant Horizons' own fog steps aside while LiteLights' applies.
- **Far shadows** (Shadows page): Off, Screen space (default) or Advanced (heavy). Shadows past the shadow distance, on LiteLights' own far land and on Voxy's and Distant Horizons' terrain. Screen space finds hills that are on screen; Advanced also finds off-screen ones, such as a mountain behind you, from an 8 MB map of the loaded land's heights.
- **Water on far terrain** (Water page, on): the sea on Voxy's and Distant Horizons' terrain gets LiteLights' depth colour (Voxy) and sky reflections with the sun's glint.

### Fixed
- With Sodium, newly loaded chunks fade in again under LiteLights' fog, using Sodium's own fade timing.
- Newly loaded chunks fade in from the colour LiteLights' fog fades the land into, on the vanilla renderer too, instead of from vanilla's fog colour.
- On the vanilla renderer, crops at the edge of a run of crop sprites in the texture atlas sway evenly (their mirrored faces read the wrong sprite).

### Compatibility
- Voxy 0.2.20-beta and Distant Horizons 3.3.4 are supported; both turn LiteLights' far-terrain work off with a reason on the Far terrain row if they change underneath it.

Upgrading from 0.1.0 keeps every setting; the three new options start at their defaults.

## 0.1.0+26.3

First release.
