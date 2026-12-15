# MChjong Legacy

Play mahjong in Minecraft 1.12.2 with [Cleanroom](https://github.com/CleanroomMC/Cleanroom)
and Java 25. Standard Forge 1.12.2 and Java 8 are not supported. Install the
same MChjong Legacy JAR on the server and every client.
The mod ID is `mchjong`. The JAR includes the rules engine from
[MChjong](https://github.com/SkyEye-FAST/mchjong).

## Start a match

Craft an automatic mahjong table in a crafting table. Each row below corresponds
to one row of the crafting grid. Planks, iron ingots and redstone dust accept
Forge ore dictionary equivalents.

| Left | Middle | Right |
| --- | --- | --- |
| Green wool | Green wool | Green wool |
| Wooden planks | Dispenser | Wooden planks |
| Iron ingot | Redstone dust | Iron ingot |

For a manual table, put three green wool blocks above three planks and add a
plank in each bottom corner. Craft a mahjong box with three planks across the
top and bottom and a chest between two bone blocks in the middle. Combine a
bone and an ink sac to make three dice.

Right-click the manual table to insert the box and at least two dice. Taiwanese
and Hong Kong mahjong require three dice. Sneak and right-click an idle table with an empty
hand to change the equipment. An automatic table comes fully equipped.

New tables need a clear 3 x 3 area and solid support under the center.
Place stools two blocks from the table center on the participating sides.
Right-click a stool to sit and open the table. Tables without stools still
support the original right-click interaction. The first player hosts the room.
Scroll the list on the left to choose a variant.

1. Open **Match Settings** and select **Match Rules**. Choose a preset and
   adjust its options, then select **Apply Rules**. Escape discards your draft.
   For three-player Riichi, leave the fourth seat empty and change the player
   count before assigning seats. MCR and Zung Jung use fixed rules.
   Use **Rule Templates** to save up to 24 named drafts per editable variant
   on this client. Loading a template replaces the draft. The room keeps its
   current settings until the host selects **Apply Rules**.
2. Set the time per decision and the reserve per hand under **Time Control**.
   Manual tables can also advance idle actions when time runs out. Riichi
   hosts can change hand visibility and open hands.
3. Open **Room Members**. Use **Invite Player** to send an invitation in chat.
   Recipients can accept within six blocks of the table for one minute.
   The host can transfer ownership, remove players, add a bot to a specific
   seat or use **Fill Empty Seats**. Select a Riichi bot to change its difficulty.
4. Once the table is full, select **Assign Seats and Continue** on an automatic
   table or **Draw Winds and Continue** on a manual table. On a manual table,
   each player picks a wind tile. After seat assignment, every human player
   selects **Ready**. Follow the prompts to roll the dice, deal and draw.

### Prepare physical equipment

Use the portable mahjong box to fill, print and organize a set. Physical
sets must match in material, back color and face design. A printed set can
be recolored or returned to its original backs. Automatic tables can
enable **Physical Payments** in their storage. Install a box magazine to
expand storage from two to four boxes, then enable **Alternate Boxes** to
use the next compatible set for each hand and shorten its deal.

## Choose a view

Matches open in **Seated View**. In first person, right-drag to look around,
or hold Shift and right-drag to pan. Scroll to move closer or farther away.
Hold Shift and scroll to adjust the camera height. Open **Settings** to set
your preferred distance and height or reset the view direction.

Press **V** or use the top-right view button to switch to **Immersive View**.
Your hand moves to the foreground. In **Settings**, choose **Facing You**
to move scores from the centre display to the player cards. Press **V** again
to return to your seat. View preferences are saved in `config/mchjong/client.cfg`.

Click a tile in your hand to discard it, or use the left and right arrows to select a legal
discard and press Enter. Press X to pass when available. Escape clears the
selection first. Use the arrow to see further choices when they do not fit. When seated on a stool, closing the interface leaves you seated; use sneak
to stand. If you joined a table directly without a stool, closing the
interface steps away. Return to the same table to resume. An unattended
match pauses and eventually expires. Breaking the table removes the match.

## Play without a referee

Select **Free Play** in the lobby, then open **Match Settings** to choose equipment.
Choose a three-player or four-player preset before filling the seats. Every
seat needs a human player. Agree on the rules and scoring with the other
players. Free play does not enforce turns, calculate scores or record replays.

On a manual table, shuffle and build each side of the wall. Pick up and roll
the dice, then click a stack to break the wall or use **Break Wall** to use
the dice total. **Deal Tiles** gives each player a starting hand.

Select one tile to discard it or two to four to make a meld. You can also
move with the left and right arrows, press Space to select or deselect a tile
and press Enter to discard a single selected tile. Take the last
discard into your hand before including it in a meld. Use the arrows for
other actions, including revealing your hand and flipping a wall tile.
Undoing the last move and collecting the tiles require agreement from the
other seated players.

Open **Scoring Drawers** to pay another seat. Select a denomination, adjust
the quantity and choose **Pay** beside the recipient. Riichi tables also
accept 1,000-point sticks in the centre. Any seated player can collect
them one at a time. Other presets use scoring cards and display the change
from the initial 500 points. The table supplies the kit for the match.
Balances survive a world reload and reset when the match ends.

## Calculate a hand

Place a redstone torch between two iron ingots, with a glass pane above the
torch and redstone dust below it. Right-click with the Mahjong Calculator.
Choose the variant and rules before entering tiles. Changing either clears
the hand. Left-click to cycle forward and right-click to cycle backward.

Use **Hand Tiles** to choose what to add. For a chow, select the lowest tile.
For a pung or kong, select one tile of that kind. Click an entered tile to
remove it or its entire meld. Use **Win Conditions** to set the seat, winning
method and other circumstances.

Enter the winning tile last. Before adding it, hover over an improving tile
or wait to see how many copies remain. After adding it, check each seat's
point change or hover over a discard choice to see how it affects the hand.
Calculations never change table scores.

To check a hand while playing, ask the host to enable **Convenience Hints**
in the lobby before starting a scored match. This setting is off by default.
Carry a Mahjong Calculator in your inventory or off hand and select **Open
in Calculator** at the table. The calculator uses your hand, the table rules
and the visible tiles to count remaining copies. The match clock keeps
running. Select **Load Current Hand** to replace your edits with the latest
position, or press Escape to return to your seat.

In Free Play, carry a calculator and deselect any selected tiles to find
**Open in Calculator** among the table actions. No host setting is required.
The calculator uses the equipment preset and treats a final tile taken from
another player's river as a discard win. If the hand contains an unfinished
meld or unexposed flowers that cannot be scored, enter the tiles manually.

On the hand results screen, **Open in Calculator** lets you review the
winning hands available to your seat, even with hints disabled and without
the item. Click the seat name to switch winners. In Taiwanese mahjong only
the winner receives the winning circumstances at the table. Other players
can review the archived hand in a replay.

## Review completed hands

Select **Replays** in the lobby or enter `/mchjong replays` in chat outside a
match. Returning from the replay list keeps your lobby seat. Search by player
name or replay ID, filter by variant or match status and switch between newest
and oldest first. Hover over a finished match to see ranks and scores. Select a match
to see every player's tiles and scores. Press Space to play or pause, use the
left and right arrows to step through the hand, or click the timeline to jump.
Use `[` and `]` to switch hands. The view controls switch between flat and
immersive playback, show the wall, and select a completed hand. At the hand's
last recorded step, press `H` to switch between the table and the settlement
summary. The action caption follows the archived event. Escape backs out of
the current page.

At the last step, select **Open in Calculator** to inspect a winning hand
under its recorded rules. If several players won, click the seat name to
cycle through their hands. Edits apply only to the selected calculation.
Press Escape to return to the same replay step.

The server saves completed hands under `data/mchjong/replays` in the world
directory. Only participants can open their own 200 most recent matches.
Hands still in play never appear in the archive. Deleting a server replay
removes it from your list without removing another participant's access.

Select **Export Replay JSON** to save a native replay. Compatible Riichi
matches can also be exported as Tenhou JSON. The **Local Exports** source
opens native JSON files under `replays/mchjong` in the client game directory,
even without a connection to the original server. Native exports include
concealed hands; review what you are sharing before sending one.

Open **Profile** in the lobby, or run `/mchjong profile [player]`, to review
recorded results. Use `/mchjong leaderboard [variant] [players]` to compare
match counts, placement, win rates and the highest-scoring wins. Placement
and rate rankings require a sufficient sample. The server stores player
summaries in `data/mchjong/statistics`; changing the replay setting does
not disable statistics for future rated matches.

## Read a table with redstone

Place a **Match Monitor** below the center of a mahjong table, or sneak and
right-click a table with it and then place it within 32 blocks in the same
dimension. Right-click the placed monitor to select its redstone output,
seat and comparator reading. A comparator can report the occupied seats
or the share of the wall left to draw. The monitor reads public table
state only; it does not reveal hands.

## Manage a world

Operators can use `/mchjong world` to inspect server-wide settings, including
invitations, computer opponents, hints, custom rules, replays and experience
rewards. After editing `<world>/config/mchjong-world.toml`, use
`/mchjong world reload` to apply the changes.

In a test world, operators can use `/mchjong debug status`, set a seed or
wall scenario with `/mchjong debug seed` and `/mchjong debug rig`, or start a
bot-only match with `/mchjong debug botmatch`. Debug matches do not award
experience or contribute to advancements or public statistics.

### External Riichi opponents

To opt in, run a compatible bot service and create
`config/mchjong/bot-service.json` in the Minecraft server directory:

```json
{"endpoint": "http://127.0.0.1:8791", "timeout_ms": 10000}
```

Use `/mchjong bot reload` after editing the file. Compatible bots appear at
automatic Riichi tables. Add `"advice": true` to enable suggestions for
human players. The service receives the acting seat's view so it can make
a decision; only configure an endpoint that you trust.

### Customize scoring and presentation

For Riichi and Taiwanese custom scoring awards, place validated set JSON
files in `<world>/config/mchjong/yaku_sets/<namespace>/<path>.json` and
reload the world settings. A room host chooses from the sets offered by
the server. Saved games and replays keep the selection they used.

Install ZIP presets in `config/mchjong/presets` under `faces`, `backs`,
`sticks` or `voices`. Servers can offer presets from the same four
subdirectories of `config/mchjong/server-presets`. Receiving server presets
is off by default. Enable it in **Personal Settings → Presets** for the
current connection.

## Optional mods

- JEI or Had Enough Items shows recipes and instructions for tables and equipment.
- The in-game guide is available from Personal Settings without another mod.
  With Patchouli installed, it is also available as a Mahjong Table Guide.
- The One Probe displays the variant and occupied seat count, and indicates
  when an idle manual table needs equipment.
- With Touhou Little Maid, have a maid you own sit within four blocks of the
  table. Open **Invite Player** and select **Invite Maid** before assigning seats. The
  nearest eligible maid takes an empty seat. Choose the variant first because
  switching variants releases companion seats.

This edition does not include the modern loaders' workshop and tutorial
integrations.

## Build

Use JDK 25 and run `./gradlew build` or `gradlew.bat build` on Windows.
Install the JAR in `build/libs` without the `-mcp` suffix. The MCP artifact
uses development names. Run `./gradlew runClient` for a development client or
`./gradlew runClient -PwithHei` to include Had Enough Items.

The `rules` project downloads the pinned MChjong source archive and compiles
the Minecraft-independent engine, replay store and statistics code. The
Cleanroom project also compiles the seated camera state, physical table scenes
and layout classes extracted by `unpackEngine` from that same archive.
The renderer adapts those coordinates to Minecraft 1.12.2.
To update the shared code, set `engine_revision`
to a public commit, update `engine_sha256` to the SHA-256 of its GitHub
source ZIP, and check the dependency versions against that revision.

## Prepare a release candidate

From a clean checkout with JDK 25, run `./gradlew clean build '-Pmod_version=0.1.0'`.
On Windows, use `.\gradlew.bat` with the same quoted arguments. The version override leaves the
development version unchanged. Verify that `build/libs/mchjong-legacy-0.1.0.jar` loads with
Cleanroom on the client and server. Distribute that reobfuscated JAR, not the
`-mcp` development JAR.
