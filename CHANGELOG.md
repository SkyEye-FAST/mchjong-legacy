# Changelog

## Unreleased

- Show only current-hand Riichi sticks at the table and on the immersive wind
  display. Carried deposits remain in the HUD counter after a draw.
- Show one natural yakuman grade in the calculator and settlement. Counted
  yakuman still shows its han and fu.
- Sync the shared 0.14.1 engine, keep removed maid companions out of the same
  room, and use the updated recorded table sounds and fixed-pitch countdown.

- Updated match monitor textures and added tooltips for linking a monitor
  and using the four automatic table components.

- Preserved kan declaration order in imported Riichi hands so upgrading a
  pon last does not assign Suukantsu liability to an earlier supplier.

- Updated the shared rules and replay storage. The Riichi calculator now
  distinguishes simple and terminal or honor groups, triplets completed by
  ron, and different value pairs, and shows the raw and rounded fu totals.

- Aligned seated and immersive table rendering, HUD, lobby preparation,
  personal settings and Riichi settlement with the main mod.

- Added a 3 x 3 tabletop footprint, physical stool seats, and a spectator
  view that follows the world's concealed-hand policy.
- Added immersive replay playback, six-variant calculator details, operator
  world settings, external Riichi opponents and custom scoring award sets.
- Added local and opt-in server presets for tile faces, tile backs, Riichi
  sticks and voices.

- Added craftable equipment, portable mahjong box storage and tile printing.
- Ported table sounds, voice callouts, and personal display and input settings.
- Added local replay browsing, native and compatible Tenhou exports, and
  participant-only removal from the server archive.
- Added public player profiles, leaderboards, world settings and 112 advancements.
- Added the match monitor for redstone and comparators and expanded the guide and
  optional recipe viewer integration.

- Ported the 3D table and box items, regional tile faces, beveled tiles and
  visible dice from MChjong, along with styled lobby, replay, view settings
  and Riichi settlement controls.
- Reworked the lobby to follow MChjong's variant list, room members, match
  settings and separate steps for assigning seats, drawing winds and getting ready.
- Added editable rules for Riichi, Sichuan, Taiwanese and Hong Kong mahjong.
  In-game calculations now use the room's custom rules.
- Added local rule templates for the four editable variants.
- Added time control, manual action timeouts, Riichi hand visibility and open hands.
- Added player invitations, private replay browsing and personal match statistics
  to the lobby. Clients and servers need the same build for the new packets.

- Arranged scored tables around the viewer, with each hand and discard pool
  facing its owner, a central turn indicator and a close-up of the active tile.
  Hover over a discard to enlarge its row.

- Added player and replay ID search, variant and status filters, date sorting
  and final standings to the replay browser.

- Added keyboard selection and discards at the table, X to pass in scored
  games and Space to select multiple tiles in free play.

- Kept melds grouped with their called tiles turned sideways in matches and
  replays. Opponents' hidden hands show tile backs, and Riichi declarations
  and sideways free play discards now lie on their sides.

- Brought MChjong's wooden frames, felt, lacquer score plaques and tile controls
  to the lobby, tables, calculator, equipment and replay screens.

- Added scored table presets for three-player and four-player Riichi mahjong,
  Sichuan mahjong, Taiwanese mahjong and Hong Kong mahjong.
- Added a calculator shortcut on the hand results screen for each winning
  hand visible to the player.
- Added calculator access in Free Play with the current equipment preset,
  seat winds, visible tiles and Riichi deposits.
- Added a host setting for in-game calculator access. Players carrying a
  calculator can load their hand and visible tiles without leaving the table.
- Added a calculator shortcut for winning hands at the end of a replay.
- Added a craftable Mahjong Calculator with waits, discard choices and
  scoring for all six variants.
- Added free play drawers for point sticks, scoring cards and Riichi deposits.
- Kept newer replay hands intact when the server retries an older archive write.
- Updated Taiwanese mahjong scoring to reuse scoring profiles between hands.
- Added free play with 14 equipment presets, three or four human players,
  manual tile handling and votes to undo a move or collect the tiles.
- Fixed replay loading for matches with large award definitions.
- Added individual bot placement, Riichi bot difficulty controls and host
  controls to transfer ownership or remove a player from the lobby.
- Added equipment hints to JEI, Had Enough Items and The One Probe.
- Added a private replay archive for all six variants. Use `/mchjong replays`
  to review completed hands, step through plays and switch between hands.
- Added manual mahjong tables, mahjong boxes and dice. Players draw seat winds,
  roll the dice, deal and draw tiles at the table.
- Added automatic mahjong tables for Minecraft 1.12.2 on Cleanroom, with six
  mahjong variants, saved matches, computer players, four interface languages
  and support for the ore dictionary, JEI, Had Enough Items, Patchouli, The One
  Probe and Touhou Little Maid.
