# Changelog

## 0.1.1

NeoForge 1.21.1 · client & server

**Faster windows**

- All windows of Tradescope cost much less FPS while they are open. A full trade window or your own shop is drawn in less than half the time, about as fast as the trade window of the game, and looks exactly the same as before.

**Settings**

- A new settings screen under Mods, Tradescope, Config, with every setting in one place: pages on the left, switches, sliders and fields on the right. The first page shows all styles with a preview.
- Every change counts at once. **Cancel** takes all of them back, **Defaults** resets the page you see.
- In your own world the settings of the server are there too. On other servers you can read them, and the screen says why you can't change them.
- Settings on "Automatic" show what that means right now, and settings that have no effect at the moment say why.
- If you change the preset or the currency, you see what counts until the world is opened again, and you can leave the world right away.

**Small things**

- Messages about a single shop no longer say "1 shops".

**Shops with shaders**

- Pillars, walls and goods beside a lantern no longer glow white. Before, everything bright in the same block looked like a lamp, with a hard edge above and below.
- Every lantern and every candle at a shop now shines exactly like a real one, also two of them in the same block. With shaders that have colored light, the soul lanterns of the End and Wither skins bathe the shop in turquoise light at night, like real soul lanterns do.
- Soul lanterns at a shop now go on and off like its candles: with the light on automatic they are only lit at night and when it rains, and always in the Nether and the End. By day the End and Wither skins keep their own colors. All other lanterns are always lit.
- The light fades softly from one block to the next instead of changing in steps.
- A shop no longer gets brighter while it is being rebuilt, and its lanterns keep coloring their surroundings.
- Tested with Iris 1.8.12 and 1.8.14-beta.1. With a version of Iris that works differently, shops look like in 0.1.0.
- Without shaders, shops look the same as before.

## 0.1.0

NeoForge 1.21.1 · client & server

**Initial release**

**The trade window**

- A new window for every trader: buy, sell and swap items, and settle everything in one single trade. What you sell lowers the price, and if it is worth more than what you buy, you get the difference.
- Every offer is one row with its price, the old price if it changed, the remaining stock and your discount or surcharge. Point at the row and a hint like a price tag shows the name, the price with pictures, the usual price crossed out, why it differs, how much is left and what a click does.
- Traders can want everything with certain properties, for example any weapon with sharpness 3 or better. Point at such an offer to see what is asked for and which of your items fit. They only go on the table when you offer them yourself.
- Search the goods by name, see in the "Wants" section what the trader takes, or point at an item in your inventory to see which offers take it.
- When something is not possible, the window tells you why.
- Your inventory works like in a chest, in the windows for traders, shops and trades with other players, and in the trader editor: pick up, split, spread, double-click, number keys, throw away. Inventory mods work there too.
- Shift-click a stack to offer it, or put the item at your mouse down on the table or on the offer that wants it. A right click puts down the smallest step.
- What you offer stays in your inventory until you confirm the trade, pale and with a green tick. Pick it up and it leaves the table. The server checks and settles every trade, all or nothing.
- Nothing is taken from your hotbar by itself, only money and what you offer from there.
- Roll new offers for a villager nobody has traded with yet. Only this one villager changes, all others keep their offers. Servers can turn this off or exclude traders.
- If somebody else is trading with a trader, a click tells you who it is, and the other player sees that you are waiting.
- Three styles: Vanilla, Hudscope and Ashen. Choose one in the settings with a preview, or go back to the window of the game. Every style looks the same, whatever resource packs you use, only items, tooltips and the font come from them. Resource packs can add their own styles.

**Selling what you find** (off by default)

- Weaponsmiths, armorers, toolsmiths, fletchers and clerics buy the gear you find: weapons, armor, tools, bows, jewelry and relics. What they pay depends on the material, the rarity and the durability.
- A row "Found items" in the trade window shows what each item in your inventory is worth. Only the trader tells you, so you will not see it anywhere else.
- Pay for goods with what you have found, the rest comes in emeralds.
- Nothing is sold by mistake: found items only go on the table when you offer them yourself, the window warns you if there is still a gem in one, and legendary, mythical and unique items, parts of a set and whatever a pack adds to a tag need a second click.

