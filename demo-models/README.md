# Cosmetics demo models

Eight small 3D models used by `/tw cosmetics demo install`, two per attach mode. Each `.bbmodel` works with
both BetterModel and ModelEngine 4 (same file, same animation names). The extension never reads or copies
these files: you place them in your model engine yourself.

| File | Mode | Animations |
|---|---|---|
| `cosdemo_backpack.bbmodel` | BONE | `idle` |
| `cosdemo_fairy_wings.bbmodel` | BONE | `idle` |
| `cosdemo_crystals.bbmodel` | ORBIT | `idle` (carries the orbit) |
| `cosdemo_leaves.bbmodel` | ORBIT | `idle` (carries the orbit) |
| `cosdemo_rain_cloud.bbmodel` | FLOAT | `idle` (carries the bob) |
| `cosdemo_grimoire.bbmodel` | FLOAT | `idle` (carries the bob) |
| `cosdemo_fox.bbmodel` | FOLLOW | `idle`, `walk` |
| `cosdemo_slime.bbmodel` | FOLLOW | `idle`, `walk` |

## Install

Do this before (or after) `/tw cosmetics demo install`; the order does not matter.

1. Copy the eight `.bbmodel` files to the folder of your engine:
   - BetterModel: `plugins/BetterModel/models/`, then `/bettermodel reload`;
   - ModelEngine 4: `plugins/ModelEngine/blueprints/`, then `/meg reload`.
2. Add the resource pack the engine generates to the pack your players download.
3. Run `/tw cosmetics demo install`, then `/tw cosmetics demo status`: it names any demo model the engine
   does not know and the folder to put it in.

With both engines installed, the demo uses BetterModel.

## Release

Each release attaches these files as one archive:

```powershell
Compress-Archive demo-models\*.bbmodel Cosmetics-DemoModels-<version>.zip
```
