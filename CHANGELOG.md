# Changelog

All notable changes to MChjong Legacy are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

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

[Unreleased]: https://github.com/SkyEye-FAST/mchjong-legacy/compare/0.1.0...HEAD
[0.1.0]: https://github.com/SkyEye-FAST/mchjong-legacy/releases/tag/0.1.0
