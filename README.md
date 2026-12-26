# MineColonies QIO Supply

MineColonies の「プレイヤー待ち」の依頼を、Mekanism の QIO から自動で満たす mod（NeoForge 1.21.1）。

## 段階（公開の QIO 周波数だけに対応。`/qiosupply frequency` で一覧から選ぶ）
1. （この版）`/qiosupply requests` で、プレイヤー待ちの依頼を一覧に出す。読み取りだけ。
2. 依頼のアイテムが QIO にあれば、取り出して満たす。
3. 供給元の QIO 周波数や、対象の建物を、設定で選べるようにする。

## ビルド
依存 mod の jar を `libs/` に置く（MineColonies、Structurize、BlockUI、Domum Ornamentum、Mekanism）。`gradlew build`。

## ライセンス

この mod のコードは MIT ライセンスです（LICENSE を参照）。ただし、実行時に必要な MineColonies（GPLv3）、LittleMaidModelLoader（非営利のみ）、Mekanism などの mod には、それぞれのライセンスが別にあります。
