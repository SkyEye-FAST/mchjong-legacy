# Changelog

All notable changes to MChjong Legacy are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.3.0] - 2027-01-01

Back up your worlds before updating, and update the server and every client together. Matches, drawers, statistics and replays saved by 0.2.1 are converted when the world loads. Returning to 0.2.1 afterwards has not been tested.

Tables need their equipment from this version on: every match requires a table cloth and a mahjong box with a suitable tile set, and automatic tables no longer come equipped. Right-click a table with a cloth to lay it, and right-click the table again to open its storage and insert the box. The room lists whatever is still missing. A scored match that is already running at an automatic table without a mahjong box is still played to its end; Free Play there ends, because its point sticks were not items.

### Added

- Animate dealing, drawing, discarding, melds, hand sorting, riichi sticks and the walls, in the seated, immersive and spectator views.
- Show nearby matches to spectators, and to players who closed the table screen, with the same animations, sounds, voices, table console and riichi sticks as the open table.
- Store point sticks and scoring cards as real items, in a payment drawer for each seat and a central compartment for deposits. Drawers open from the table, its sides or the settlement. Pay Exact selects the exact amount, and hosts can pay for computer players.
- Show the waiting tiles of a hand from a hints button in all six scored variants when Convenience Hints are on.
- Show the point differences to the other players while the left mouse button is held on an empty part of the table.
- Animate the point changes after each hand and add a Payments and Penalties page to the results. Hand results open in the calculator and explain scoring patterns on hover.
- Play manual tables by hand: drag tiles, throw and click the dice, and open the wall on the table. Washizu mahjong tiles are drawn from the bag.
- Add an Auto Sort switch to the Chinese mahjong variants and Free Play. Turn it off to arrange the hand by dragging tiles.
- Outline the other visible tiles of the same kind when the pointer is on a tile. This can be turned off in Personal Settings.
- Add an exit vote panel with a countdown, a clock that separates move time and reserve time, a furiten badge, and seat badges for the states of each variant.
- Add result pages, play style figures, a trend chart, scoring pattern counts and the best winning hand to player profiles, and portraits and match counts to the leaderboards.
- Choose tile faces and backs for a mahjong box from previews. Every box keeps its own tile back.
- Add a built-in End Rod riichi stick. Everyone at the table sees each player's chosen stick without a server preset.
- Extend the Mahjong Handbook to 74 entries taken from the main mod, with the same pages in Patchouli and in Personal Settings, and with the recipes of this version.
- Add an Information page, key bindings, and a read-only view of the room during a match to Personal Settings.
- Add a MChjong creative tab with the supplies in the order of the main mod.

### Changed

- Rebuild the table controls, settlement, replay viewer, calculator, rules editor, lobby, match monitor, mahjong box and table storage screens on the layouts of the main mod.
- Lay, change and remove table cloths directly on the table. To remove a cloth, sneak and right-click the tabletop with empty hands. To look at a room without joining, sneak and right-click the side of an idle table.
- Download server presets automatically on join and keep them in `cache/mchjong/server-presets`. The Server Presets switch is gone.
- Search replays in larger cards with menus for variant and status, and jump between decisions with Shift+Left and Shift+Right.
- Let the calculator keep the tiles that still fit when the variant or rules change, restore the last calculation, and import incomplete Free Play hands.
- Apply the 32 MB limit for local preset archives to each ZIP instead of the whole folder.
- Match the shapes, sounds and mining speeds of tables and supplies to the main mod. The match monitor can be mined by hand, and pistons cannot push tables.
- Recommend Patchouli ROFL Edition for the handbook, Had Enough Items for recipes, and The One Probe Community Edition. The original Patchouli, JEI and The One Probe still work.

### Removed

- Remove Touhou Little Maid support, whose Minecraft 1.12.2 version is no longer developed, together with the Allow Companion Players setting and the `debug companions` command. A computer player takes the place of a maid in a match saved by 0.2.1. MChjong for Minecraft 1.20.1 and later still supports it.

### Fixed

