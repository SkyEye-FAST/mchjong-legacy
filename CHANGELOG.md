# Changelog

All notable changes to MChjong Legacy are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

- Upgraded player profile screens (`StatisticsUi`, `StatisticsScreen`) with Results / Play Style / Patterns tabs, placement distribution bars with percentages, trend chart, win-method donut chart, exhaustive-draw tenpai rate, best win card, localized `customName()` pattern labels, player portraits, and a leaderboard link.
- Upgraded leaderboards and `/mchjong` commands: added player portraits, medal colors, match counts, and variant-specific minimum hands requirements; included recorded offline players in `/mchjong profile` tab completion; switched disabled-replay errors to `message.mchjong.replays_disabled`; and changed `profile` / `leaderboard` to check `seatedInMatch` rather than rejecting any open container.
- Upgraded `ReplayListScreen` to 60px multi-line cards showing rank, scores, and rules summary, replaced cycling filter buttons with variant/status dropdowns, and added Up/Down/Enter keyboard selection.
- Upgraded `PresetsPage` to a category-rail browser with Server/Local source tabs, per-item previews (face tiles, back textures, and riichi sticks including `end_rod`), built-in and ID tooltips, and automatic voice enabling when choosing a voice preset.
- Enforced the 32 MB local preset archive limit per ZIP rather than cumulatively across the folder in `PresetFiles.load`.
- Updated `RoomLobby` to keep the Convenience Hints toggle visible (disabled with explanation) when forbidden by world policy, display option descriptions even when disabled, list all equipment problems in the button tooltip, and show seat coordinates, bot names, red East wind, and staggered entrance animations in the roster.
- Switched server presets to automatic download on join with SHA-256 content-addressed caching under `cache/mchjong/server-presets` (re-verifying exact size, hash, and archive contents on read); removed the manual `Server Presets` toggle and obsolete `settings.mchjong.server_presets*` keys, and updated `README.md` accordingly.

- Published built-in riichi stick presets (including the new `mchjong:end_rod` stick) over independent `StickChoice` / `StickAppearance` packets without requiring a server preset pack, and rendered other players' sticks in spectator and seated views.
- Added world-positioned spectator and closed-GUI audio cues (voices at constant volume within 16 blocks), one shared scene per nearby table (`ClientTable`, `TableWorldScene`) that the block renderer and an open table screen both draw, public 3D console text, seated closed-GUI own perspective/hand projection, spectator dice and wall-lift animations, and exact Washizu public bag height.
- Added Free Play dealer round-wind markers with up to 8 repeat sticks in seated and public 3D views, fixed subsequent Free Play automatic deal animations, matched Riichi wall-break tiles by physical slot, refined Riichi 300ms/manual-source/Washizu-hole draw animations, fixed glass tile rendering (opaque white plate, full-opacity front/rear engravings, glass-specific `glassBackPreset`), enabled world lightmap lighting in seated 3D view, replaced bevel highlights with colored 3D wireframe outlines, and added folded cloth item textures.

- Aligned blocks, items, box printing, Match Monitor, handbook, and JEI with the main mod: wood/metal block sounds, tool harvesting preferences without requiring tools to drop, non-fuel furniture, epic stack-1 Creative Dye, stack-64 Scoring Chart, tile throw hit volume 1.0 with use statistics, dedicated `MChjong` creative tab in catalog order (including all four chart sizes and Patchouli book items), and tile/stick/card tooltips with preset flower names, notation preference, denominations, and back colors.
- Replaced box preset cycling with server-validated `BoxPrint` packets and in-window face/back preset pickers supporting Source tabs, previews, pagination, tooltips, custom/unknown preset ID preservation, back-only changes on incomplete engraved tile sets, custom box display titles, and color+pattern back grouping validation.
- Upgraded `MonitorMenu` with dropdown menus, per-item description tooltips, disabled seat selection when ignored by the signal, and color-coded link status; fixed a `TableNetwork` message ID collision between `AwardNetwork.Proposal` (20) and `ReopenTable` (moved to 21).
- Added `HeldSupplyArm` to render the player's first-person arm holding tiles and point sticks, unpacked `mahjong_manual` assets for Patchouli 1.12 (`book.json` with model and cyan texture), replaced the compact 11-entry guide with all 14 shared `equipment`/`playing` entries adapted for 1.12 recipes and aligned tables/diagrams in `ManualPage`, removed obsolete `legacy.mchjong.guide.*` keys, and added a one-time Patchouli 1.12.2 recommendation notice controlled by `recommendPatchouli`.
- Updated `SupplyExamples` and `JeiPlugin` to include tile back presets in subtypes, cover all-material dyed boxes, and advertise all matching color alternatives via `setInputLists`.