**A limit for each day** (off by default)

- Every player has an own amount of everything for each day, so nobody can buy it away from you. All traders with the same profession in a village count together: ten farmers do not bring ten times as much.
- Each offer shows how much is left for you today. When you have had enough, the row says so, and the hint tells you when there is more and why the next farmer has nothing left either.
- Everything is new at sunrise, however long a day is in your world. Sleep through the night as usual, only skipping day after day brings nothing.
- Wandering traders and goblins have one amount for you for as long as they stay.
- Prices never go up because somebody has bought a lot, and all discounts together end at 50 percent.

**Funds of the traders** (off by default)

- Traders only have so much money for you each day: 16 emeralds at a novice, up to 64 at a master. It stands small below your own money, for example "Funds 60/64". All traders with the same profession in a village share it, and everybody has an own amount.
- Only money that is really paid out counts. When a trader has none left, your things still pay for goods.
- If the money is not quite enough, you can sell anyway: the window tells you what you get and what it is worth, and asks before you agree. It never lets you give something away that brings you nothing.
- Shift-click only puts as much on the table as the trader can pay for.
- In up to three villages a day traders of the same profession pay you money. The window tells you before the last one, and in the next village it tells you why.

**Sales** (off by default)

- On some days a trader sells one or two of the goods for 20 to 40 percent less, until the next sunrise. That is drawn once for each profession in a village, so everybody sees the same sale. Villagers need level 3 for it, wandering traders and goblins can have one for as long as they stay.
- A small golden % sign hangs above the head of a trader with a sale, also behind the counter of a shop. As soon as you see the name of the trader, the sign is gone. It never shows through walls. You choose in the settings from how far you see it, or turn it off.
- In the window the sign of the goods is golden and the old price is crossed out. The hint at the row says how much less it is and until when, in gold.
- Come back often and you get a sale of your own: after five days on which you have traded with the same profession in a village, one of the goods costs less for you alone, the one you have bought most often if possible. It waits until you come. Five small dots at the top of the window show how far you are.
- On some days a trader who buys found items looks for one kind, like swords or helmets, and pays 50 percent more for its rarity. You only find out in the window: the row says so, and the values of these items are golden.

**Coins and a purse** (off by default)

- Pay with bronze, silver and gold instead of emeralds. All prices stay the same: 1 emerald is 1 silver, 10 bronze are 1 silver and 10 silver are 1 gold.
- What you earn goes right into your purse, so there is always room for it in your inventory. The bag in the trade window gets fuller with your money. Click it, or the one in your inventory, to take out coins or put them in, or Shift-click coins in any trade window. With Gearscope 0.6.0 or newer it is in that window as well.
- Buy and sell single pieces: a right click takes 1 bread for 2 bronze instead of 6 for 1 silver. Many small trades never bring more than a large one.
- Your purse is safe when you die, and nobody else sees how much is in it.
- Offer money to other players: click the bag in the window for trading, type the amount, and it is swapped together with the items. After every change of an amount the five seconds start again.
- Set prices in money at your own shop, for example 2 gold 5 silver for a sword. What you sell lands in the shop and goes into your purse when you collect it, and for what you want to buy you pay money in before. Prices in items still work.
- Emeralds are something to sell then: clerics buy them for 5 bronze each, 16 a day.
- Sales also work for goods that cost only 1 silver, and what you find brings bronze too.

**Mystery goods** (at the gambler, and at traders a pack or server owner gives them to)

