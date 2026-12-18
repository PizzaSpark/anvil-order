Find the cheapest order to combine enchanted books in an anvil, without leaving the game.

Combining books in the wrong order makes every anvil use more expensive, until you hit "Too Expensive!". Anvil Order works out the cheapest order for you, shows every step with its cost, and then walks you through it at the anvil.

## Plan it

Press **O** to open the planner.

- **Pick enchantments:** choose an item and the enchantments you want. You get the cheapest step-by-step order, the level cost of each step, and the total levels and XP.
- **From my inventory:** plans with the item and books you actually carry. It picks the best books for you, explains why it skipped any (wrong item, conflicting enchantments, already on the item, worn out), and accounts for books and items that were used in an anvil before.
- Optimize for fewest levels or least XP. Every step stays under 40 levels.

## Do it at the anvil

Open an anvil and a guide panel appears beside it:

- It shows the next step and outlines the item (amber) and the book (purple) to use.
- The anvil slots turn green when the right stacks are in.
- Take the result and it moves on to the next step by itself.
- No plan yet? One click plans from what's in the left slot and the books you carry.

## Let it do the work (optional)

Turn on **Automation** in the settings and Anvil Order can do the clicking for you:

- **Check nearby chests:** looks in the chests, barrels and shulker boxes within reach and adds their books to the planner.
- **Do it for me:** checks first that you have enough levels, free inventory space and an anvil in reach. Then it takes the books it needs from the chests, opens the anvil and does every step, checking each price against the plan.
- Stops safely when something's off (a price that doesn't match, not enough levels, a full inventory). Press **O** or click **Stop** to stop it yourself.
- **Book chests:** look at a chest and press **B** to mark it as a book chest (marked chests get a amber outline with a "Books" tag). Once you've marked some, automation only uses those and leaves your other chests alone.
- It never walks on its own: everything has to be within arm's reach. If you have **Baritone** installed, you can let it walk to your marked chests and an anvil up to 32 blocks away.

Automation is **off by default**. Some servers don't allow mods that click for you, so check the rules before turning it on there.

## Good to know

- Client-side only. Works on any server, including vanilla ones.
- Reads the game's own enchantment data, so data packs and modded enchantments work too.
- Settings for the guide (on or off, which side, highlights, auto-advance), the default goal and click sounds. Open them from the planner or from Mod Menu.
- Requires Fabric API. Mod Menu is optional.

Source code and issue tracker: [GitHub](https://github.com/PizzaSpark/anvil-order). Licensed under MIT.
