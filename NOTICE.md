# Tile-face artwork

The Kansai, Hong Kong, Sichuan and Taiwan designs come from the pinned MChjong
archive. Its [artwork notice](https://github.com/SkyEye-FAST/mchjong/blob/cfb3dd38c6e35f7c2af4c1621709625f7c6faf9c/presets/tile_faces/NOTICE.md)
is included in the JAR at `META-INF/licenses/tile-face-presets-NOTICE.md`.
The original Kanto engravings in `textures/tiles` are by MChjong.

# Rule references

The Mahjong Soul ancient-yaku example uses the award names, values and conditions
published in the official client's `fan` and `fandesc` tables, version
`0.11.252.w`.

- [Official client configuration](https://game.maj-soul.com/1/v0.11.252.w/res/config/lqc.lqbin)
- [Configuration schema](https://game.maj-soul.com/1/v0.10.1.w/res/proto/config.proto)

The descriptions and declarative implementation are original MChjong work.
The four contained-award exclusions follow MChjong's selected scoring policy. The
[bundled definition](https://github.com/SkyEye-FAST/mchjong/blob/0.13.1/engine/src/main/resources/yaku_sets/mahjong_soul_ancient.json)
specifies the implemented awards and exclusions.
