# Coins

Players can pay traders with bronze, silver and gold instead of emeralds. The money is kept in a purse that every player has, and goods can be traded piece by piece. This page is for server owners and pack developers.

## Turn them on

In `tradescope-server.toml` of the world:

| Setting | Meaning |
|---|---|
| `currency` | `AUTOMATIC` (default): emeralds, and with `preset = "RPG"` coins. `EMERALDS`: like in the game. `COINS`: coins, whatever the preset is. |
| `purseLimit` | So many of the largest coin fit into a purse, with all smaller ones on top. Default 99999 gold. |
| `purseLossOnDeath` | So many percent of the purse fall to the ground when a player dies. Default 0: the purse is safe. With `keepInventory` nothing falls. |

There are only these two ways. With emeralds nothing of all this exists: no purse, no coins in the lists, and every price is the one of the game. With coins emeralds are goods like everything else.

Emeralds or coins is decided when the server starts and stays that way until it stops, so no money ever changes in the middle of a trade. If you change `currency` or `preset` while the server is running, it counts from the next start, and operators read that in the chat. In singleplayer, close the world and open it again. The other settings here count at once.

You can go back whenever you like. The money in the purses and in the shops of players waits until coins are back. Rows of a shop with a price in money stop as long as there are none, and rows with a price in items go on.

## What changes for players

