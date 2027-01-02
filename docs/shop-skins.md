# Your own skins for shops

Players can choose the skin of their own shop. Tradescope brings Market, Nether, End and Wither, and Create for packs with this mod. This page shows how to add your own, for a modpack or a server. You need no programming.

There are two ways:

- **[Different colors](#different-colors-in-5-minutes):** the Market skin made of other blocks. This takes 5 minutes.
- **[Your own model](#your-own-model):** a shop you build in Blockbench.

A skin only changes the picture. It is for the shops of players, not for shops with a trader. For those see [Shops for professions](#shops-for-professions).

## Different colors in 5 minutes

![A shop made of prismarine](shop-skins/ocean.png)

1. Download the folder [example_pack](shop-skins/example_pack). It holds the skin in the picture.
2. Copy the folder `example_pack` to two places: into `datapacks` of your world, and into `resourcepacks` of the game. With KubeJS you only need one: copy the two folders `data` and `assets` into `kubejs`.
3. Open the game and turn on the resource pack under Options, Resource Packs. With KubeJS you skip this step.
4. Open your world, open your own shop, click **Set up** and then **Skin**. There is "Ocean".
5. Now make it yours. Open `assets/my_pack/tradescope/shop_skins/ocean.json` with a text editor and change the blocks:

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

You can leave out every line. What is missing stays as on the Market skin. All [fields](#colors) are at the end of this page.

The name of the file is the name of the skin. For a second skin, copy both files called `ocean.json` and give them a new name, for example `forest.json`. Both files need the same name.

## Your own model

![A shop from Blockbench in the game](shop-skins/amethyst.png)

You need [Blockbench](https://www.blockbench.net), which is free, and the file [shop_template.bbmodel](shop-skins/shop_template.bbmodel).

### 1. Open the template

Start Blockbench, choose **File, Open Model** and take `shop_template.bbmodel`.

![The template in Blockbench](shop-skins/step_1.png)

The pink box is the room your shop has: 3 blocks wide, 2 deep and 5 high. The pink arrow lies in front of the shop. The gray figure is the owner. None of the three is part of the shop in the game.

### 2. Build your shop

Change, delete and add cubes as you like. Two rules:

- Stay inside the pink box. A roof may stick out by 2 pixels, and the corner of a turned cube may reach 2 pixels into the ground.
- Turn a cube around one axis only, by 22.5 or 45 degrees. Parts that move are free of this, see [Movement](#movement).

![The groups in Blockbench](shop-skins/step_2.png)

On the right you see groups. Some names have a meaning, so put your cubes in the right one:

| Group | What it is for |
|---|---|
| `counter` | The counter. The outline follows it when a player looks at the shop |
| `posts` | The posts, also part of the outline |
| `lanterns` | Lanterns. The game shows its real lanterns there, and they give light |
| `candles` | Candles, the same way. With the light on automatic, candles and soul lanterns are only lit at night and when it rains, all other lanterns always |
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

![Pictures in Blockbench](shop-skins/step_3.png)

Always load them out of this folder. Then Tradescope knows that they belong to the game: your pack only names them, and they follow the resource packs of the players.

Fire, lava, magma, portals, end rods, shroomlights, sea lanterns and lit redstone lamps shine at night by themselves. To make one of your own cubes shine, let its name end with `_glow`, for example `crystal_glow`. With `_night` it only shines while candles burn too, for example `window_night`. A number behind it also lights up the surroundings, from 1 to 15 like the blocks of the game: `window_night_12`. If your model has a second picture with the same name and `_off`, for example `window` and `window_off`, the second one is shown while the cube does not shine. Both need the same size.

### 4. Save it

Choose **File, Save Project As** and save the model in the folder `config/tradescope/skins` of your game. Give it a short name with small letters, for example `amethyst.bbmodel`.

![Saving in Blockbench](shop-skins/step_4.png)

A shop has five levels. With one file, all levels look the same. For more, save several files: `amethyst_1.bbmodel` is for level 1, `amethyst_4.bbmodel` for level 4. A level without a file takes the one below it.

### 5. Read it into the game

The easiest way is singleplayer with cheats on. There Tradescope can also check whether all pictures of the game exist. On a server you need to be an operator, and the folder is that of the server. Type this, with the name of your file and the name your skin should have:

```
/tradescope skin import amethyst my_pack:amethyst
```

![What the game says](shop-skins/step_5.png)

If something does not fit, the chat says which part it is, where it is and what to do. Press **T** to read all lines. Correct it in Blockbench, save, and type the command again. If everything fits, there is now a folder in `config/tradescope/skin_packs`.

### 6. Put it into your pack

Copy this folder into `datapacks` of your world and into `resourcepacks` of the game, and turn on the resource pack. With KubeJS copy its folders `data` and `assets` into `kubejs`. As many skins as you like can lie there together, even if their pictures have the same names. Then leave the world and open it again. The game may ask about experimental settings then. It does this once per world with many mods and data packs, choose **I know what I'm doing!**

![The new skin in the window](shop-skins/step_6.png)

If you change the model later, type the command again, click **[Replace the model]** and copy the folder once more. The file with the name and the hint stays as you wrote it.

## Name, hint and unlocking

These are in `data/my_pack/tradescope/shop_skins/<name>.json`. After a change type `/reload`.

```json
{
  "name": "Dragon Hoard",
  "hint": "Defeat the fire dragon",
  "order": 60,
  "unlock": { "advancement": "my_pack:boss/fire_dragon" }
}
```

**Without `unlock` everybody has the skin from the beginning.** Otherwise there are these ways:

- **An advancement:** `"unlock": { "advancement": "minecraft:end/kill_dragon" }`
- **Several advancements, all of them:** `"unlock": { "advancement": ["minecraft:end/kill_dragon", "minecraft:nether/all_effects"] }`
- **Several advancements, one is enough:** the same with `"any": true` behind the list
- **Every advancement of a mod:** `"unlock": { "advancement": "create:*" }`. These are all advancements of `create` a player can see in the game. Recipes do not count, and neither do the secret ones. The list is made again with every `/reload`, so you never have to change it
- **Every secret advancement of a mod:** `"unlock": { "advancement": "create:*", "hidden": true }`
- **Something the game counts:** `"unlock": { "killed": "minecraft:zombie", "count": 10000 }`, see [below](#what-the-game-counts)
- **A command:** `"unlock": "command"`. Then only this command gives it to a player: `/tradescope skin unlock <player> my_pack:dragon`
- **A quest:** take `"unlock": "command"` and let the quest run this command as its reward. This works with FTB Quests, KubeJS, ranks and events.
- **Several ways at once:** a list, for example `"unlock": ["command", { "advancement": "minecraft:end/kill_dragon" }]`

As long as a player does not have a skin that needs several advancements or a lot of something, the window shows how far it is, for example "62 / 85". Which secret advancements are missing is never shown. If a mod has no advancements at all, nobody gets its skin this way.

What a player has unlocked stays, also when you change the condition later.

`/tradescope skin lock <player> <skin>` takes a skin away again, `/tradescope skin list <player>` shows what somebody has.

To change a skin of Tradescope, make a file with the same name, for example `data/tradescope/tradescope/shop_skins/wither.json`.

### What the game counts

The game counts nearly everything a player does. Open **Statistics** in the game menu to see it. Every number in there can unlock a skin, and everything from before counts too.

| What | Example |
|---|---|
| `killed` (or `kill`) | `"unlock": { "killed": "minecraft:zombie", "count": 10000 }` |
| `killed_by` | `"unlock": { "killed_by": "minecraft:creeper", "count": 10 }` |
| `mined` | `"unlock": { "mined": "minecraft:diamond_ore", "count": 1000 }` |
| `crafted` | `"unlock": { "crafted": "minecraft:cake", "count": 100 }` |
| `used` | `"unlock": { "used": "minecraft:bread", "count": 500 }` |
| `broken`, tools that wear out | `"unlock": { "broken": "minecraft:iron_pickaxe", "count": 20 }` |
| `picked_up` | `"unlock": { "picked_up": "minecraft:nether_star" }` |
| `dropped` | `"unlock": { "dropped": "minecraft:diamond" }` |
| `custom`, everything under **General** | `"unlock": { "custom": "minecraft:traded_with_villager", "count": 500 }` |

Without `count` one is enough. More that works:

- **A tag:** `"killed": "#minecraft:undead"` or `"mined": "#c:ores"`. All of them are added up
- **All monsters:** `"killed": "monsters"`
- **Several things, all of them:** `{ "killed": ["minecraft:zombie", "minecraft:skeleton"], "count": 100 }`. With `"any": true` one of them is enough
- **Another number for each:** `{ "killed": { "minecraft:zombie": 10000, "minecraft:skeleton": 5000 } }`
- **Several kinds, all of them:** `{ "killed": { "minecraft:zombie": 100 }, "mined": { "minecraft:diamond_ore": 50 } }`
- **Time and distance:** `{ "custom": "minecraft:play_time", "count": "10h" }` or `{ "custom": "minecraft:horse_one_cm", "count": "5km" }`. Possible are `s`, `min`, `h`, `m` and `km`. Without a unit it is what the game counts: ticks, centimeters, and tenths for damage
- **Mods:** creatures, blocks and items of mods work like those of the game. If a mod counts something of its own, write its full name, for example `"some_mod:petted"`

With `killed` everybody counts who has hurt the creature and is online when it dies, also with arrows, spells, pets and summoned creatures. The game itself only counts the one who strikes last. So a whole group gets the skin for a boss together. This starts when the skin is there, earlier the game has only counted the last strike.

Some bosses of mods do not die like other creatures. Most of them still count for everybody who has hurt them. If one does not, take an advancement for it, that is the safe way.

Tradescope counts four things of its own, they are under **General** too:

| Name | What it counts |
|---|---|
| `tradescope:shop_sales` | Sales at the own shops, also while the owner is offline |
| `tradescope:shop_emeralds` | Emeralds earned with them. With [coins](coins.md) the money counts as what it is worth in emeralds, and players read it as an amount in coins |
| `tradescope:shop_purchases` | Purchases at shops of other players |
| `tradescope:player_trades` | Trades with other players |

For example `"unlock": { "custom": "tradescope:shop_sales", "count": 100 }`. Buying at your own shop never counts.

If you leave out `hint`, the window writes it by itself: "Defeat: Zombie (10,000)". If the game does not know a name, `logs/latest.log` says so, and nobody gets the skin that way.

### Set it with a command

You do not need a file to change how players get a skin. An operator can type it, and the game suggests everything:

```
/tradescope skin condition tradescope:wither kill minecraft:zombie 10000
/tradescope skin condition tradescope:wither custom minecraft:play_time 10h
/tradescope skin condition tradescope:wither advancement minecraft:end/kill_dragon
/tradescope skin condition tradescope:wither command
/tradescope skin condition tradescope:wither always
/tradescope skin condition tradescope:wither reset
```

It counts at once and also for the skins of Tradescope. It is saved in `config/tradescope/skins.json`, so it comes along with a modpack, and it wins over `unlock` in the file of the skin. `reset` goes back to that file. For several conditions write them into `skins.json` yourself, the same way as behind `unlock`, and type `/reload`:

```json
{
  "tradescope:wither": { "killed": { "minecraft:wither": 3, "minecraft:warden": 1 } }
}
```

### Turn skins off

Write their names into `disabledSkins` in `tradescope-server.toml`, for example `disabledSkins = ["tradescope:wither"]`. It counts as soon as you save the file. Nobody can choose these skins then, shops that have one show the Market skin, and both come back when you take the name out. `"enabled": false` in the file of a skin does the same.

## On a server

In a modpack you do not need this: there the pictures are part of the pack, and every player has them. Without a modpack the server can hand them out. The game does that itself when somebody joins.

1. Make your skins as above. Their folders lie in `config/tradescope/skin_packs` of the server. Put skins with only other colors there too, each in its own folder.
2. Copy these folders into `datapacks` in the world folder of the server.
3. Type `/tradescope skin pack`. This makes one file out of all pictures, `config/tradescope/skin_packs.zip`, and the chat shows its SHA-1. Click it to copy it.
4. Upload the zip to a place with a direct download link. If you open the link in a browser, the download has to start at once, without another page.
5. Write these lines into `server.properties`, with your own link and SHA-1:

```properties
resource-pack=https://example.com/skin_packs.zip
resource-pack-sha1=0123456789abcdef0123456789abcdef01234567
require-resource-pack=false
```

6. Start the server again.

Everybody who joins is asked now and sees your skins after saying yes. Whoever says no sees the Market skin and can trade as usual. With `require-resource-pack=true` only players who say yes can join.

After every change make the zip again, upload it and write in the new SHA-1. The same skins always give the same SHA-1, so if it has not changed, there is nothing to do. The zip only holds your own files. Pictures of the game and of mods are only named in it.

## Shops for professions

A villager profession of a mod can get its own shop. Take the id of the profession as the name of the skin, for example:

```
/tradescope skin import baker my_mod:baker
```

All steps stay the same. Every trader with this profession then has this shop. It needs no name, no hint and nothing to unlock, so there is no file for that.

Tradescope already brings shops for the professions of the game, for More Villagers, and for seven of the RPG Series: `wizards:wizard_merchant`, `paladins:monk`, `archers:archery_artisan`, `rogues:arms_merchant`, `bards_rpg:luthier`, `jewelry:jeweler` and `loot_n_explore:innkeeper`. All others stand at a normal shop until you make one.

A shop can show pictures of other mods. If one of them is not there, for example because a pack has removed it, nothing is shown in its place.

Only different colors work too. Copy [market.json](../common/src/main/resources/data/tradescope/tradescope/shop_form/market.json) to `data/my_mod/tradescope/shop_form/baker.json` and write the colors to `assets/my_mod/tradescope/shop_skins/baker.json`. Then open the world again.

## Movement

Parts of your shop can turn, float, nod or beat their wings, like the dragon of the End skin. You make the movement in Blockbench, and Tradescope plays it. You need Blockbench 5 or newer.

![A crystal that turns and floats in the game](shop-skins/moving.gif)

These steps let a crystal turn and float.

### 1. Put the part into its own group

Make a new group and give it a name that starts with `animated_`, for example `animated_crystal`. Put all cubes into it that should move together. Leave a little room around them, so they do not touch anything while they turn.

In this group you can turn cubes to any angle and around several axes. Groups inside of it can move too, for example the tip of a wing.

### 2. Set the pivot point

Click the group and set its **Pivot Point**. The part turns around this point. For a crystal it is the middle, for a wing the joint, for a head the neck.

![The group and its pivot point](shop-skins/move_1.png)

### 3. Make the animation

1. Click **Animate** at the top right.
2. Click the plus under **Animations** and call the animation `idle`. Right-click it and set **Loop Mode** to **Loop**. The number beside the plus is the length: write 4, for 4 seconds.
3. Click your group on the right. It appears in the timeline.

### 4. Set the keyframes

1. Go to second 0 in the timeline and click the plus beside **Rotation**. All values stay 0.
2. Go to second 4, click the plus again and set **Y** to 360. The crystal now turns around once.
3. Click the plus beside **Position** at the seconds 0, 2 and 4. Set **Y** to 1.5 at second 2. The crystal now floats up and down.
4. Choose how it moves from one keyframe to the next: **Linear** for the rotation, so it turns evenly, and **Smooth** for the position.

![The animation in Blockbench](shop-skins/move_2.png)

Press the space bar to watch it. The end has to look like the beginning, otherwise it jumps.

### 5. Something that happens now and then

Make a second animation and call it `sometimes`, with **Loop Mode** set to **Play Once**. It plays once and then waits between 8 and 20 seconds, at every shop on its own. It is added to `idle`, so both can move the same group. Let all values begin and end at 0 (size at 1), otherwise it jumps.

For another pause, write this into `assets/my_pack/tradescope/shop_skins/<name>.json`. If there is no such file, make it:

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

Players can use parts of your shop with a right click: a lever, a crank, a bell. This only changes how the shop looks. It gives no redstone and has nothing to do with the trade. Read [Movement](#movement) first.

![A pinwheel and a bell on the counter](shop-skins/clicking.gif)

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

![The place to click in Blockbench](shop-skins/click_1.png)

This cube stands still and must not be turned. Do not put its group into one that moves, and keep it inside of the pink box.

### 3. Make the bell ring

Make an animation `bell_on` with **Loop Mode** set to **Play Once** and a length of 1.2 seconds. Let `animated_bell` swing with some keyframes for **Rotation**, and end where it began.

A part with only `_on` is a press. As long as it moves, another click does nothing.

### 4. Make the wheel turn

1. Make an animation `wheel_run` with **Loop Mode** set to **Loop** and a length of 3 seconds. Turn `animated_wheel` once around: **Z** is 0 at the beginning and 360 at the end.
2. Make an animation `wheel_on` with **Play Once** and a length of 1.5 seconds.
3. Make an animation `wheel_off` with **Hold On Last Frame** and a length of 1.5 seconds.

A part with `_on` and `_off` is a switch. It is on when somebody puts down the shop. `_run` plays as long as it is on. `_on` and `_off` can move something too, for example a lever. `_off` has to begin where `_on` ends, and the other way around.

### 5. Let it slow down

Without this step the wheel never stops. Choose `wheel_off` and click the button **Animate Effects** above the timeline. A row **Effects** appears. Click the plus beside **Instructions** at second 0 and write into the field **Script**:

```
v.tempo = 0; v.dauer = 1.5;
```

`tempo` is how fast `_run` plays then: 0 stands still, 1 is normal, 2 is twice as fast. `dauer` is how many seconds it takes to get there. Write `v.tempo = 1; v.dauer = 1.5;` into `wheel_on` the same way. This is the only instruction there is.

![The instruction in Blockbench](shop-skins/click_2.png)

The wheel stops wherever it is, and goes on from there.

### 6. Add sounds

Click the plus beside **Sound** in the same row and write the name of a sound of the game into the field **Effect**, for example `minecraft:block.bell.use`. The game knows all names: type `/playsound` and a space. Sounds of mods work too. If the mod is missing, it stays quiet. Two sounds at the same second are possible.

Sounds only work in `_on` and `_off`.

### 7. Let it ring when somebody buys

Read the model in as in [step 5 of your own model](#5-read-it-into-the-game). Then open `data/my_pack/tradescope/shop_skins/<name>.json` in the new folder and add one line:

```json
{
  "name": "Pinwheel",
  "sale": "bell"
}
```

Now the bell also rings after every trade at the shop. While it still rings, the next trade does not start it again. This only works with a press, not with a switch. A level without this part stays quiet.

### Pictures that move

The star on the counter shines. For this, make a picture whose frames stand below each other, here 16 pixels wide and 64 high for four frames. In Blockbench open the **Properties** of the picture. Set **UV Size** to 16 x 16, then every face shows one frame, and **Frame Time** to the number of ticks for each frame. 20 ticks are one second.

### Good to know

- The owner chooses under **Set up** who may click: everybody or only the owner.
- A player has to be as near as for every other block. In front of a part to click only this part gets an outline.
- A switch can also have `wheel_sometimes`. It plays now and then, but only while the switch is on.
- Another level can have other parts. If two levels have a switch with the same name, it stays on or off when the shop grows.
- German names work too: `klick_`, `_an`, `_aus`, `_lauf` and `_zwischendurch`.

### Skins that need a mod

If your model uses pictures of another mod, Tradescope writes this mod into the files by itself, for example `"requires": "create"`. For a skin with other colors you can write the line yourself. Without this mod the skin is not there, and nobody sees pink squares. A player who had chosen it gets the Market skin, and the chosen one back when the mod is back. Never copy pictures of a mod into your pack, only use them by their name.

## Common mistakes

| What you see | What to do |
|---|---|
| The skin is not in the list | The file in `data` is missing or has a mistake. Type `/reload` and look for "The skin" in `logs/latest.log` |
| The skin is in the list but shows the Market skin | The resource pack is not turned on, or the file in `assets` has another name than the one in `data` |
| The shop looks right, but you walk through it or the outline is wrong | You have to open the world again after adding a model. `/reload` is not enough |
| Pink and black squares | A picture is missing. A block is written like `minecraft:block/stone`, an item like `minecraft:item/apple` |
| "is neither in the game nor in a mod" | You loaded your own picture out of a folder called `textures`. Move it to another folder and load it again |
| "is turned by 30 degrees" | The game only knows 22.5 and 45 degrees |
| "The group is turned" | Turn the cubes in it instead, and set the rotation of the group to 0 |
| A part does not move | The name of its group has to start with `animated_`, and the animation has to be called `idle` or `sometimes`, or belong to a [part to click](#parts-to-click). Look also at **Parts move from** in the settings of Tradescope |
| "Animations only work with files of Blockbench 5" | The file is from an older version. Open it in Blockbench 5 and save it |
| "has a name that does nothing" | Call the animation `idle` or `sometimes`, or for a part to click its name with `_on`, `_off`, `_run` or `_sometimes` |
| "does nothing" at a `click_` group | The animation with `_on` is missing, or its name is written differently |
| "there is no group" | An animation belongs to a part to click, but the group `click_` with this name is missing |
| "Nobody can hit it there" | The place to click sticks out of the blocks of the shop. Make it smaller |
| A click does nothing | Wait until the part stands still. Or the owner has set it to **Parts: Only me** |
| "moves the group" or "moves the single part" | Put the cubes into a group whose name starts with `animated_`, and move this group |
| "is a formula" | Write a number into this keyframe |
| "has two values at the same time" | Delete the keyframe and make it again |
| "sticks out ... at second ..." | Look at this second in Blockbench, and make the part smaller or move it less |
| "jumps" | Only a hint. The first and the last keyframe should be the same. If the part looks the same there, for example a star after a quarter turn, all is well |
| "is stretched or rescaled" | Turn off Rescale and make the cube larger |
| "Nobody has room behind the counter" | Something stands in the gray figure. Leave 10 x 10 pixels free around it |
| Other players see the Market skin, or read that they do not have the pictures | They need the resource pack too. In a modpack put it into `kubejs/assets`, otherwise see [On a server](#on-a-server) |
| "Two folders have the same file" | Two skins in `skin_packs` have the same name. Give one of them another |

## All fields

### Name and unlocking

`data/<pack>/tradescope/shop_skins/<name>.json`

| Field | What it does | Example |
|---|---|---|
| `name` | The name in the list. Without it, the name of the file | `"name": "Dragon Hoard"` |
| `hint` | How to get it, as long as the player does not have it. Without it the text comes from `unlock` | `"hint": "Defeat the fire dragon"` |
| `done` | What stands there once the player has it. Without it, the hint stays | `"done": "Fire dragon defeated"` |
| `order` | The place in the list, small numbers first. 100 if missing | `"order": 60` |
| `unlock` | How to get it, see above. **Without it everybody has the skin from the beginning** | `"unlock": "command"` |
| `hidden` | `true`: nobody sees it in the list before having it | `"hidden": true` |
| `enabled` | `false`: the skin is turned off, like in [`disabledSkins`](#turn-skins-off) | `"enabled": false` |
| `requires` | One mod or several. If one is missing, the skin is not there | `"requires": ["create", "farmersdelight"]` |
| `sale` | The [part to click](#parts-to-click) that moves after every trade | `"sale": "bell"` |

`name`, `hint` and `done` can also be keys out of a language file.

### Colors

`assets/<pack>/tradescope/shop_skins/<name>.json`

| Field | What it changes |
|---|---|
| `counter` | The counter |
| `counter_master` | The counter on level 5, otherwise like `counter` |
| `posts` | The posts and beams |
| `cloth` | The red cloth of the roof and on the counter |
| `cloth_2` | The white cloth of the roof, from level 2 |
| `trim` | The small golden parts on level 5 |
| `emblem` | The picture on the front of the counter, from level 4 |
| `lantern` | The lanterns, here the name of the block: `minecraft:soul_lantern`. They are always lit, also soul lanterns |
| `side` | Barrels and crates beside the counter |
| `levels` | Other blocks for single levels: `"levels": { "1": { "cloth": "minecraft:block/gray_wool" } }` |
| `pause` | Only for [your own model](#movement): seconds between two times of the animation `sometimes`, `"pause": [8, 20]` if missing |

All but `lantern`, `levels` and `pause` are pictures of blocks or items, also of mods. Pictures of your own go to `assets/<pack>/textures/block/<picture>.png` and are written `<pack>:block/<picture>`.