- Buy something nobody knows: an unknown weapon, ranged weapon, armor, tool or book. It turns into a real item as soon as it lies in your inventory, with a short light and a sound that is nicer for rare finds.
- With mods of the RPG Series there are eight more: one-handed and two-handed weapons, staves, shields, magic, melee and archery armor, and jewelry. With Apotheosis some finds have affixes that fit to your world tier, and with RarityCore you see at once how rare something is.
- Most finds are ordinary, some are enchanted, and with a lot of luck you get netherite, a trident or a book with three enchantments. Nobody tells you how likely that is.
- When somebody finds something very rare, everybody online reads it in the chat. Point at the item to see all of it. Turn these lines and the sounds off in the settings if you like.
- The price is the same for everybody, and there is no way back: traders buy neither closed mystery goods nor what came out of them. Other players do.
- In chests, backpacks and in creative mode they stay closed, so they make good presents and rewards.

**The gambler** (off by default)

- Now and then a hooded trader turns up near you in the overworld and sells mystery goods: an unknown tool and an unknown ranged weapon. You hear his dice when he is close. He is a villager in clothes of his own, so resource packs like Fresh Animations move him like all others.
- After 40 minutes he moves on. In a boat or a minecart he waits, however long the journey takes, and he never leaves in the middle of a trade. Only somebody who parks him in a boat for three hours loses him.
- Craft his own shop out of a new empty one, bring him there by boat or place it beside him, and he stays. With every purchase he learns and sells better things, over five levels up to master, and his shop grows with him. Dismissed he keeps his level, his goods and his stock.
- The best he has as a master is the Unknown Treasure: it can be anything the others are, but never a book, with much better chances and always enchanted.
- With a limit for each day it counts for all gamblers together, however many shops you have.
- Monsters do not care about him, but he can die like everybody else. He drops nothing.
- The longer he has not been there, the more likely he comes. On average it takes a little more than three hours of playing, however long a day is in your world. Near a gambler, in his shop or on his way, no other one turns up. With FTB Chunks he stays away from the claims of others.

**Trading with other players**

- Sneak and right-click another player to ask for a trade. Talk in the window and swap everything in one step.
- Nobody sees your inventory by itself. Only when both of you tick "Show inventories?", you see each other's, and if one of you removes the tick, both are hidden again. It counts for this one trade. A setting ticks it for you.
- Ctrl + click one of your items to show it in the chat of the window, with its whole tooltip. It is not an offer and does not restart the countdown.
- After every change neither of you can confirm for five seconds, so nothing can be swapped out at the last moment.
- While an item hangs at your mouse you have not agreed, and only a click on the button trades.
- Players can only trade boxes and backpacks with each other while they are empty, also at shops, because nobody sees everything that is inside. Servers can allow full shulker boxes and bundles.
- While a trade window is open, items stay on the ground, so nobody can fill up your inventory while you trade. You pick them up as soon as you close it.

**Your own shop**

- Place a shop with a preview that shows where it fits and what is in the way, and turn it with R. You stand behind the counter yourself.
- Sell your own goods and set the price yourself, in one or two different items. Your shop can also buy things for you with what you have paid in. Others can trade there even while you are offline, and your earnings wait in the shop.
- Goods and earnings lie in your shop like in a chest: put items in, take out a stack or half of it, or Shift-click them into your inventory. Shift-click in your inventory fills up the goods or makes new ones.
- Prices and wanted items look like price tags. They are only notes: your item stays in your hand, a click takes its whole number and a right click counts one more.
- Your shop can buy everything with certain properties instead of one exact item, for example "all bows with full durability for 20 emeralds" or "three epic rings for a gem". Choose an example, say what it stands for and tick what matters. What you can ask for grows with the level of your shop: durability and potions from the start, then enchantments, groups and rarities, several enchantments at once and values like attack damage, and in the end all items and single affixes.
- See what you have sold: a small message slides in with the item, the price and the buyer, and several sales in a row become one. After your next login you read once what happened while you were away.
- When something is sold out, a payment is used up, a shop is full or a row has stopped, a small box stays at the edge of the screen until you click it away in your inventory, or until you have fixed it. It never covers JEI, REI or EMI. Choose all messages, only the summary or none, their place and their sound in the settings.
- If a mod is removed, your shop keeps its items safe until it is back, in goods, payments and earnings. A row that needs them stops instead of taking something else. If the mod never comes back, you can throw them away.
- Keep conditions as templates and use them again at all of your shops, from 2 on level 1 up to 10 on level 5. A cross behind each one deletes it.
- The shop gains experience with your customers and grows from level 1 to 5, with a new look and more places on every level.
- Write up to four lines above your shop, with colors, bold and italic.
- Lanterns and candles give real light and shine with shaders. Candles go on in the evening and when it rains.
- Shops build themselves up from the bottom to the top when you place them or when they get another level or skin. You can turn this off.
- Nobody breaks a shop by accident: hitting it does nothing, and explosions, pistons and machines cannot move or break it. Only the owner can take it down, and operators in creative mode.
- Each player can sell their own goods at three shops, shops with a villager do not count. Servers can change that.