- **The same prices:** 10 bronze are 1 silver, 10 silver are 1 gold, and an emerald in an offer is 1 silver.
- **The purse:** everything traders pay goes into it. A player pays with the purse first and then with coins from the inventory. A click on the bag in the trade window or in the inventory opens a small window to take coins out or put them in. With [Gearscope](https://github.com/Drehverschluss/Gearscope) 0.6.0 or newer the bag is at the upper right of its window as well. A right click with coins in the hand puts them in as well, while sneaking all of them. In every trade window and in the own shop Shift and a click on coins puts this stack in.
- **Single pieces:** 6 bread for 1 silver are also 1 bread for 2 bronze. Everything is added up first and rounded once at the end, in favor of the trader. Stock and limits count every piece. Experience only comes when a whole trade is full, so many small trades never bring more than a large one.
- **Finer prices:** sales also work for goods that cost a single emerald, and found items bring bronze.
- **Nobody sees the money of others.** Another player only learns the amount that is on the table right now.

### Between two players

- In the window for trading with other players there is a line for the money of both sides. A click on the bag opens the small window to type an amount or to choose it with the arrows and the mouse wheel. It counts when you click Done.
- The amount comes out of the purse first, then out of coins in the inventory. What you get always goes into the purse, and there is no fee.
- Every change of an amount starts the quiet seconds again, and both have to agree once more. If somebody no longer has the money, or the purse of the other one has no room for it, nobody can trade, and the window says why.
- Coins can still be offered as items like everything else.

### At the shops of players

- A price is either an amount of money or one or two different items, never both. Click the empty place of the price to type an amount, or put coins on it. They stay in the hand: a price is only a note, and its place looks like a price tag.
- What customers pay lies in the shop until its owner collects it. For a row that buys something the owner pays money in before, and can take out at any time what was not used.
- A shop holds as much money as a purse, together with what was paid in. When it is full, nobody can buy there for money until its owner collects it.
- Collecting puts the money into the purse. What has no room there stays in the shop.
- If a shop is cleared away or destroyed by a command, its money waits for its owner like the goods of a cleared shop, see [marketplaces](marketplaces.md).

One amount in a trade or a price can be up to 999 of the largest coin, with all smaller ones on top.

## Emeralds

Traders do not take emeralds for their goods, and they never pay with them. Clerics buy emeralds for 5 bronze each, 16 a day. That is an entry in the trader file that comes with Tradescope, so you can change it in the editor (creative mode, open a cleric, level 1) or in your own [trader file](trader-files.md):

```json
{
  "trader": "minecraft:cleric",
  "mode": "add",
  "levels": {
    "1": {
      "buys": [
        { "id": "tradescope:emeralds", "item": "minecraft:emerald", "price": 1, "limit": 16, "per_day": 16, "xp": 1, "standing": true, "only_with": "coins" }
      ]
    }
  }
}
```

- **An old world:** if your players have saved emeralds, let clerics pay `"price": 1` as in this example. That is 10 bronze, exactly what an emerald was worth before, and nobody loses anything. Raise `limit` and `per_day` as well for a while.
- A file of yours that writes level 1 of the cleric anew decides about this entry too: without it, clerics do not buy emeralds.
- Emerald blocks are not bought. Players can craft emeralds out of them.

**Windows and machines that only know items** (the window of the game, the Red Merchant of Supplementaries, the auto trader of Easy Villagers) take the coin that is worth an emerald, one for each, and pay with it. There is no purse there, and prices are whole emeralds.

## Your own coins

Everything about the coins stands in one file of a data pack, `data/tradescope/tradescope/currency.json`. One to three coins are possible, also items of other mods:

```json
{
  "emerald_value": 50,
  "coins": [
    { "item": "minecraft:gold_nugget", "value": 1, "name": "Pennies" },
    { "item": "minecraft:gold_ingot", "value": 100, "name": "Crowns" }
  ]
}
```

- `value`: how much the coin is worth. Every value has to be a multiple of the smallest one.
- `emerald_value`: what an emerald in the offers of the traders is worth, in the same unit. Here a price of 3 emeralds is 1 crown 50 pennies.
- `name`: what amounts call it, a text or a translation key. Without it the item has its usual name.
- Changes count from the next start of the server. `/reload` already checks the file: if something in it is wrong, the log and operators read what it is. A server that starts with a wrong file uses the coins of Tradescope.
- What is in the purses is a number in the smallest coin. With other values the same number is worth something else.
- Renamed coins, or coins with any other data on them, are keepsakes and no money.

## Giving out coins

Traders are the only source of money. Tradescope puts no coins into chests and no mob drops them. If you want that, coins are usual items, and everything that can give items can give them.

**Keep in mind:** every coin you give out comes on top of what the [funds of the traders](trader-files.md#funds-how-much-money-a-trader-has) allow for a day. A few silver in each chest quickly are more than all traders together pay.

These examples are for the coins of Tradescope. They add something and leave the usual loot as it is.

### In chests

`data/mypack/loot_table/coins/dungeon.json`, half of the chests have 5 to 20 bronze and some of them silver:

```json
{
  "type": "minecraft:chest",
  "pools": [
    {
      "rolls": 1,
      "conditions": [ { "condition": "minecraft:random_chance", "chance": 0.5 } ],
      "entries": [
        { "type": "minecraft:item", "name": "tradescope:bronze_coin", "weight": 4, "functions": [ { "function": "minecraft:set_count", "count": { "min": 5, "max": 20 } } ] },
        { "type": "minecraft:item", "name": "tradescope:silver_coin", "weight": 1, "functions": [ { "function": "minecraft:set_count", "count": { "min": 1, "max": 3 } } ] }
      ]
    }
  ]
}
```

`data/mypack/loot_modifiers/dungeon_coins.json` puts it into the chests of dungeons:

```json
{
  "type": "neoforge:add_table",
  "conditions": [ { "condition": "neoforge:loot_table_id", "loot_table_id": "minecraft:chests/simple_dungeon" } ],
  "table": "mypack:coins/dungeon"
}
```

`data/neoforge/loot_modifiers/global_loot_modifiers.json` turns both modifiers of this page on:

```json
{ "replace": false, "entries": [ "mypack:dungeon_coins", "mypack:zombie_coins" ] }
```

### From mobs

`data/mypack/loot_table/coins/zombie.json`, one of four zombies that a player kills has 1 to 3 bronze:

```json
{
  "type": "minecraft:entity",
  "pools": [
    {
      "rolls": 1,
      "conditions": [ { "condition": "minecraft:killed_by_player" }, { "condition": "minecraft:random_chance", "chance": 0.25 } ],
      "entries": [
        { "type": "minecraft:item", "name": "tradescope:bronze_coin", "functions": [ { "function": "minecraft:set_count", "count": { "min": 1, "max": 3 } } ] }
      ]
    }
  ]
}
```

`data/mypack/loot_modifiers/zombie_coins.json`:

```json
{
  "type": "neoforge:add_table",
  "conditions": [ { "condition": "neoforge:loot_table_id", "loot_table_id": "minecraft:entities/zombie" } ],
  "table": "mypack:coins/zombie"
}
```

### With KubeJS

`kubejs/server_scripts/coins.js`. Whoever kills a witch gets 3 bronze right into the purse. What has no room there falls as coins:

```js
const TradescopeMoney = Java.loadClass('com.drehverschluss.tradescope.api.TradescopeMoney')

EntityEvents.death('minecraft:witch', event => {
  const player = event.source.player
  if (!player || !TradescopeMoney.isAvailable()) return
  const given = Number(TradescopeMoney.give(player, 3))
  if (given < 3) event.entity.block.popItem(Item.of('tradescope:bronze_coin', 3 - given))
})
```

### As a reward of a quest

- **As an item:** choose `tradescope:silver_coin` and its count as an item reward, like any other item.
- **Right into the purse:** a command reward with `/tradescope purse add @p 50` gives the player 50 of the smallest coin, that is 5 silver. In FTB Quests turn on "Elevated Permissions" for this reward, the command is only for operators.

## Commands

For operators. Amounts are numbers of the smallest coin: 123 is 1 gold 2 silver 3 bronze.

| Command | What it does |
|---|---|
| `/tradescope purse get <player>` | Tells you what is in the purse. |
| `/tradescope purse add <player> <amount>` | Puts money in and says how much of it had room. |
| `/tradescope purse take <player> <amount>` | Takes money out. If there is too little it takes nothing and fails. |
| `/tradescope purse set <player> <amount>` | Sets the purse to this amount. |

## For scripts and other mods

The class `com.drehverschluss.tradescope.api.TradescopeMoney`, its names and methods stay as they are. All amounts are in the smallest coin.

| Method | What it does |
|---|---|
| `isAvailable()` | Do players pay with coins at the moment? |
| `balance(player)` | What is in the purse. On a client only for its own player. |
| `has(player, amount)` | Is there at least this much? |
| `give(player, amount)` | Puts money in and returns how much of it had room. |
| `take(player, amount)` | Takes all of it, or returns `false` and takes nothing. |
| `coins()` | The coins and what each one is worth, the most valuable first. |
| `emeraldValue()` | What an emerald in the offers of the traders costs. |
| `showElsewhere(shown)` | For a mod that shows the purse in its own window: as long as this says yes, there is no bag in the inventory of the game. The bag in Gearscope stays. |
