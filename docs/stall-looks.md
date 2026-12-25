# Your own looks for market stalls

Players can choose how their own market stall looks. Tradescope brings Market, Nether, End and Wither. This page shows how to add your own, for a modpack or a server. You need no programming.

There are two ways:

- **[Different colors](#different-colors-in-5-minutes):** the market stall made of other blocks. This takes 5 minutes.
- **[Your own model](#your-own-model):** a stall you build in Blockbench.

A look only changes the picture. It is for the stalls of players, not for stalls with a merchant. For those see [Stalls for professions](#stalls-for-professions).

## Different colors in 5 minutes

![A stall made of prismarine](stall-looks/ocean.png)

1. Download the folder [example_pack](stall-looks/example_pack). It holds the look in the picture.
2. Copy the folder `example_pack` to two places: into `datapacks` of your world, and into `resourcepacks` of the game. With KubeJS you only need one: copy the two folders `data` and `assets` into `kubejs`.
3. Open the game and turn on the resource pack under Options, Resource Packs. With KubeJS you skip this step.
4. Open your world, open your own stall, click **Set up** and then **Look**. There is "Ocean".
5. Now make it yours. Open `assets/my_pack/tradescope/stall_looks/ocean.json` with a text editor and change the blocks:

```json
{
  "counter": "minecraft:block/prismarine_bricks",
  "counter_master": "minecraft:block/dark_prismarine",
  "posts": "minecraft:block/stripped_warped_stem",
  "cloth": "minecraft:block/cyan_wool",
  "cloth_2": "minecraft:block/white_wool",
  "trim": "minecraft:block/sea_lantern",
  "emblem": "minecraft:item/nautilus_shell",
  "lantern": "minecraft:soul_lantern"
}
```

6. Save the file in both places and press **F3 + T** in the game. You see the change at once.

You can leave out every line. What is missing stays as on the market stall. All [fields](#colors) are at the end of this page.

The name of the file is the name of the look. For a second look, copy both files called `ocean.json` and give them a new name, for example `forest.json`. Both files need the same name.

## Your own model

![A stall from Blockbench in the game](stall-looks/amethyst.png)

You need [Blockbench](https://www.blockbench.net), which is free, and the file [stall_template.bbmodel](stall-looks/stall_template.bbmodel).

### 1. Open the template

Start Blockbench, choose **File, Open Model** and take `stall_template.bbmodel`.

![The template in Blockbench](stall-looks/step_1.png)

The pink box is the room your stall has: 3 blocks wide, 2 deep and 5 high. The pink arrow lies in front of the stall. The gray figure is the owner. None of the three is part of the stall in the game.

### 2. Build your stall

Change, delete and add cubes as you like. Two rules:

- Stay inside the pink box. A roof may stick out by 2 pixels, and the corner of a turned cube may reach 2 pixels into the ground.
- Turn a cube around one axis only, by 22.5 or 45 degrees.

![The groups in Blockbench](stall-looks/step_2.png)

On the right you see groups. Some names have a meaning, so put your cubes in the right one:

| Group | What it is for |
|---|---|
| `counter` | The counter. The outline follows it when a player looks at the stall |
| `posts` | The posts, also part of the outline |
| `lanterns` | Lanterns. The game shows its real lanterns there, and they give light |
| `candles` | Candles, the same way |
| `figure` | Where the owner stands. Keep it, and leave free space around it |
| `smoke` | Smoke rises from the lowest cube in this group, for a chimney. The cube itself is not shown |
| `fire` | Everything in this group shines and burns. Nobody bumps into it |
| `deco`, `flags`, `garlands`, `signs`, `hanging`, `emblem`, `plants` | Things nobody should bump into, as long as they do not stand on the ground |
| `frame` | Only for you, like the pink box |

All other names are free. For lanterns and candles, copy the ones in the template and move them. To get another kind, give them a picture with the name of the block, for example `soul_lantern` or `purple_candle`.

### 3. Choose the pictures

You can draw your own pictures in Blockbench. You can also use those of the game and of mods:

1. Open the file `1.21.1.jar` with 7-Zip. It is in the folder `versions/1.21.1` of your Minecraft launcher. For a mod take its jar.
2. Copy the folder `assets` out of it to a place you like.
3. In Blockbench click **Import Texture** and choose a picture, for example `assets/minecraft/textures/block/deepslate_tiles.png`.

![Pictures in Blockbench](stall-looks/step_3.png)

Always load them out of this folder. Then Tradescope knows that they belong to the game: your pack only names them, and they follow the resource packs of the players.

Fire, lava, magma, portals and end rods shine at night by themselves. To make one of your own cubes shine, let its name end with `_glow`, for example `crystal_glow`.

### 4. Save it

Choose **File, Save Project As** and save the model in the folder `config/tradescope/looks` of your game. Give it a short name with small letters, for example `amethyst.bbmodel`.

![Saving in Blockbench](stall-looks/step_4.png)

A stall has five levels. With one file, all levels look the same. For more, save several files: `amethyst_1.bbmodel` is for level 1, `amethyst_4.bbmodel` for level 4. A level without a file takes the one below it.

### 5. Read it into the game

The easiest way is singleplayer with cheats on. There Tradescope can also check whether all pictures of the game exist. On a server you need to be an operator, and the folder is that of the server. Type this, with the name of your file and the name your look should have:

```
/tradescope look import amethyst my_pack:amethyst
```

![What the game says](stall-looks/step_5.png)

If something does not fit, the chat says which part it is, where it is and what to do. Press **T** to read all lines. Correct it in Blockbench, save, and type the command again. If everything fits, there is now a folder in `config/tradescope/look_packs`.

### 6. Put it into your pack

Copy this folder into `datapacks` of your world and into `resourcepacks` of the game, and turn on the resource pack. With KubeJS copy its folders `data` and `assets` into `kubejs`. As many looks as you like can lie there together, even if their pictures have the same names. Then leave the world and open it again. The game may ask about experimental settings then. It does this once per world with many mods and data packs, choose **I know what I'm doing!**

![The new look in the window](stall-looks/step_6.png)

If you change the model later, type the command again, click **[Replace the model]** and copy the folder once more. The file with the name and the hint stays as you wrote it.

## Name, hint and unlocking

These are in `data/my_pack/tradescope/stall_looks/<name>.json`. After a change type `/reload`.

```json
{
  "name": "Dragon Hoard",
  "hint": "Defeat the fire dragon",
  "order": 60,
  "unlock": { "advancement": "my_pack:boss/fire_dragon" }
}
```

**Without `unlock` everybody has the look from the beginning.** Otherwise there are these ways:

- **An advancement:** `"unlock": { "advancement": "minecraft:end/kill_dragon" }`
- **Several advancements, all of them:** `"unlock": { "advancement": ["minecraft:end/kill_dragon", "minecraft:nether/all_effects"] }`
- **Several advancements, one is enough:** the same with `"any": true` behind the list
- **A command:** `"unlock": "command"`. Then only this command gives it to a player: `/tradescope look unlock <player> my_pack:dragon`
- **A quest:** take `"unlock": "command"` and let the quest run this command as its reward. This works with FTB Quests, KubeJS, ranks and events.
- **Several ways at once:** a list, for example `"unlock": ["command", { "advancement": "minecraft:end/kill_dragon" }]`

`/tradescope look lock <player> <look>` takes a look away again, `/tradescope look list <player>` shows what somebody has.

To change or turn off a look of Tradescope, make a file with the same name, for example `data/tradescope/tradescope/stall_looks/wither.json` with `"enabled": false`.

## Stalls for professions

A villager profession of a mod can get its own stall. Take the id of the profession as the name of the look, for example:

```
/tradescope look import baker my_mod:baker
```

All steps stay the same. Every merchant with this profession then has this stall. It needs no name, no hint and nothing to unlock, so there is no file for that.

Only different colors work too. Copy [market.json](../common/src/main/resources/data/tradescope/tradescope/stall_form/market.json) to `data/my_mod/tradescope/stall_form/baker.json` and write the colors to `assets/my_mod/tradescope/stall_looks/baker.json`. Then open the world again.

## Movement

Parts that turn or float are not possible yet. This is planned for a later version. Until then Tradescope tells you if a model has an animation, or a group whose name starts with `animated_` or `click_`.

## Common mistakes

| What you see | What to do |
|---|---|
| The look is not in the list | The file in `data` is missing or has a mistake. Type `/reload` and look for "The look" in `logs/latest.log` |
| The look is in the list but shows the market stall | The resource pack is not turned on, or the file in `assets` has another name than the one in `data` |
| The stall looks right, but you walk through it or the outline is wrong | You have to open the world again after adding a model. `/reload` is not enough |
| Pink and black squares | A picture is missing. A block is written like `minecraft:block/stone`, an item like `minecraft:item/apple` |
| "is neither in the game nor in a mod" | You loaded your own picture out of a folder called `textures`. Move it to another folder and load it again |
| "is turned by 30 degrees" | The game only knows 22.5 and 45 degrees |
| "The group is turned" | Turn the cubes in it instead, and set the rotation of the group to 0 |
| "is stretched or rescaled" | Turn off Rescale and make the cube larger |
| "Nobody has room behind the counter" | Something stands in the gray figure. Leave 10 x 10 pixels free around it |
| Other players see the market stall | They need the resource pack too. In a modpack put it into `kubejs/assets` |

## All fields

### Name and unlocking

`data/<pack>/tradescope/stall_looks/<name>.json`

| Field | What it does | Example |
|---|---|---|
| `name` | The name in the list. Without it, the name of the file | `"name": "Dragon Hoard"` |
| `hint` | How to get it, as long as the player does not have it | `"hint": "Defeat the fire dragon"` |
| `done` | What stands there once the player has it. Without it, the hint stays | `"done": "Fire dragon defeated"` |
| `order` | The place in the list, small numbers first. 100 if missing | `"order": 60` |
| `unlock` | How to get it, see above. **Without it everybody has the look from the beginning** | `"unlock": "command"` |
| `hidden` | `true`: nobody sees it in the list before having it | `"hidden": true` |
| `enabled` | `false`: the look is turned off | `"enabled": false` |
| `requires` | One mod or several. If one is missing, the look is not there | `"requires": ["create", "farmersdelight"]` |

`name`, `hint` and `done` can also be keys out of a language file.

### Colors

`assets/<pack>/tradescope/stall_looks/<name>.json`

| Field | What it changes |
|---|---|
| `counter` | The counter |
| `counter_master` | The counter on level 5, otherwise like `counter` |
| `posts` | The posts and beams |
| `cloth` | The red cloth of the roof and on the counter |
| `cloth_2` | The white cloth of the roof, from level 2 |
| `trim` | The small golden parts on level 5 |
| `emblem` | The picture on the front of the counter, from level 4 |
| `lantern` | The lanterns, here the name of the block: `minecraft:soul_lantern` |
| `side` | Barrels and crates beside the counter |
| `levels` | Other blocks for single levels: `"levels": { "1": { "cloth": "minecraft:block/gray_wool" } }` |

All but `lantern` are pictures of blocks or items, also of mods. Pictures of your own go to `assets/<pack>/textures/block/<picture>.png` and are written `<pack>:block/<picture>`.
