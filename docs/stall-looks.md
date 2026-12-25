# Your own looks for market stalls

Players can choose how their own market stall looks. Tradescope brings Market, Nether, End and Wither, and Create for packs with this mod. This page shows how to add your own, for a modpack or a server. You need no programming.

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
- Turn a cube around one axis only, by 22.5 or 45 degrees. Parts that move are free of this, see [Movement](#movement).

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
| `animated_...` | Parts that move, see [Movement](#movement) |
| `click_...` | Places players can click, see [Parts to click](#parts-to-click) |

All other names are free. For lanterns and candles, copy the ones in the template and move them. To get another kind, give them a picture with the name of the block, for example `soul_lantern` or `purple_candle`.

### 3. Choose the pictures

You can draw your own pictures in Blockbench. You can also use those of the game and of mods:

1. Open the file `1.21.1.jar` with 7-Zip. It is in the folder `versions/1.21.1` of your Minecraft launcher. For a mod take its jar.
2. Copy the folder `assets` out of it to a place you like.
3. In Blockbench click **Import Texture** and choose a picture, for example `assets/minecraft/textures/block/deepslate_tiles.png`.

![Pictures in Blockbench](stall-looks/step_3.png)

Always load them out of this folder. Then Tradescope knows that they belong to the game: your pack only names them, and they follow the resource packs of the players.

Fire, lava, magma, portals, end rods, shroomlights, sea lanterns and lit redstone lamps shine at night by themselves. To make one of your own cubes shine, let its name end with `_glow`, for example `crystal_glow`. With `_night` it only shines while candles burn too, for example `window_night`. A number behind it also lights up the surroundings, from 1 to 15 like the blocks of the game: `window_night_12`. If your model has a second picture with the same name and `_off`, for example `window` and `window_off`, the second one is shown while the cube does not shine. Both need the same size.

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
- **Every advancement of a mod:** `"unlock": { "advancement": "create:*" }`. These are all advancements of `create` a player can see in the game. Recipes do not count, and neither do the secret ones. The list is made again with every `/reload`, so you never have to change it
- **Every secret advancement of a mod:** `"unlock": { "advancement": "create:*", "hidden": true }`
- **A command:** `"unlock": "command"`. Then only this command gives it to a player: `/tradescope look unlock <player> my_pack:dragon`
- **A quest:** take `"unlock": "command"` and let the quest run this command as its reward. This works with FTB Quests, KubeJS, ranks and events.
- **Several ways at once:** a list, for example `"unlock": ["command", { "advancement": "minecraft:end/kill_dragon" }]`

As long as a player does not have a look that needs several advancements, the window shows how far it is, for example "62 / 85". Which secret ones are missing is never shown. If a mod has no advancements at all, nobody gets its look this way.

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

Parts of your stall can turn, float, nod or beat their wings, like the dragon of the End stall. You make the movement in Blockbench, and Tradescope plays it. You need Blockbench 5 or newer.

![A crystal that turns and floats in the game](stall-looks/moving.gif)

These steps let a crystal turn and float.

### 1. Put the part into its own group

Make a new group and give it a name that starts with `animated_`, for example `animated_crystal`. Put all cubes into it that should move together. Leave a little room around them, so they do not touch anything while they turn.

In this group you can turn cubes to any angle and around several axes. Groups inside of it can move too, for example the tip of a wing.

### 2. Set the pivot point

Click the group and set its **Pivot Point**. The part turns around this point. For a crystal it is the middle, for a wing the joint, for a head the neck.

![The group and its pivot point](stall-looks/move_1.png)

### 3. Make the animation

1. Click **Animate** at the top right.
2. Click the plus under **Animations** and call the animation `idle`. Right-click it and set **Loop Mode** to **Loop**. The number beside the plus is the length: write 4, for 4 seconds.
3. Click your group on the right. It appears in the timeline.

### 4. Set the keyframes

1. Go to second 0 in the timeline and click the plus beside **Rotation**. All values stay 0.
2. Go to second 4, click the plus again and set **Y** to 360. The crystal now turns around once.
3. Click the plus beside **Position** at the seconds 0, 2 and 4. Set **Y** to 1.5 at second 2. The crystal now floats up and down.
4. Choose how it moves from one keyframe to the next: **Linear** for the rotation, so it turns evenly, and **Smooth** for the position.

![The animation in Blockbench](stall-looks/move_2.png)

Press the space bar to watch it. The end has to look like the beginning, otherwise it jumps.

### 5. Something that happens now and then

Make a second animation and call it `sometimes`, with **Loop Mode** set to **Play Once**. It plays once and then waits between 8 and 20 seconds, at every stall on its own. It is added to `idle`, so both can move the same group. Let all values begin and end at 0 (size at 1), otherwise it jumps.

For another pause, write this into `assets/my_pack/tradescope/stall_looks/<name>.json`. If there is no such file, make it:

```json
{
  "pause": [5, 10]
}
```

The numbers are seconds, the shortest and the longest pause.

### 6. Save it and read it in

Save the model and go on with [step 5 above](#5-read-it-into-the-game). There is nothing else to do.

### Good to know

- Nobody bumps into a part that moves, and clicks go through it, unless you make it a [part to click](#parts-to-click).
- While it moves, a part may stick out of the pink box by 3 pixels.
- One or two moving things per level are enough. More looks restless.
- Players see the movement up to 32 blocks away. They can change this or turn it off, then every part stands as you built it. So hide things like steam inside of another part, and let the animation bring them out.
- A size of 0 makes a part invisible.
- Only groups with `animated_` can move, only with numbers, not with formulas. Particles and inverse kinematics are not possible, and sounds only for parts to click.
- Blockbench does not show glowing, real candle flames, particles and the pause. You see those in the game.

## Parts to click

Players can use parts of your stall with a right click: a lever, a crank, a bell. This only changes how the stall looks. It gives no redstone and has nothing to do with the trade. Read [Movement](#movement) first.

![A pinwheel and a bell on the counter](stall-looks/clicking.gif)

There are two kinds:

- **A switch** goes on and off and stays that way, also after a restart. Here it is the pinwheel.
- **A press** does something once. Here it is the bell.

These steps build both on the template.

### 1. Build the two parts

1. Make a group `animated_wheel` with four sails, and set its **Pivot Point** to the middle of the wheel.
2. Make a group `animated_bell` with the bell, and set its **Pivot Point** to the top of the bell.

### 2. Say where to click

1. Make a group `click_wheel`. The name after `click_` is free, but remember it.
2. Put one cube into it that is as large as the whole wheel. It needs no picture, nobody ever sees it in the game.
3. Do the same with `click_bell` around the bell. Make the cube large enough for all of its way.

![The place to click in Blockbench](stall-looks/click_1.png)

This cube stands still and must not be turned. Do not put its group into one that moves, and keep it inside of the pink box.

### 3. Make the bell ring

Make an animation `bell_on` with **Loop Mode** set to **Play Once** and a length of 1.2 seconds. Let `animated_bell` swing with some keyframes for **Rotation**, and end where it began.

A part with only `_on` is a press. As long as it moves, another click does nothing.

### 4. Make the wheel turn

1. Make an animation `wheel_run` with **Loop Mode** set to **Loop** and a length of 3 seconds. Turn `animated_wheel` once around: **Z** is 0 at the beginning and 360 at the end.
2. Make an animation `wheel_on` with **Play Once** and a length of 1.5 seconds.
3. Make an animation `wheel_off` with **Hold On Last Frame** and a length of 1.5 seconds.

A part with `_on` and `_off` is a switch. It is on when somebody puts down the stall. `_run` plays as long as it is on. `_on` and `_off` can move something too, for example a lever. `_off` has to begin where `_on` ends, and the other way around.

### 5. Let it slow down

Without this step the wheel never stops. Choose `wheel_off` and click the button **Animate Effects** above the timeline. A row **Effects** appears. Click the plus beside **Instructions** at second 0 and write into the field **Script**:

```
v.tempo = 0; v.dauer = 1.5;
```

`tempo` is how fast `_run` plays then: 0 stands still, 1 is normal, 2 is twice as fast. `dauer` is how many seconds it takes to get there. Write `v.tempo = 1; v.dauer = 1.5;` into `wheel_on` the same way. This is the only instruction there is.

![The instruction in Blockbench](stall-looks/click_2.png)

The wheel stops wherever it is, and goes on from there.

### 6. Add sounds

Click the plus beside **Sound** in the same row and write the name of a sound of the game into the field **Effect**, for example `minecraft:block.bell.use`. The game knows all names: type `/playsound` and a space. Sounds of mods work too. If the mod is missing, it stays quiet. Two sounds at the same second are possible.

Sounds only work in `_on` and `_off`.

### 7. Let it ring when somebody buys

Read the model in as in [step 5 of your own model](#5-read-it-into-the-game). Then open `data/my_pack/tradescope/stall_looks/<name>.json` in the new folder and add one line:

```json
{
  "name": "Pinwheel",
  "sale": "bell"
}
```

Now the bell also rings after every trade at the stall. While it still rings, the next trade does not start it again. This only works with a press, not with a switch. A level without this part stays quiet.

### Pictures that move

The star on the counter shines. For this, make a picture whose frames stand below each other, here 16 pixels wide and 64 high for four frames. In Blockbench open the **Properties** of the picture. Set **UV Size** to 16 x 16, then every face shows one frame, and **Frame Time** to the number of ticks for each frame. 20 ticks are one second.

### Good to know

- The owner chooses under **Set up** who may click: everybody or only the owner.
- A player has to be as near as for every other block. In front of a part to click only this part gets an outline.
- A switch can also have `wheel_sometimes`. It plays now and then, but only while the switch is on.
- Another level can have other parts. If two levels have a switch with the same name, it stays on or off when the stall grows.
- German names work too: `klick_`, `_an`, `_aus`, `_lauf` and `_zwischendurch`.

### Looks that need a mod

If your model uses pictures of another mod, Tradescope writes this mod into the files by itself, for example `"requires": "create"`. For a look with other colors you can write the line yourself. Without this mod the look is not there, and nobody sees pink squares. A player who had chosen it gets the market stall, and the look back when the mod is back. Never copy pictures of a mod into your pack, only use them by their name.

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
| A part does not move | The name of its group has to start with `animated_`, and the animation has to be called `idle` or `sometimes`, or belong to a [part to click](#parts-to-click). Look also at **Parts move from** in the settings of Tradescope |
| "Animations only work with files of Blockbench 5" | The file is from an older version. Open it in Blockbench 5 and save it |
| "has a name that does nothing" | Call the animation `idle` or `sometimes`, or for a part to click its name with `_on`, `_off`, `_run` or `_sometimes` |
| "does nothing" at a `click_` group | The animation with `_on` is missing, or its name is written differently |
| "there is no group" | An animation belongs to a part to click, but the group `click_` with this name is missing |
| "Nobody can hit it there" | The place to click sticks out of the blocks of the stall. Make it smaller |
| A click does nothing | Wait until the part stands still. Or the owner has set it to **Parts: Only me** |
| "moves the group" or "moves the single part" | Put the cubes into a group whose name starts with `animated_`, and move this group |
| "is a formula" | Write a number into this keyframe |
| "has two values at the same time" | Delete the keyframe and make it again |
| "sticks out ... at second ..." | Look at this second in Blockbench, and make the part smaller or move it less |
| "jumps" | Only a hint. The first and the last keyframe should be the same. If the part looks the same there, for example a star after a quarter turn, all is well |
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
| `sale` | The [part to click](#parts-to-click) that moves after every trade | `"sale": "bell"` |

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
| `pause` | Only for [your own model](#movement): seconds between two times of the animation `sometimes`, `"pause": [8, 20]` if missing |

All but `lantern`, `levels` and `pause` are pictures of blocks or items, also of mods. Pictures of your own go to `assets/<pack>/textures/block/<picture>.png` and are written `<pack>:block/<picture>`.