- Align the calculator (`CalculatorScreen`, `CalculatorDraft`, `CalculatorReceipt`, `FreePlayCalculator`) with the main mod: clickable wait/discard/effective suggestions, rule/variant switching that preserves fitting tiles (`fit()`), variant/rules dropdowns available from tables and replays, last-calculation restore across reopens, separate winning-tile slot, auto-sorted hand area with empty slots, bonus groups, and real meld shapes, persistent live result summary bar with Shift/scroll numeric stepping on the Situation page, partial Free Play context imports, mangan grade and signed `+` gains in results, and discarder/meld layout/clickable `?` award explanations on the receipt (reusing `RuleHelp` and `TableHelpPage`).
- Upgrade `RulesEditor` to open rule explanations in `TableHelpPage` with example tiles and manual links (including MCR, Taiwan reserve tiles, and Taiwan presets), show per-item lock reasons (`phase_locked`, `disconnected`, `custom_locked`, `forced_preset`, `insufficient_reds`), and keep disallowed presets visible but greyed out with tooltips.
- Tolerate malformed, duplicate, overlong, or excess entries when listing `RuleTemplates` while keeping saves and deletes strict so unreadable files are never overwritten.
- Replace `ScoringChartScreen`'s text toggle and solid rectangle with a real `MahjongUi.checkbox` and `MahjongUi.receipt` paper texture, and link the manual button to `rules.mchjong.manual`.
- Harden read-only non-member `RoomLobby` views (`viewer < 0`) so member-only links stay disabled and empty tables never treat non-members as host.

- Replaced virtual payment drawers with real 10-slot `IItemHandler` drawers and a central 9-slot pot (`PointStickContainer`, `PointStickScreen`), adding match preparation/rollback, physical return when disabling Physical Payments, table-break drops, automated settlement for bot/autoplay matches, and lossless migration of legacy `Drawers` int-array saves.
- Allowed opening payment drawers during settlement with a footer button, let hosts switch owner drawers to pay on behalf of bot seats, and used `cards.mchjong.drawer` / `ui.mchjong.drawer` captions.
- Reopened the table screen for mounted seated players when an exit vote starts, distinguished already-at-another-table and removed-from-room join messages, opened a read-only non-member lobby when sneaking on an idle table, persisted `StartingWall` for `MatchMonitor` comparator output, added admin `notifyCommandListener` feedback with GUI reopen after `/mchjong host` and `clock`, changed invitation decline links to gray, and stored maid names as translation keys.

- Kept the live table and revealed hands behind a unified framed settlement screen across all six variants with View Table, Open in Calculator, background panel, and `RESULTS` / `EXPLANATION_MARKS` display setting enforcement.
- Added the Payments and Penalties settlement tab (`ui.mchjong.result_page.3`) with pagination, Sichuan numbered ledger entries, and Taiwan base/hand/dealer tai breakdowns.
- Generated a localized `help.json` rule-help index from the shared handbook and added hover explanations, `?` marks, `RuleHelp`, and `TableHelpPage` jumping directly to manual anchors.
- Unified result readout and audio playback through `ResultReadout` and `SettlementPresentation` with gradual row reveals, limit seal animation, automatic winner advance, and single auto-acknowledge after the hold delay.
- Aligned final standings rankings with staggered slide/tally animations across all six variants, Washizu final stakes layout, 3-second Riichi exhaustive draw tenpai reveal, variant draw headings, Sichuan/Taiwan source texts, Zung Jung point row formatting, and `firstDealer` tie-break rank order.
- Reused the unified `TableResults` screen in replays across all six variants, fixed Riichi replay remaining tile count, preserved recorded participant names with portraits and Washizu role tooltips, added dora/honba/riichi-stick replay headers, `Shift+Left`/`Shift+Right` decision jumps, a face preset dropdown, and shortcut tooltips.

### Added

