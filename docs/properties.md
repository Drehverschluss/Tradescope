# Properties: buying everything with certain data

A trader can buy "all weapons with power level 4 to 7" instead of one exact item. What an item can be asked about are its **properties**: durability, enchantments, rarity, affixes and so on. Every property is a small JSON file, so a pack or a mod can add its own without any code.

Purchases with conditions work in [trader files](trader-files.md#purchases-with-conditions), the same way of writing is used for the question "Are you sure?" in [values.md](values.md). In the game there is a page for it in the editor: click a purchase and then "Conditions...".

## What is there already

| Name | What it is | Only with |
|---|---|---|
| `durability` | What is left in percent, rounded down. Without this condition everything counts except what is completely broken. With `"0+"` really everything counts. | |
| `enchantments` | On items and on enchanted books, with their levels | |
| `potion` | The potion in a bottle or on an arrow | |
| `trim_pattern`, `trim_material` | The trim of armor | |
| `goat_horn` | The sound of a goat horn | |
| `values` | Attack damage, armor and all other attributes, the same numbers as in the tooltip of the game | |
| `rarity` | What RarityCore shows for this very item, without that mod the rarity of Apotheosis. Usual items have a rarity too: to buy only loot, ask for any affix as well. | RarityCore or Apotheosis |
| `affixes`, `sockets`, `gems` | What Apotheosis writes on items | Apotheosis |
| `power_level` | The power level of Dungeon Difficulty | Dungeon Difficulty |
| `ftb_filter` | The text of a Smart Filter of FTB Filter System | FTB Filter System |

If a mod is missing, whatever asks about its properties is left out without a message and stays in the file.

## Conditions

```json
"with": {
  "power_level": "4-7",
  "rarity": { "any": ["epic", "legendary"] },
  "affixes": { "min": 2, "of": ["vampiric", "glacial", "piercing"] },
  "enchantments": { "sharpness": "4+" }
}
```

Everything in `with` has to fit.

| Value | Meaning |
|---|---|
| `5` | exactly 5 |
| `"4-7"` | from 4 to 7 |
| `"4+"` | 4 or more |
| `"epic"` | has this one |
| `"none"` | has none of them |
| `true`, `false` | is there, is not there |
| `{ "any": ["epic", "legendary"] }` | one of them is enough |
| `{ "all": ["mending", { "power": "4+" }] }` | all of them, here one with a level |
| `{ "min": 2, "of": ["vampiric", "glacial", "piercing"] }` | at least two of these |
| `{ "min": 1 }` | any, no matter which |
| `{ "sharpness": "4+" }` | the number behind a name |

Names without a mod mean the ones of the game: `"mending"` is `"minecraft:mending"`. For affixes and gems the last part is enough: `"vampiric"` means every affix that ends like that, for swords as well as for rings. The whole name means exactly one.

A property without a file works too, with the name of its data component. This asks for a number somewhere inside of `custom_data`:

```json
"with": { "minecraft:custom_data": { "some_mod.level": "3+" } }
```

## Values nobody has a file for

The editor also shows what other mods store on the example item, without any file. Whatever changes the tooltip of the item stands with the other conditions, because players can see it. Everything else (counters, cooldowns) is folded away under "More...". Names come from the tooltip and from the language file of the game if it is clear what is meant, otherwise you see the name the mod uses. Only what you see is made nicer: conditions are always about the value itself.

The small pencil beside such a value gives it a name for everybody. The editor writes the file from the next section to `config/tradescope/properties/<name>.json` and uses it at once. Pass that file on, or put it into a data pack.

## Your own property

Put a file into `data/<namespace>/tradescope/properties/<name>.json` of a data pack, with KubeJS into `kubejs/data/<namespace>/tradescope/properties/<name>.json`. The name of the file is the name in `with`. Mods can have the same file in their own jar. For a single server or pack it can also be `config/tradescope/properties/<name>.json`, that one counts before all others with the same name. `/reload` reads all of them again.

Say a mod called "Fancy Swords" writes this on its items: `fancyswords:blessing={kind:"fancyswords:holy",tier:3}`. Two files are enough:

`data/my_pack/tradescope/properties/blessing.json`

```json
{
  "requires": "fancyswords",
  "component": "fancyswords:blessing",
  "path": ["kind"],
  "list": "blessings",
  "text": "blessing.%n.%p",
  "name": "Blessing",
  "for": ["#minecraft:swords"]
}
```

`data/my_pack/tradescope/properties/blessing_tier.json`

```json
{
  "requires": "fancyswords",
  "component": "fancyswords:blessing",
  "path": ["tier"],
  "name": "Tier of the blessing",
  "hint": "Goes from 1 to 5.",
  "for": ["#minecraft:swords"]
}
```

Now a trader can want `{ "match": "#minecraft:swords", "with": { "blessing": "holy", "blessing_tier": "3+" }, "price": 20 }`, and the editor has a list with all blessings and a field for the tier.

| Setting | Meaning | If it is missing |
|---|---|---|
| `component` | The data component it stands in, or a list of them. Everything that is there counts together. | required, except with `built_in` |
| `path` | The way to the value inside of the component, as a list of names. A dot in a name is fine: `["dd.rsf"]`. Lists on the way are searched completely. | the whole component |
| `list` | Every name there is, so that the editor can show a list and wrong names are reported. Either a registry of the game (`"minecraft:enchantment"`) or a folder of data packs (`"affixes"` reads `data/<any mod>/affixes/**.json`). Files whose conditions are not met are not in it. | any text is possible, the editor offers what it finds in the language file |
| `text` | Pattern for the translation key of a name: `%s` is the whole name, `%n` the mod, `%p` the rest with dots | the name from the language file if it is clear, otherwise the name itself, made readable |
| `names` | Names of your own for single entries: `{ "fancyswords:holy": "Holy" }`, text or translation key | |
| `numbers` | `false` if the numbers behind the names do not mean anything to a player | `true` |
| `several` | `true` if an item can have more than one of them. Then the editor offers "any", "none" and "at least". | `false` |
| `name`, `hint` | What it is called, and one more sentence. Text or translation key. | the name of the file, nothing |
| `for` | Items and item tags it makes sense for. The editor uses it for the list behind "+ Property". | all items |
| `order` | Smaller numbers come first in the editor and at the trader | 100 |
| `shop_level` | The level a player's shop needs to ask for it, from 1 to 5: one number, or `{ "any": 3, "one": 5, "several": 5 }`, see [below](#shops-of-players) | 1 |
| `requires` | The mod it belongs to. Without that mod the file is ignored without a message. | |
| `built_in` | Instead of `component`: `"durability"`, `"rarity"`, `"attributes"` or `"ftb_filter"`. These cannot be read from a component. | |

What is wrong with a file is in the log, and operators see how many problems there are after `/reload`.

**What the lists show:** for enchantments and the affixes of Apotheosis only what at least one of the chosen items can have. The game and the mods say it themselves, so it is also right if a mod changes the rules. For "All items" and books everything is there. What is on the example or already ticked always stays, with a note if none of the items can have it. The trader editor has "More..." at the end of the list for the rest, because loot and commands can do more.

What can never be together on one item, like Sharpness and Smite, moves to the end of the list with "or" behind it. Point at it to see what it cannot be together with. If you tick it anyway, one of the two is enough. "At least" never goes higher than what fits on one item. All of this only helps you choose: files are read as they are, and the server refuses nothing because of it.

## Shops of players

Players can buy with conditions at their own shop too: "Conditions..." below something the shop wants. It is the same page and the same check as for traders, only simpler: there are no values without a file and only groups of Tradescope instead of all item tags. What a player can ask for grows with the level of the shop:

| Level | New |
|---|---|
| 1 | Only this item, durability, potions, trims, goat horns |
| 2 | Enchantments: any, none, or a single one with its level, also on books |
| 3 | Groups like "Swords", rarity, any affix or none |
| 4 | Several enchantments at once, attack damage and other values, power level, sockets, gems |
| 5 | "All items", single affixes, filters of FTB Filter System |

Whatever comes with a higher level is in the list with a lock and the level. Packs can change all of it:

- `shop_level` in the file of a property. One number counts for everything. `{ "any": 3, "one": 5, "several": 5 }` makes a difference between "any" or "none", a single entry or number, and more than one entry at once. What is left out is the same as the one before it, `any` is 1.
- `groupLevel` and `everythingLevel` in the server settings for groups and "All items". `filterLevels = false` turns the whole rule off.
- Operators in creative mode can use everything on every level, and what they have made goes on without them.

**When something is not possible any more:** the same is true for every row, also without conditions: if the goods, a part of the price, a payment or earnings belong to a mod that is not there, they stay in the shop as they were saved, and the row stops. An owner who does not want to wait can throw them away in the window of the shop, after a question. If you hide an entry in [the lists](#shorter-lists), raise a level, or a mod or a property is gone, rows of players that ask for it stop at once. They are never deleted, and they never go on without the condition. Customers see such a row in grey, the owner sees the reason and can change the row or take out what was paid in. As soon as it is possible again, the row goes on by itself.

Players keep templates too. They belong to the player and are saved with the world, so they are the same at all of their shops, and nobody else sees them. The level of the shop in front of the player decides how many there can be, 2, 4, 6, 8 or 10 (`shopTemplates` in the server settings). Nobody loses one at a shop with a lower level. If a template has something this shop cannot do yet, that part is left out and the window says from which level on it works.

## Templates

In the editor for traders "Templates" above the conditions keeps what you have ticked under a name, so you can use it at the next trader. A template is only copied: changing or deleting it later changes no trader. Item, price, count and picture are not part of it. If the chosen items cannot have something (bread has no affixes) or a mod is missing, that part is left out and the editor says so.

Each template is a small file on the server, `config/tradescope/templates/<name>.json`:

```json
{
  "name": "Good loot",
  "with": {
    "power_level": "4-7",
    "rarity": "epic"
  }
}
```

Everybody who may use the editor sees the same ones. The cross behind a name deletes a template, only the second click counts. To pass one on, copy the file and type `/reload`. A replaced or deleted template goes to `config/tradescope/backup/templates/`. A file that cannot be read is skipped, with a line in the log, and never overwritten.

## Shorter lists

The lists in the editor always show what is really in the game. To hide entries nobody should choose, type `/tradescope lists scan` (operators only). It writes one file for each property with a list, for example `config/tradescope/lists/affixes.json`:

```json
{
  "ironforged": true,
  "vampiric": true,
  "windswept": false
}
```

Write `false` behind everything you want to hide and type `/reload`. A new scan only adds what is new and never changes your settings. Entries of a mod that is missing right now stay in the file. Trader files with a hidden entry still work, and the editor still shows it where it is ticked. Players cannot use it at their shops any more, see [above](#shops-of-players).

## Groups

In the editor "for" offers the groups the example belongs to: the item tags in `data/tradescope/tags/item/groups/` and the ones for [found items](values.md). Add items to them, or a file of your own in that folder of a data pack for a new group. Its name comes from the translation key `tag.item.tradescope.groups.<name>`, without one the name of the file is shown.