**Skins for your shop**

- Unlock three skins by playing: Nether when you enter the Nether, End when you defeat the Ender Dragon and Wither when you defeat the Wither. They burn and glow, and parts of them move: the dragon beats its wings, crystals float and skulls look around.
- With Create installed there is a fourth one, from a hand crank to a steam engine. You unlock it by completing every advancement of Create, the hidden ones are not needed.
- Click the cranks, brakes, sluices and the steam whistle of the Create skin. Everybody nearby sees and hears the same. You decide whether everybody can use them at your shop or only you.
- Skins are only for shops where players sell their own goods. Make your own ones: change the colors with one small file, or build a model in Blockbench, with moving parts and parts to click. See [docs/shop-skins.md](docs/shop-skins.md).
- Skins can be unlocked by everything the statistics of the game count: defeat 10,000 zombies, mine 1,000 diamond ores, ride 5 km or play for 10 hours. What you did before counts too, and the window shows how far you are. When several players defeat something together, these conditions count for everybody who has hurt it. End and Wither, as they come with Tradescope, go to whoever strikes last.
- The statistics of the game show your sales at your own shops, the emeralds or coins earned with them, your purchases at shops of others and your trades with other players. Sales count while you are offline too.
- Operators change how players get a skin with one command, `/tradescope skin condition`, without a file and without `/reload`. Skins can be turned off in the server config, shops with one show the Market skin until it is allowed again.
- `/tradescope skin pack` makes one resource pack out of all your own skins, for servers without a modpack. Whoever does not have the pictures of a skin sees the Market skin, and the window says why.

**Villagers at shops**

- Bring a villager next to a shop, take it in and trade with it as usual. It keeps its offers, stock, level, name and discounts, and you can let it go at any time. If the mod its profession comes from is removed, the shop keeps the villager safe until the mod is back.
- Every villager profession of the game has its own shop. It grows with the level of the villager, from 1 to 5.
- Shops for the ten professions of More Villagers too, from a geode to an igloo that becomes a snowman. They are only there if More Villagers is installed.
- Shops for seven professions of the RPG Series: the wizard merchant under a giant hat, the monk with a bell tower and a fountain, the archery artisan, the arms dealer in a wagon, the luthier, the jeweler and the innkeeper with a bed upstairs. Each one is there as soon as its own mod is: Wizards, Paladins, Archers, Rogues, Bards, Jewelry or Loot & Explore.

**Marketplaces**

- Operators can mark areas where every player can place a shop to sell their own goods, even at a protected spawn. The ways between the shops stay free.
- Operators can clear a shop away. Servers can also have this done for owners who have not been online for a while, this is off by default. Nothing is lost: the shop and everything in it wait for the owner.
- See [docs/marketplaces.md](docs/marketplaces.md).

**For modpacks and servers**