- Seated, immersive, and world-spectator tile animations (`TableAnimator`), including wall lift and packet deal flights across all variants, draw/discard/meld/hand-sort transitions, Washizu bag filling and tile rise, Riichi stick slide animations, immersive draw and real `tsumogiri`/`tedashi` discard flights, and sliding callout cues.
- Wait hints button and popup (`WaitHintsPanel`) across all six scored variants when convenience hints are enabled.
- Manual table physical drag handling (`TableHandlingDrag`), clickable 3D dice with face-sum tooltips, 2-step Riichi declaration selection, Chinese variant Auto Sort toggle and drag-to-reorder (`ChineseHandOrder`), and in-world side drawer hit detection.
- Recipient-only golden seat-hint particles over assigned stools during room positioning, and multi-problem equipment readiness reporting in the lobby help dialog.
- Washizu 3D projected glass faces on the felt for opponents' standing glass tiles, matching-tile hover highlights decoupled from `highlightTiles` using green `POSITIVE` face-top outlines (including own melds/norths and others' norths, prioritizing action highlights, and clearing hover on exit votes), Riichi exhaustive draw tenpai wait tiles, and full scoring receipts for MCR, Hong Kong, and Zung Jung matches.
- Direct side-drawer opening (both from the world and from the 3D seated table view), `Pay Exact` exact-change payments with physical-vs-score balance comparisons and reserve tooltips in `PointStickScreen`, and Free Play 3D dice/wall-open/discard-take clicking.
- Hold-to-show viewer-relative point differences (`TablePointDisplay`) across seat cards, the immersive console, and the 3D table console when holding left-click on empty table space, plus right-click cancellation for 2-step Riichi selection.
- Variant-specific HUD round captions and seat badges (Sichuan void suit and won status, MCR forbidden-win badge and flower-replacement banner, Taiwan declared-ready badge), Sichuan multiple-winner banners, Sichuan `VOIDING` hand-tile selection, Hong Kong robbing-kong action label, and Free Play proposer/agreed counts and Riichi honba labels.
- Animated settlement point-change screen (`SettlementPoints`) with staggered plaques, sweeping payment arrows, rolling score counters, and pre/post-hand rank transitions; server-driven settlement countdown and confirmed states with automatic tab transition; full Sichuan multi-winner/exhaustive-draw/wait-tile receipts, MCR invalid-win penalties, Hong Kong liability/payment notes, and Zung Jung split/responsible payment notes.
- Per-box physical tile back preset support (`MchjongBackPreset`) in `BoxScreen`, `BoxInventory`, `TableAppearance`, and table/hand rendering, alongside rich mahjong box item tooltips (tile count, red-five preset, and playable-set status).
- Exit confirmation overlay and full exit-vote panel (`TableExitPanel`) with requester, agreement counts, countdown, pause notice, and disabled Agree button after voting; two-part move/reserve turn clock (`TableTurnClock`); Riichi furiten badge with hover explanation; and multi-row `ActionStrip` with variant button filtering, always-two-step Riichi toggle, Sichuan two-step void selection, Washizu call pagination, full meld previews, shortcut/material tooltips, and heartbeat-safe double-submit protection (`ActionDecision`).
- Expanded `TableSettings` with the main-mod `Information` ordering (`RULES`, `FOCUS`, `RESULTS`, `EXPLANATION_MARKS`), `GuideLines`, `highlightMatching`, and `recommendPatchouli`, exposed in `PersonalSettings`.
- In-match UI polish: UI click sound on self-drawn buttons, Tab/Enter keyboard focus ring on `TableScreen`, variant paused/responded status banners, waiting-for-response focus badge, 3D console winds/dealer/round text and phase-gated turn lamp, Sichuan immersive console void/won badges, away/disconnected seat indicators and per-seat bot error markers, offline default skins and seated maid head portraits, elbow guide lines, top header tooltips and Washizu series/ledger gating, per-table persistent `ChineseHandOrder` and `FreePlayHandOrder`, drag-up-to-discard with auto-sort enabled, ESC drag cancellation, inventory-key protection, Washizu bag/adjacent-stack physical pickup, full Free Play alignment (non-blocking proposals, agreed names, hand counts, tile icons, dice rollover, filtered add-to-meld, seated 3D wall opening, immersive corner dora, double-click/drag discard & meld click), and `PersonalSettings` tooltips, embedded `KeybindsPage`, save-failure warning, and in-match read-only Room tab with participants and host transfer.
- Handbook tables, tile examples and special recipes on their own Patchouli templates (`HandbookTable`, `HandbookExample`), generated page for page from the main mod's handbook, so page links mean the same in Patchouli and in the built-in manual. The recipe diagrams show this version's own recipes, and the built-in manual shows the player's current key bindings.
- A combined calculator layout on wide windows with inline buttons for short option lists, and a keyboard focus ring in the lobby.

### Changed

