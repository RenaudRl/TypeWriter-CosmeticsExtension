# Cosmetics Extension

![Java Version](https://img.shields.io/badge/Java-21-orange)
![Typewriter](https://img.shields.io/badge/Typewriter-0.9.0--beta--177-purple)
![Target](https://img.shields.io/badge/Target-Paper%201.21.x-blue)

**Cosmetics Extension** lets players own and wear cosmetics, configured entirely from the Typewriter
web editor: item skins that restyle the weapon or armour they hold, and accessories attached to the
player (a backpack on the back, orbs orbiting the head, a floating charm, a companion walking
behind). Players pick them in an OmniGUI menu.

---

## Requirements

| Dependency | Required | Why |
|---|---|---|
| Typewriter `0.9.0-beta-177` | yes | engine |
| EntityExtension (Typewriter) | yes | draws attached cosmetics as entities (`item_display_definition`, any entity definition) |
| OmniGUI extension `0.21+` | for the menu | `/tw cosmetics` and the `cosmetics_menu` action; without it the menu answers `menuUnavailableMessage` and the rest still works |
| BetterModel extension `1.6+` | no | an attached cosmetic may use a `bettermodel_definition`; other players see it and BONE models ride their owner through `addViewer`, `rideOwner`, `turnWithBody`, `holdIdle` and `dropHitboxes` |
| ModelEngine `4.x` (plugin) | no | an attached cosmetic may use a `modelengine_cosmetic_definition`; without ModelEngine it draws its fallback item |
| CraftEngine | no | `applicableCraftEngineIds` of item skins is read by reflection when CraftEngine is present |

BetterModel and ModelEngine are both optional and never on the compile path: Cosmetics calls them by
name, after checking they are loaded, so a server without them loads the extension and logs nothing worse
than one warning per fallback.

Paper and Folia: every entity and player access runs on the owner's entity scheduler; data is read
and written on Typewriter's IO scope, never on a region thread.

---

## Key Features

### Categories
- **Your own categories** (`cosmetic_category`): name, icon, order. A player wears at most one
  cosmetic per category.
- **Attach mode per category** (`attachMode`):
  - `NONE` (default): an item skin. The cosmetic changes the `item_model` (and the worn equipment
    asset) of the item it applies to; the item keeps its stats.
  - `BONE`: the model rides the player as a passenger (backpack, wings) and turns with his look, so it
    is never behind his head; `boneTurn: BODY` turns it with his body instead, which the game keeps up
    to 50 degrees behind the head.
  - `ORBIT`: the model's own animation orbits around a pivot over the head; the model rides the
    player and turns with the body. A plain item (no animation) is turned by the server instead, on
    a circle of `orbitRadius` blocks every `orbitPeriodTicks`, and keeps a fixed orientation.
  - `FLOAT`: the model floats next to the player and rides him, as ORBIT does. A plain item stays in
    world axes and is swayed by the server (`bobAmplitude`, `bobPeriodTicks`).
  - `FOLLOW`: a companion that walks behind the player, rests in a comfort zone and teleports back
    when too far.
  - Item skins (`NONE`) on armour: the worn appearance (`equipmentAssetId`) also works on a vanilla armour piece, which has no
    `equippable` component of its own. The skin creates it with the slot of the piece and taking the skin off removes it
    again: the piece comes back exactly as it was. Only an elytra category needs `createsEquippable`.
- **Offsets, scale, bob, orbit radius, companion distances and speeds** are fields of the
  category, with bounds; the definition only says *what* model is drawn.
- **Dependencies**: a category can require a worn item (`WORN_ITEM`: CraftEngine ids or materials in
  an equipment slot) or another equipped category (`COSMETIC`).

### Lifecycle
- Attached cosmetics follow the player through join, respawn, world change, teleport and death.
- **Flight**: with `hideAttachedInFlight`, every attached cosmetic hides during elytra or creative
  flight and comes back `flightReturnDelayTicks` after landing.
- **View radius**: other players only receive a wearer's attached entities inside
  `attachedViewRadius` (with an exit margin, `attachedViewHysteresis`), so a crowd costs nothing for
  players far away.
- **Event-driven viewer sync**: viewers are refreshed on join, quit, equip, unequip, world change,
  radius crossing and when a client starts tracking a wearer again; `viewerSyncSafetyNetTicks` is
  only a safety net.
- **Budget**: `maxAttachedEntitiesPerPlayer` caps the entities one player can have drawn; categories
  are served by priority.

### Performance
- Per-mode send periods (`orbitSendEveryTicks`, `floatSendEveryTicks`,
  `followSendEveryTicks`) for what is moved by position (plain items, companions): the client
  glides between two sends, so fewer packets look the same.
- A companion only sends a step once it moved `followMinMoveMilliblocks` or turned
  `followMinTurnDegrees` since the last position sent.
- A BONE model, and an animated ORBIT or FLOAT model, is carried by the client as a passenger: no
  position packet at all while worn.
- Ownership of a worn but not unlocked cosmetic is re-checked every `ownershipRecheckTicks`; stored
  unlocks are read every tick from memory.

### Ownership and data
- A cosmetic is owned when it was unlocked (`unlock_cosmetic` action, `/tw cosmetics give`), when the
  player has its `permission`, or when its `unlockCriteria` are met.
- `has_cosmetic_fact` reads ownership for criteria elsewhere.
- Data is one Typewriter artifact (`player_cosmetics_artifact`), saved in batches
  (`saveWindowMs`) with retries.

### Menu (OmniGUI design)
- The look of the menu is an OmniGUI design: the `open_gui` entry the `cosmetics_menu` names in
  `layoutMenu`, edited in the OmniGUI web editor (layouts, items, title, size, open/close/click sounds).
- Items of the design with a Cosmetics `buttonType` (offered by the editor under "Cosmetics") are
  filled at every paint:

  | buttonType | What it does |
  |---|---|
  | `COSMETICS_SECTION_SKINS` | shows the categories with `attachMode = NONE` |
  | `COSMETICS_SECTION_ACCESSORIES` | shows the attached categories |
  | `COSMETICS_TAB_SLOT` | marker, one per category tab (use `count` to lay out a row) |
  | `COSMETICS_ITEM_SLOT` | marker, one per cosmetic; their number is the page size |
  | `COSMETICS_PREVIOUS_PAGE`, `COSMETICS_NEXT_PAGE` | page buttons, hidden when there is no page that way |
  | `COSMETICS_UNEQUIP_CATEGORY` | takes off what is worn in the selected category |
  | `COSMETICS_FILTER` | cycles all / owned / not owned |
  | `COSMETICS_CLOSE` | closes the menu |

- Click an owned cosmetic to wear it, the worn one to take it off; a locked one plays `lockedSound`
  and shows its `acquisition` text in the lore.
- The `cosmetics_menu` entry keeps only what follows the player's state: tab and cosmetic names,
  state lores, page/filter/unequip names, and the equip, unequip, locked and navigation sounds.

### Model engines
- **Item display** (EntityExtension `item_display_definition`): any vanilla or custom item, no plugin.
- **BetterModel**: a `bettermodel_definition` as the cosmetic `model`.
- **ModelEngine 4**: a `modelengine_cosmetic_definition` as the cosmetic `model`, with fields
  `blueprint` (the imported `.bbmodel` name), `scale` (0 to 16, multiplied by the category scale),
  `idleAnimation` / `walkAnimation` (blank = ModelEngine's own) and `fallbackItem` (drawn when
  ModelEngine is missing or does not know the blueprint; `data` styles that fallback only).
  Attached modes BONE, ORBIT, FLOAT and FOLLOW all work. BONE rides the player: the model's
  pivot is mounted on him, as BetterModel's displays are (on a ModelEngine without the calls this
  needs, BONE falls back to following by teleport and the server log says so once). Animated ORBIT
  and FLOAT models ride the same way. A FOLLOW companion rides too and is drawn where it walks by the
  offset of its bones, since the client does not smooth a ModelEngine pivot. A cosmetic without an attached category
  is not carried by the player with ModelEngine.
---

## Entries

| Entry | Kind | Purpose |
|---|---|---|
| `cosmetics_settings` | manifest | rarity labels and colours, messages, periods, view radius, persistence |
| `cosmetic_category` | manifest | a category and its attach mode |
| `cosmetic_definition` | manifest | a cosmetic: category, rarity, permission, item skin or model, particles, menu icon |
| `player_cosmetics_artifact` | static (artifact) | where player data is stored (required) |
| `cosmetics_menu` | action | opens the menu drawn by its OmniGUI design |
| `modelengine_cosmetic_definition` | entity definition | a ModelEngine 4 model, with an item fallback |
| `unlock_cosmetic` | action | gives a cosmetic once |
| `has_cosmetic_fact` | fact | whether the player has a cosmetic unlocked |
| `cosmetic_entity_data` | entity data | attaches cosmetics to an entity definition |

## Commands

Like every extension command, they live under Typewriter's `/typewriter` (alias `/tw`). A short `/cosmetics` for players
can be made with a Typewriter custom command entry that runs the `cosmetics_menu` action.
`giveall`, `removeall`, `reload` and `demo` answer once their work is done, off the game thread: through RCON that answer
is lost (RCON returns as soon as the command is queued), so run them from the console or in game to read it.

| Command | Who |
|---|---|
| `/tw cosmetics`, `/tw cosmetics open` | player node |
| `/tw cosmetics equip <id>` | player node; `equip <id> <player>` admin node |
| `/tw cosmetics unequip <id\|category\|all>` | player node; with a trailing `<player>` admin node |
| `/tw cosmetics list` | player node; `list <player>` admin node |
| `/tw cosmetics give <player> <id>`, `take <player> <id>`, `reset <player>` | admin node |
| `/tw cosmetics giveall <player>`, `removeall <player>` | admin node (checked with a configurable refusal) |
| `/tw cosmetics reload` | admin node: declares the nodes again, writes then re-reads the stored data, redraws item skins |
| `/tw cosmetics demo install\|remove\|status`, `demo install\|remove --force` | admin node |

`unequip` reads its argument as `all`, then a cosmetic id, then a category key. The console runs every
subcommand that names a player.

### Permissions

| Setting | Default node | Declared to the server as |
|---|---|---|
| `usePermission` | `cosmetics.use` | granted to every player (`TRUE`) |
| `adminPermission` | `cosmetics.admin` | operators only (`OP`) |

Both are fields of `cosmetics_settings` (an emptied field falls back to the default node) and are read
at each check. A node another plugin already declared is left as it is. Negate `cosmetics.use` in your
permission plugin to restrict the menu. Every reply of every command is a field of the settings too.

### Demo pack

`/tw cosmetics demo install` writes three pages through Typewriter's staging, then publishes them:

- `cosmetics_demo_content`: five categories (a sword skin category and one per attach mode) and nine
  cosmetics, two per attach mode drawn by vanilla items in an `item_display`, plus one sword skin. When
  BetterModelExtension is loaded (preferred) or ModelEngine runs, eight 3D cosmetics are added too, two per attach
  mode, for the models `cosdemo_*` (a model entry and a cosmetic each); no setting is needed. The model
  files are in [`demo-models/`](demo-models/README.md): copy them to your engine yourself, the extension never
  does. `demo status` names the demo models the engine does not know and the folder to put them in.
- `cosmetics_demo_menu`: the OmniGUI design and the `cosmetics_menu` that uses it, only when OmniGUI is
  installed (`install` and `status` then say so with `demoMenuSkippedMessage`; run `install` again once OmniGUI
  runs and it adds the missing page).
- `cosmetics_demo_data`: the data artifact, only when the server has no `player_cosmetics_artifact`.

Every id starts with `cosmetics_demo_`. `install` skips the pages already there, `remove` deletes only
the demo pages that are there (and so also the demo data artifact it added), `status` counts them and
the demo cosmetics loaded. Going through the staging matters: a page file dropped on disk while the
server runs is unknown to the staging, and the next publish from the web panel sweeps it away. If the
web panel was open during the install, reload it before publishing from it.

Typewriter publishes the whole staging at once (it has no publish of a single page). So `install` and
`remove` first compare every other page of the staging with its published file: when one was created,
edited or deleted and not published yet, they do nothing and name those pages (`demoForeignDraftMessage`).
Publish or discard that draft in the web panel first. `demo install --force` and `demo remove --force`
run anyway and publish the draft along with the demo.

---

## Example pages

`examples/` holds three pages to copy into `plugins/Typewriter/pages/` (server stopped):

- `cosmetics_example.json` (manifest): a Skins category with a sword skin, a `BONE` backpack drawn by
  an `item_display` of a chest, and a `FOLLOW` companion drawn by an `item_display` of a cake.
- `cosmetics_data_example.json` (static): the data artifact.
- `cosmetics_menu_example.json` (sequence): a 6-row OmniGUI design and the `cosmetics_menu` using it.

Give yourself the three cosmetics with `/tw cosmetics giveall <you>`, then open `/tw cosmetics`.
## Building

```
./gradlew build
```

The jar is `build/libs/CosmeticsExtension-<version>.jar` (kotlinx-serialization is shaded in).

## 📜 Licence

**GNU General Public License v3.0 or later** — [LICENSE](LICENSE) — with a
**linking exception** for the Typewriter engine — [LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md).