- Let traders buy found items with one setting: `preset = "rpg"` or `buyFoundItems` in the server settings. Tradescope works out the values itself from traders, recipes and stats, so nobody can buy something and sell it for more. Change every value, surcharge and buyer with a small file, and choose which items need a second click. See [docs/values.md](docs/values.md).
- Give every player an own amount for each day with the same setting or with `dailyLimit`. Change how much it is, how large a village is, when a new day begins and where discounts end in the server settings, or set the amount of a single offer with `per_day` in a trader file or "Daily" in the editor. The limit also counts in the window of the game.
- Decide how much money traders have for each player and day, with the same setting or with `funds`: by level, for traders without levels, and in how many villages they pay. `funds` in a trader file or "Funds" in the editor sets it for one kind of trader, and 0 means it never pays money. Emeralds that other mods add to a sale come out of the funds as well.
- Bring sales into your pack with the same setting, or one by one with `sales`, `regularSales` and `demand`. Change how likely they are, how much less things cost, how many goods it is, the level it takes, the days for an own sale and how much more traders pay for what is in demand. `"sale": false` in a trader file leaves out a trader or a single offer. A sale never goes below what another trader pays for the same goods, also not after a recipe, and all discounts together still end at the limit.
- Let players pay with coins with the same setting or with `currency`. Both only change when the server restarts, in singleplayer when you open the world again, so no money ever changes in the middle of a trade, and operators read in the chat that a change is waiting. You can always go back, the money in purses and shops waits until there are coins again. Use the coins of Tradescope or items of any other mod, decide what an emerald is worth, how much fits into a purse and whether players lose some of it when they die. Prices in trader files can be parts of an emerald, for example 0.5, and the editor shows them as coins. `/tradescope purse` reads and changes the money of a player, and scripts can do the same. Tradescope never puts coins into the world itself, the examples in [docs/coins.md](docs/coins.md) show how your pack can.
- Sell mystery goods at any trader with one line in a trader file, for example `{ "mystery": "tradescope:weapon" }`. Five kinds are ready, and eight more with the RPG Series. Make your own ones in creative mode: take "New mystery goods" out of the tab "Tradescope", right-click, click the icon with a sword (you keep it), type a name and save. The window shows everything that can come out, lets you switch single things off, set the chances for all goods or only for these, and opens 1000 of them for a try. Then put the item into the editor of a trader, a chest or a quest. The list in the editor names a few things that can be inside and who sells them already, and a cross behind your own ones deletes them, after a question and with a backup. Item tags, enchantment tags and loot tables work as well, and with FTB Filter System a Smart Filter. With RarityCore there are seven levels with its names and colors, with Apotheosis you set how many finds have affixes, also out of loot tables, and with Dungeon Difficulty their power level: off, always the same range, or the world tier of the player and something on top. Whatever a pack puts into one of the tags of these kinds always counts. Scripts can change what comes out with an event. Chances and content stay on the server and are never sent to players. `/tradescope mystery give` hands them out as rewards, `/tradescope mystery test` tries them out. See [docs/trader-files.md](docs/trader-files.md#mystery-goods).
- `/tradescope sale start` begins a sale for a market day: for one profession or all traders, everywhere or only in one village, with your own discount and number of days. `stop` ends it, `show` tells you what is on sale around you, and `regular` sets the days of a regular customer. They work from the console and from command blocks, and a sale survives a restart.
- `/tradescope limits show` and `/tradescope limits reset` tell you what a player has traded today and how much money the traders have paid, and give it back. `/tradescope village` shows the village you are in and its traders.
- `/tradescope values show` tells you what the item in your hand is worth and why. `/tradescope check` finds goods in your pack that cost less at one trader than another one pays.
- Edit traders in the game: in creative mode a pencil in the trade window opens the editor. It shows the whole list a kind of trader draws its offers from, not only what this one has right now. Click a place with an item to note it down, you keep the item. Change goods, prices, stock and chances, press Save, and it counts for this kind of trader in all your worlds, for example for all farmers. Traders that are there already keep the goods they have, until you roll new offers for this one or, as an operator, for all traders of its kind. Only levels that have changed are rolled again, and it reaches traders in places nobody has loaded too. A changed price, count or stock reaches them too, but only in offers they have rolled from your saved list. The last 10 versions are kept as a backup, and servers can allow the editor only for operators.
- Let traders buy everything with certain properties instead of one exact item: put an example into the editor, choose what it stands for (this item, swords, weapons, everything) and tick what matters, like durability, enchantments, attack damage or armor. Your inventory shows at once what fits. Lists only show enchantments and affixes these items can have, and they tell you which ones can never be on one item together. Choose the picture of the offer too: the items that fit one after the other, a fixed one, or one veiled in violet. Keep conditions as a template and use them again at the next trader.
- The editor also finds what other mods write on an item: whatever you can see in the tooltip is there to choose, with names and lists from the language file where they are clear. A small pencil gives such a value your own name for everybody. Packs and mods can add more properties with a small file. `/tradescope lists scan` writes the lists the editor offers, so you can hide what nobody should choose. Players at their shops cannot use it either: whatever asks for it stops until you allow it again, and nothing in it is lost. See [docs/properties.md](docs/properties.md).
- Traders without levels, like the wandering trader and the goblins of Goblin Traders, draw their offers from pools. Add your own pools with a click, each with its own name, goods and chance.
- Trader files: one small JSON file for each trader, in `config/tradescope/traders` or in a data pack, with random goods, item tags, goods only for villagers of some biomes and goods that need an advancement. Without files every trader keeps the normal offers. See [docs/trader-files.md](docs/trader-files.md).
- `/tradescope export` writes ready-made files with everything a kind of trader can offer now, as a start for your own.
- `/tradescope gambler` shows how long the gambler has not been there and how likely he comes next, `/tradescope gambler spawn` lets him come at once. How often he comes, how far away from another one, how long he stays and how long he waits in a boat are settings, and he has a spawn egg.
- Your own traders: one small file with a name, clothes, a shop and how often they turn up, and a trader file with what they sell and want. `/tradescope traders` lists them, lets one come and gives their eggs. See [docs/own-trader](docs/own-trader) for a hunter to copy.
- `/tradescope shops release all` counts the villagers at shops. With `confirm` behind it, it lets them out, also in places nobody has loaded, and shows which shops still have something in them. Use it before you remove Tradescope: villagers, goods and earnings that are still in a shop are gone together with the mod. The gambler belongs to Tradescope and goes with it in any case.

**Mod compatibility** (all optional)

- Apotheosis and RarityCore: rarities make found items worth more, and rare gear without a recipe has a value too. Traders can ask for a rarity, affixes, sockets and gems.
- Dungeon Difficulty: traders can ask for a power level.
- FTB Filter System: put a Smart Filter into the trader editor, and the trader buys whatever it lets through.
- Statscope: the value of a found item stands in the footer of its tooltip.
- JEI, REI and EMI: the keys for recipes and uses work in the trade window. Drag items from the list into the trader editor and into your own shop.
- Mouse Tweaks, Inventory Sorter, Trash Slot, Quark, Immersive UI and Highlighter work with your inventory in all windows for trading, in your own shop, in the trader editor and in the window for mystery goods.
- More Villagers, Goblin Traders and the RPG Series: the trade window, trader files and the editor work with their traders.
- Villager API: offers changed by its packs stay as they are, and the editor and exported files take them over. If something cannot be taken over, the editor tells you before you save.
- Reliquified Artifacts: the Villager Hat still multiplies the goods you buy. With funds, the emeralds it adds to a sale end where the money of the trader ends.
- Easy Villagers: right-click an empty shop with a villager you have picked up, and it moves in.
- FTB Chunks: shops can only be placed on your own claim or on a marketplace, and everybody can buy at them there. Servers can change where shops can be placed.
- FTB Teams: your shop gains no experience when members of your own party trade there. Servers can change that.
- MineColonies and Create: builders and schematics never copy the goods, earnings or level of a shop.

**Good to know**

- Everybody who joins a server with Tradescope needs it too. With Tradescope you can still join servers without it and simply get the trade window of the game.