- Rebuilt the table controls on the main mod's layout: action buttons follow the hand, status lines and the last discard keep their own lanes, waits open from the hints button by mouse or keyboard, and the calculator and Free Play buttons no longer cover the hand or the markers.
- Rebuilt the settlement as one frame (`ResultFrame`, `SettlementPanel`) shared by live hands, final standings and replays. The winning hand, payments and point changes stay available at the final standings in every variant, long receipts turn their pages during the readout, and collapsing the panel no longer stops it.
- Rebuilt the calculator's draft, receipt and point-difference table, so that changing an option clears only the values that no longer apply and a failed import keeps the tiles already entered.
- Merged the two player statistics stores into one and rate-limited profile, leaderboard and replay requests.
- Calculated each player's view of the table once per update instead of up to three times.
- Recommended Patchouli ROFL Edition in place of the original Patchouli, which the Cleanroom guide lists as outdated. The handbook opens with either.
- Required a table cloth and a valid tile box (plus a tile bag for manual Washizu games) to start a match, removing the unequipped table bypass.
- Aligned tablecloth placement/removal directly on the table (right-click with a cloth to lay or swap, sneak-right-click the top with empty hands to remove) and updated table right-click vs sneak-right-click behavior to match the main mod.
- Aligned table block bounding/collision boxes (pedestal on automatic tables, tabletop on manual tables) and added `message.mchjong.space` feedback when table placement lacks a clear 3 × 3 × 2 space.
- Redesigned the table equipment GUI (`EquipmentContainer` / `EquipmentScreen`) and portable mahjong box GUI (`BoxContainer` / `BoxScreen`) to match the main mod layout, status indicators, and tooltips, with persistent side drawers in-world.
- Used variant-specific action labels (`self_drawn`, `added_kong`, etc.) for Chinese mahjong variants.
- Synced missing 4-language localization keys for table storage, mahjong box status, payment drawers, manual handling, wait hints, dice results, and table status messages.

### Fixed

- Fixed a crash during startup and a crash when the key bindings were opened from Personal Settings at a table.
- Fixed point sticks that could not be moved on dedicated servers, and sticks that were duplicated or lost when a player held some on the cursor while a match started or ended, disconnected, or the table was broken.
- Restored the opening, dealing and Washizu draw animations, opening sounds, glass tiles, projected faces and custom riichi sticks for spectators and for seated players whose table screen is closed.
- Fixed raw translation keys and "Format error" texts on the table console, draw pages, seat names and several tooltips in all four languages.
- Fixed the names of the tile bag and the scoring chart, which ended in `.name`.
- Fixed the calculator's rules list, which showed the first Taiwanese preset whichever was chosen and did not recognize a preset a table uses unchanged.
- Fixed The One Probe's table details, which appeared only over the central block. They now name each missing piece of equipment, including the table cloth.
- Fixed a client freeze when the connection was closed from a scheduled client task.
- Fixed clicks and keys that were lost right after a table update, and drags that Free Play updates cancelled.
- Fixed wrong wall tiles for hand-dealt packets in the Chinese variants, a wrong Taiwan round wind after dealer repeats, and Sichuan suits that could not be confirmed by keyboard.
- Fixed replays that kept the previous hand's winner or seat, dropped a Taiwan flower award, or ignored the chosen face preset. The deposit box no longer appears with counts of -1 for variants without deposits.
- Restricted `mahjong_stool` creative tab and JEI/HEI entries to one default wood variant (oak) per dye color instead of listing all wood × color combinations, and limited JEI wood recipe examples to the six craftable 1.12 woods.
- Included MCR hand penalties in projected score deltas and displayed penalty notes on draw result screens.
- Kept empty table sessions persisted so variant, rule, and time control settings remain after all players leave.
- Blocked `/mchjong replays` and `/mchjong replay` while seated in an active match even when the table screen is closed, re-checking before sending async results.
- Made `match_monitor` mineable bare-handed with hardness 2.5 (still faster with pickaxes) and set `table_space` push reaction to `BLOCK`.
- Reused main-mod `StatisticsPersistence` and `StatisticsImport` (`LegacyStatistics`) so statistics are journaled, retried, acknowledged only after persistence, retained on table removal even when replays are disabled, and backfilled on startup including legacy `replays-pending` entries.
- Rendered Taiwan `ready_discard` actions as individual action buttons with tile icons instead of the unused `declare_ready` branch, and restricted Left/Right/Enter keyboard selection to legal Riichi tiles during 2-step Riichi declaration.
- Sent `message.mchjong.exit_unavailable` when ending a match is rejected, and `message.mchjong.corrupt` when interacting with a table whose saved session cannot be loaded.
- Validated Riichi Red Fives settings against usable box stock on both server and client rules editor (exempting Washizu mahjong).
- Masked unrevealed dora and ura dora indicators in Washizu replay wall panels.
- Removed uncraftable calcite and amethyst from `basics/material_collector` and updated `material_collector` and `crystal_set` descriptions across all four locales.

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

[Unreleased]: https://github.com/SkyEye-FAST/mchjong-legacy/compare/0.2.1...HEAD
[0.2.1]: https://github.com/SkyEye-FAST/mchjong-legacy/compare/0.2.0...0.2.1
[0.2.0]: https://github.com/SkyEye-FAST/mchjong-legacy/compare/0.1.0...0.2.0
[0.1.0]: https://github.com/SkyEye-FAST/mchjong-legacy/releases/tag/0.1.0
