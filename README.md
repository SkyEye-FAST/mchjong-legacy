# MChjong Legacy

MChjong Legacy brings mahjong tables to **Minecraft 1.12.2** on
[Cleanroom](https://github.com/CleanroomMC/Cleanroom) with **Java 25**.

Put the same [Legacy JAR](https://github.com/SkyEye-FAST/mchjong-legacy/releases)
in the `mods` folder on the server and every client. Legacy shares the
`mchjong` mod ID with MChjong and uses its own network protocol.
See the [Legacy changelog](CHANGELOG.md) for version changes.

Legacy uses the rules engine from [MChjong 0.14.1][upstream]. The linked upstream
guides explain shared gameplay and data formats.

## Start a match

Craft an automatic mahjong table with this 3 x 3 recipe. Planks, iron ingots
and redstone dust accept Forge ore dictionary equivalents.

| Left | Middle | Right |
| --- | --- | --- |
| Green wool | Green wool | Green wool |
| Wooden planks | Dispenser | Wooden planks |
| Iron ingot | Redstone dust | Iron ingot |

An automatic table comes equipped. To make a manual table, put three green wool
blocks above three planks and add a plank in each bottom corner. Craft a
mahjong box with three planks across the top and bottom and a chest between
two bone blocks in the middle. Combine a bone and an ink sac to make three dice.
Insert the box and at least two dice by right-clicking the manual table
(Taiwanese and Hong Kong mahjong need three). Sneak and right-click an idle
table with an empty hand to change its equipment. The [shared table guide][table]
covers tile-set requirements and the match monitor.

Right-click an equipped table to join. If you join without a stool, close
the interface to step away.

The host chooses a variant from the left sidebar and edits rules under
**Match Settings > Match Rules**. Start with **Assign Seats and Continue**
on an automatic table or **Draw Winds and Continue** on a manual table.
See the [shared room setup][rooms] for presets, invitations and seat assignment.

## Play and calculate

See the shared [view and table controls][playing] and [Free Play rules][free-play].
Legacy saves personal settings in `config/mchjong/client.cfg`.

To craft the Mahjong Calculator, place a redstone torch between two iron ingots,
with a glass pane above it and redstone dust below it. Right-click with the
calculator. Use **Hand Tiles** and **Win Conditions**, and enter the winning
tile last. During a scored match, carry the item and select **Open in Calculator**
after the host enables **Convenience Hints**. In Free Play, carry the item
and deselect your tiles to open the calculator from the table actions. You
can also open visible winning hands from hand results and replays.

## Replays and server settings

In Legacy replays, **V** switches between flat and immersive playback. See
[replay controls, exports and privacy][replays] and
[statistics and leaderboards][statistics] for the shared features.

See the shared [world settings][world-settings], [table debug operations][debug]
and [external Riichi bot setup][bots]. In Legacy, commands that target a table
take coordinates as separate `<x> <y> <z>` arguments.

Legacy uses the shared [preset ZIP][presets] and [scoring award][awards] formats.
Players can opt in to server presets for the current connection under
**Personal Settings > Presets**.

## Optional mods

- **JEI or Had Enough Items:** Browse Legacy recipes and equipment instructions.
- **Patchouli:** Adds the Mahjong Table Guide. The built-in guide is in
  **Personal Settings**.
- **The One Probe:** See the table variant, occupied seats and missing equipment
  on an idle manual table.
- **Touhou Little Maid:** Have a maid you own sit within four blocks of the
  table. Choose the variant first, then use **Invite Player > Invite Maid**
  before assigning seats.

Create machine recipes and Ponder tutorials are available in supported
[modern MChjong builds][upstream].

## Build and prepare a release candidate

Use JDK 25 and run `./gradlew build` (Windows: `gradlew.bat build`).
Run `./gradlew runClient` for a development client; add `-PwithHei` to include
Had Enough Items.

The `rules` project compiles the embedded engine from the pinned MChjong
source ZIP. `unpackEngine` also extracts the shared table scene and layout
code, which Legacy adapts to Minecraft 1.12.2. To update the pin, set
`engine_revision` to a public upstream commit and `engine_sha256` to the
SHA-256 of its source ZIP. Check the engine dependency versions and the
shared documentation links against that revision.

From a clean checkout, run `./gradlew clean build '-Pmod_version=0.1.0'`
(Windows: `.\gradlew.bat clean build '-Pmod_version=0.1.0'`). This leaves the
development version unchanged. Verify that
`build/libs/mchjong-legacy-0.1.0.jar` loads on both a Cleanroom client and
server. Distribute that reobfuscated JAR. The `-mcp` JAR is for development.

Code is licensed under [Apache License 2.0](LICENSE). See [NOTICE.md](NOTICE.md)
for artwork and rule references.

[upstream]: https://github.com/SkyEye-FAST/mchjong/tree/0.14.1
[table]: https://github.com/SkyEye-FAST/mchjong/blob/0.14.1/README.md#preparing-a-mahjong-table
[rooms]: https://github.com/SkyEye-FAST/mchjong/blob/0.14.1/README.md#starting-a-match
[playing]: https://github.com/SkyEye-FAST/mchjong/blob/0.14.1/README.md#playing-and-leaving-the-table
[free-play]: https://github.com/SkyEye-FAST/mchjong/blob/0.14.1/README.md#free-play
[replays]: https://github.com/SkyEye-FAST/mchjong/blob/0.14.1/README.md#replays
[statistics]: https://github.com/SkyEye-FAST/mchjong/blob/0.14.1/README.md#statistics-and-leaderboards
[world-settings]: https://github.com/SkyEye-FAST/mchjong/blob/0.14.1/README.md#rooms-and-server-settings
[debug]: https://github.com/SkyEye-FAST/mchjong/blob/0.14.1/README.md#table-debug-commands
[bots]: https://github.com/SkyEye-FAST/mchjong/blob/0.14.1/README.md#external-computer-opponents
[presets]: https://github.com/SkyEye-FAST/mchjong/blob/0.14.1/docs/ASSETS.md#preset-zips
[awards]: https://github.com/SkyEye-FAST/mchjong/blob/0.14.1/docs/ASSETS.md#custom-scoring-awards