- Record statistics reliably when a save fails, the server stops or a table is removed, and when replays are turned off.
- Keep the variant, rules and time control of a room after everyone has left.
- Refuse to open replays during a match, including when the table screen is closed.
- Fix a crash when replay playback was started while the timeline was being dragged.
- Hide unrevealed dora and ura dora indicators in the walls of Washizu mahjong replays.
- Include MCR penalties in the point changes of a hand, and explain them on draws.
- Show a button for each Taiwanese mahjong ready discard.
- Refuse Red Fives settings that the table's mahjong box cannot supply.
- Explain why a match cannot be ended, and report tables whose saved match cannot be loaded.
- List one stool for each color in the creative inventory and in recipe browsers, instead of every combination of wood and color.
- Show the table details of The One Probe over the whole table, not only its center, and name each missing piece of equipment.
- Keep the tile just drawn apart from the hand in the immersive view of the Chinese mahjong variants.
- Read local and server presets again after a failure, for example while another program is still writing the archive.
- Highlight only the discards that came from the hand, and the tile offered to the other players, in replays of the Chinese mahjong variants. Sichuan mahjong and Taiwanese mahjong do not record where a discard came from.
- Mark the tile that is drawn next in the wall of MCR and Sichuan mahjong replays. Until now the mark was on a tile elsewhere in the wall.
- Show the wind of each seat in replays, or the void suit and the winners in Sichuan mahjong, and sort the hand in replays of Taiwanese mahjong.
- Apply Automatic Reseating at once when it is changed outside the table screen.
- Repeat a key while it is held down, to step through a replay, turn pages, choose a tile or delete text.
- Open the calculator with the rules and counters of the table for a player who has left the seat in Free Play, and with the starting points of the room in a lobby.
- Count ura dora in the calculator's scoring details only for a closed hand, and name a Hong Kong mahjong win by flowers as such.
- Show only the Tai that count when a Taiwanese mahjong hand reaches the limit, and "0 Flowers" in the results of Hong Kong mahjong.
- Accept the position of any block of a table in `/mchjong table close`.
- Remove calcite and amethyst, which Minecraft 1.12.2 does not have, from the Material Collector advancement.
- Correct the names of the Tile Bag and the Scoring Chart, which ended in `.name`.

## [0.2.1] - 2026-12-27

### Changed

