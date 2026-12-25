# Changelog

## 0.1.0

*In development, not released yet.*

NeoForge 1.21.1 · client & server

**Initial release**

**The trade window**

- A new window for every merchant: buy, sell and swap items, and settle everything in one single trade. What you sell lowers the price, and if it is worth more than what you buy, you get the difference.
- Every offer is one row with its price, the old price if it changed, the remaining stock and your discount or surcharge.
- Search the goods by name, see in the "Wants" section what the merchant takes, or point at an item in your inventory to see which offers take it.
- When something is not possible, the window tells you why.
- Your items stay in your inventory until you confirm the trade. The server checks and settles every trade, all or nothing.
- Nothing is taken from your hotbar by itself, only money and what you click there.
- Roll new offers for villagers nobody has traded with yet. Servers can turn this off or exclude merchants.
- Click a busy merchant to read who is trading there. The other player sees that you are waiting.
- Three styles: Vanilla, Hudscope and Ashen. Choose one in the settings with a preview, or go back to the window of the game. Resource packs can add their own styles.

**Trading with other players**

- Sneak and right-click another player to ask for a trade. You see what the other one offers, talk in the window and swap everything in one step.
- After every change nobody can confirm for five seconds, so nobody can swap something out at the last moment.
- Boxes and backpacks only change hands empty, because nobody sees everything that is inside. Servers can allow full shulker boxes and bundles.
- Nothing is picked up from the ground while a trade window is open, so nobody can fill your inventory while you trade.

**Your own market stall**

- Place a market stall with a preview that shows where it fits and what is in the way, and turn it with R. Your own skin stands behind the counter.
- Sell your goods for one or two items, or let your stall buy things for you. Others can trade there even while you are offline, and the stall collects your earnings.
- The stall gains experience with your customers and grows from level 1 to 5, with a new look and more places on every level.
- Write up to four lines above your stall, with colors, bold and italic.
- Lanterns and candles give real light and shine with shaders. Candles go on in the evening and when it rains.
- Stalls build themselves up from the bottom to the top when you place them or when they get another level or look. You can turn this off.
- Nobody breaks a stall by accident: hitting it does nothing, and explosions, pistons and machines cannot move or break it. Only the owner can take it down, and operators in creative mode.
- Each player can sell at three stalls. Servers can change that.

**Looks for your stall**

- Unlock the looks Nether, End and Wither by playing. They glow at night and move: the dragon beats its wings, crystals float and skulls look around.
- A look for Create, from a hand crank to a steam engine, for everybody who completes every advancement of Create except the hidden ones. It is only there if Create is installed.
- Click the cranks, brakes, sluices and the steam whistle of the Create stall. Everybody nearby sees and hears the same.
- Make your own looks: change the colors with one small file, or build a model in Blockbench, with moving parts and parts to click. See [docs/stall-looks.md](docs/stall-looks.md).

**Villagers at market stalls**

- Bring a villager next to a stall, take it in and trade with it as usual. It keeps its offers, stock, level, name and discounts, and you can let it go at any time.
- Every villager profession of the game has its own stall with five levels that grows with the villager.
- Stalls for the ten professions of More Villagers too, from a geode to an igloo that becomes a snowman. They are only there if More Villagers is installed.

**Marketplaces**

- Operators can mark areas where everybody can place a stall, even at a protected spawn. The ways between the stalls stay free.
- Stalls can be cleared away by an operator, or by themselves when the owner has been away for long. Everything in them lies ready for the owner.
- See [docs/marketplaces.md](docs/marketplaces.md).

**For modpacks and servers**

- Edit merchants in the game: in creative mode a pencil in the trade window opens the editor. Set goods, prices, stock and chances, press Save, and it counts for every merchant of that kind. The last 10 versions are kept as a backup.
- Trader files: one small JSON file for each trader, in `config/tradescope/traders` or in a data pack, with random goods, item tags and goods that need an advancement. Without files nothing changes. See [docs/trader-files.md](docs/trader-files.md).
- `/tradescope export` writes ready-made files with the present offers.

**Mod compatibility** (all optional)

- JEI, REI and EMI: the recipe keys work on goods. Drag items from the list into the merchant editor and into your own stall.
- More Villagers and Goblin Traders: the trade window, trader files and the editor work with their merchants.
- Easy Villagers: villagers go straight from the item into an empty stall.
- FTB Chunks: stalls can only be placed on your own claim or on a marketplace. Buying works on claimed land. Servers can change where stalls can be placed.
- FTB Teams: members of your own party bring no experience to your stall. Servers can change that.
- MineColonies and Create: builders and schematics never copy the goods, earnings or level of a stall.

**Good to know**

- Everybody who joins a server with Tradescope needs it too. With Tradescope you can still join servers without it and simply get the trade window of the game.
