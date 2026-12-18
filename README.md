<img src="src/main/resources/assets/anvil-order/icon.png" width="128" align="right" alt="Anvil Order icon">

# Anvil Order

Find the cheapest order to combine enchanted books in an anvil, without leaving the game.

A client-side Fabric mod for Minecraft Java Edition **26.4.1**. It's the in-game version of the
[Anvil Order website](https://github.com/PizzaSpark/minecraft-enchantment-ordering-tool).

## Features

- **Planner (press `O`)**
  - *Pick enchantments:* choose an item and the enchantments you want, and get the cheapest
    step-by-step anvil order with the level and XP cost of every step.
  - *From my inventory:* plans with the item and books you actually carry. It picks the best
    books for you, explains why it skipped any (wrong item, conflicts, already on the item,
    worn out), and accounts for prior work on books and items you've used before.
  - Optimize for fewest levels or least XP.
- **Anvil guide:** a panel beside the anvil shows the next step, outlines the item (amber) and
  book (purple) to use, turns the anvil slots green when they're right, and moves to the next
  step by itself when you take the result. No plan yet? One click plans from what's in the
  left slot and the books you carry.
- **Works with data packs and modded enchantments:** everything is read from the game's own
  enchantment data, never a hard-coded list.
- **Settings** for the guide (on/off, side, highlights, auto-advance), the default goal and
  click sounds. Open them from the planner, or from [Mod Menu](https://modrinth.com/mod/modmenu).

Every step is kept under 40 levels, so you never hit "Too Expensive!".

### Automation (optional, off by default)

Turn it on in the settings and the mod clicks for you: **Check nearby chests** adds books from
chests, barrels and shulker boxes within reach, and **Do it for me** checks your levels, free space
and that an anvil is in reach, then fetches the books, opens the anvil and does every step. It
checks each price against the plan and stops on anything unexpected; press O or Stop to stop it.
**Book chests:** look at a chest, barrel or shulker box and press **B** to mark it (a amber outline with a "Books" tag
shows marked ones nearby; press B again to unmark). Once a world has marked chests, automation only
takes books from those and leaves every other chest alone.

It never moves you on its own. With [Baritone](https://github.com/cabaletta/baritone) installed
(optional), a **Walk with Baritone** setting appears: automation then walks to marked chests and an
anvil up to 32 blocks away. Some servers don't allow automation, so check before using it there.

## Requirements

- Minecraft 26.4.1, Fabric Loader 0.20.1+, Fabric API
- Optional: Mod Menu (adds a Configure button)
- Client only: works on any server, including vanilla.

## How the planner works

Each anvil step costs the sacrificed book's enchantment value (level × book multiplier) plus
the prior work penalty of both sides (`2^uses − 1`). A plan is a binary tree over the inputs,
and a step's cost only depends on which inputs are on each side and how worn each side is, so
the mod runs an exact dynamic program over (subset of inputs, work count) instead of trying
every order. Up to 12 books at once.

## Building

Inside the `minecraft-mods` workspace (it provides Java 25 and Gradle's cache in `.tools`):

```
.\build.ps1                    # jar in build\libs
.\build.ps1 test               # solver unit tests
.\build.ps1 runClientGameTest  # opens the game, tests the planner, anvil guide, automation and Mod Menu, saves screenshots
.\build.ps1 export             # release jar to <workspace>/exports/anvil-order/anvil-order-<version>+mc<minecraft>.jar
```

## Icon

Placeholder pixel art drawn by `art/make_icon.py`. To be replaced by a hand-drawn icon before the Modrinth release.

## License

[MIT](LICENSE)