- Synced the pinned assets and engine archive to [MChjong 0.15.1](https://github.com/SkyEye-FAST/mchjong/tree/0.15.1), including the redrawn scoring chart icon, built-in riichi-stick textures, and table console texture.
- Textured the automatic table console housing, score bays, and immersive console surface with `textures/furniture/console.png`.

## [0.2.0] - 2026-12-27

### Added

- Synced the embedded rules engine, assets, handbook, and four-language localizations to [MChjong 0.15.0](https://github.com/SkyEye-FAST/mchjong/tree/0.15.0).
- Washizu mahjong preset: three glass tiles and one opaque tile per kind, mirrored glass rear faces, central hole on automatic tables, cloth Tile Bag (`mchjong:tile_bag`) on manual tables (0 dice), 1–6 hanchan series, team stakes & charges, Stakes tab on hand results/standings, Washizu rules category, team roles in the lobby/HUD, and team-aware bots.
- Wall-mounted Riichi scoring chart (`mchjong:scoring_chart`) in four sizes (`2x1`, `2x2`, `3x2`, `4x3`) with dark-oak frame rendering, interactive close-up viewer with kiriage mangan toggle, handbook tables, and recipe.
- Throwable mahjong tiles with thrown damage, knockback, hit/throw sounds, and item drops unless thrown in creative mode.
- Additional HUD visibility toggles for seat cards, round status header, and Washizu roles.

### Changed

- Updated 4-language wording, MCR/Taiwan `win_from` labels, non-Riichi score unit labels, calculator discard `last_tile` label, and wider Add Bot lobby button.
- Preserved selected winner across result tabs, skipped `added_kan` meld preview in compact immersive view, and cancelled pending local replay opens on filter/page changes.
- Updated `NOTICE.md` links to reference upstream `engine/src/main/resources/META-INF/licenses/mchjong-rule-references.md` and removed the obsolete root `NOTICE.md` unpack rule from `rules/build.gradle`.
- Updated `PublicBoard` wire format to encode Washizu center state (`NORMAL`/`HOLE`/`BAG`) and glass tile pose flags with strict validation.

## [0.1.0] - 2026-12-27

### Added

- Automatic and manual 3 x 3 mahjong tables for Minecraft 1.12.2 on Cleanroom with Java 25, embedding the shared rules engine from [MChjong 0.14.1](https://github.com/SkyEye-FAST/mchjong/tree/0.14.1).
- Six scored mahjong variants: three- and four-player Riichi mahjong (Mahjong Soul, Tenhou, M.League, JPML A and WRC presets), Mahjong Competition Rules (MCR), Sichuan mahjong (MIL SBR 2025 and T/TFMJ 01-2024 presets), Taiwanese mahjong (Pocket and Southern presets), Hong Kong mahjong, and Zung Jung mahjong.
- Free Play mode for three or four human players with 14 equipment presets, manual tile handling, table markers, point-stick and scoring-card drawers with Riichi deposits, and unanimous votes to undo an action or collect all tiles.
- Editable room rules and local rule templates for Riichi, Sichuan, Taiwanese and Hong Kong mahjong, along with time controls, idle manual action timeouts, Riichi hand visibility, open hands, convenience hints, player invitations, seat assignment, wind drawing, host transfer and member removal.
- Physical mahjong equipment and survival crafting: six wood families for tables and stools, removable dyed table cloths, portable mahjong boxes, dice, flint-cut blank tiles, box tile printing across six regional face presets (Kansai, Kanto, Hong Kong, Sichuan, Taiwan and Fujian), decorative tile backs, Red Dora Dye and Undo Dye, point sticks, scoring cards, debt cards, side payment drawers, automatic table upgrade components (shuffling mechanism, tile elevator, electronic scorer and box magazine), and the redstone match monitor.
- Seated and dedicated immersive table views (`V`), keyboard and single- or double-click controls, drag-to-sort Riichi hands when Auto Sort is off, hover-enlarged discard rows, animations, recorded table sound effects, fixed-pitch countdowns, voice callouts, personal settings (`config/mchjong/client.cfg`), and in-world spectating governed by the world's concealed-hand policy.
- Built-in computer opponents for all six variants with Riichi difficulty controls, plus optional external Riichi mahjong bot service support (`config/mchjong/bot-service.json`) with Bot Advice.
- Craftable Mahjong Calculator with waits, improving tiles, discard comparisons, full scoring receipts (including Riichi fu breakdowns and natural yakuman grades), point-difference tables across all six variants, in-match hand loading when Convenience Hints are enabled, Free Play loading, and shortcuts from hand results and replays.
- Private server replay archives and local replay browsing (`/mchjong replays`) with flat and immersive playback, search and variant/status filters, Tenhou JSON and native replay JSON exports, and participant-only removal from the server archive.
- Server-wide player statistics, public profiles (`/mchjong profile`), leaderboards (`/mchjong leaderboard`), operator world settings (`<world>/config/mchjong-world.toml`), table management and debug commands, and 112 advancements across four tabs.
- Local and opt-in server preset ZIP archives for custom tile faces, tile backs, Riichi sticks and voice packs, plus per-world custom scoring award sets (`<world>/config/mchjong/yaku_sets/`) for Riichi and Taiwanese mahjong.
- English, Japanese, Simplified Chinese and Traditional Chinese localization, a built-in guide in Personal Settings, Forge ore dictionary recipe support, and optional integrations with JEI / Had Enough Items, Patchouli, The One Probe and Touhou Little Maid.

[Unreleased]: https://github.com/SkyEye-FAST/mchjong-legacy/compare/0.3.0...HEAD
[0.3.0]: https://github.com/SkyEye-FAST/mchjong-legacy/compare/0.2.1...0.3.0
[0.2.1]: https://github.com/SkyEye-FAST/mchjong-legacy/compare/0.2.0...0.2.1
[0.2.0]: https://github.com/SkyEye-FAST/mchjong-legacy/compare/0.1.0...0.2.0
[0.1.0]: https://github.com/SkyEye-FAST/mchjong-legacy/releases/tag/0.1.0
