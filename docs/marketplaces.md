# Marketplaces and claims

This page is for whoever runs a server or builds a world. Nothing here has to be set up: without a marketplace and without FTB Chunks, players can place shops wherever they may build.

## A marketplace in three steps

You need to be an operator in creative mode.

1. Type `/tradescope market edit Harbor Market`. The name can have spaces.
2. Right-click two corners on the ground. The same block twice makes a plot of 3 x 3 blocks around it.
3. Type `/tradescope market done`, or the first command again.

While you mark, all areas have a golden edge and show their name. Sneak and right-click an area to remove it. A marketplace can have as many areas as you like, but they cannot overlap. The ground may be uneven, an area counts 3 blocks above and below the corners you have clicked.

## Plots and open markets

- **A plot** is an area of exactly 3 x 3 blocks. It has room for one shop, which can be turned freely. Wherever a player points in it, the shop moves into its place by itself. You look after the ways between the plots, simply leave them unmarked.
- **An open market** is any larger area. Players place their shops where they like, and Tradescope keeps the ways free: one block in front of every shop and on both sides. Shops can stand back to back.

The whole shop has to stand in one area.

## What players can do there

Everybody can place a shop on a marketplace, even if the land is protected by FTB Chunks, by another mod or by the spawn protection of the game. Everything else stays protected. A shop only goes where there is nothing but air, it never replaces a block, not even grass.

Each player can have one shop on each marketplace. While somebody holds a shop, free areas glow green.

Marketplaces are for players who sell their own goods. Shops with a villager belong on their own land, so players cannot take one in on a marketplace, not even out of the item of Easy Villagers. Operators in creative mode still can, and they can hire traders there, for example for a town at the spawn. If a shop with a trader stands there already when you mark the area, it stays and works.

## Commands

| Command | What it does |
|---|---|
| `/tradescope market edit <name>` | Makes a marketplace or opens it for marking, creative mode only |
| `/tradescope market done` | Ends marking |
| `/tradescope market list` | Lists all marketplaces |
| `/tradescope market remove <name>` | Deletes one after asking you, the shops stay |
| `/tradescope market evict` | Clears away the shop you look at after asking you |

## Clearing shops away

When a shop is cleared away, nothing is lost. The shop with its level, all goods, the earnings and the trader lie ready for the owner, who reads about it in the chat and clicks [Collect]. What has no room in the inventory goes on waiting. With [coins](coins.md) the money in it goes into the purse of the owner.

Abandoned shops can be cleared away by themselves, see `clearAfterDays` below. This only happens on marketplaces, never on the land of a player. Shops of operators and shops with a hired trader stay.

## Shops with FTB Chunks

With FTB Chunks a shop needs a chunk you have claimed yourself, or a marketplace. In a party everybody can place shops on the chunks they brought into it, and the owner of the party on all of them. So whoever leaves the party still has the shop on their own land. A colony of MineColonies is not a claim.

Shops that stand already always stay and work, even if the claim is gone.

## Settings

They are in `tradescope-server.toml` and apply as soon as the file is saved.

| Setting | Default | What it does |
|---|---|---|
| `ftbChunks.useFtbChunks` | `true` | Off: claims do not matter, players can place shops wherever they may build |
| `ftbChunks.onlyOnOwnClaim` | `true` | Off: also where nobody has claimed anything, but still not on the claims of others |
| `ftbChunks.partyClaims` | `OWN_CHUNKS` | Who can place shops on the claims of a party: `OWN_CHUNKS` as above, `PARTY_OWNER` only the owner, `EVERYONE` all members |
| `marketplaces.shopsPerMarket` | `1` | Shops of one player on the same marketplace, `-1` for no limit |
| `marketplaces.freeBlocks` | `1` | Width of the ways on open markets, 0 to 3 |
| `marketplaces.clearAfterDays` | `0` | Clears a shop away when its owner was not online for this many days, `0` for never. Days on which the server was off do not count |

## A finished world in a modpack

Marketplaces are saved with the world, in `data/tradescope_markets.dat`. If you ship a finished world with your pack, they are part of it.
