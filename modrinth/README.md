# Modrinth publishing kit: Anvil Order

Everything for Modrinth's "Publishing checklist", in order. Gallery images come from the
game test in gallery mode (see "Regenerating" below), so they're real in-game screenshots.

## 1. Description (required)

- **Summary** (the one-liner under the title): `Find the cheapest order to combine enchanted books, right in the game.`
- **Description**: paste [`description.md`](description.md).

## 2. Upload a version (required)

This is the "Versions" page: one upload per release.

| Field | Value |
| --- | --- |
| File | `exports/anvil-order/anvil-order-0.3.0+mc26.4.1.jar` in the workspace root. Make it with `.\build.ps1 export` |
| Version number | `0.3.0` (must match `mod_version` in `gradle.properties`) |
| Version title | `Anvil Order 0.3.0` |
| Release channel | Release |
| Loaders | Fabric |
| Game versions | 26.4, 26.4.1 |
| Changelog | paste [`versions/1.1.1.md`](versions/1.1.1.md) |
| Dependencies | **Fabric API**: required. **Mod Menu**: optional |

For later releases: bump `mod_version`, build, add `versions/<version>.md`, upload.

## 3. Icon

`src/main/resources/assets/<mod-id>/icon.png` (512×512). Uploaded by the publisher.

## 4. Gallery

Upload in this order; mark the first one **Featured**.

| File | Title | Description |
| --- | --- | --- |
| `gallery/1-planner.png` | Planner | Pick an item and enchantments and get the cheapest order, with the cost of every step. |
| `gallery/2-from-inventory.png` | Plan from your inventory | Uses the books you carry, picks the best ones and explains why it skipped others. |
| `gallery/3-anvil-guide.png` | Anvil guide | The next step beside the anvil, with the item to use outlined. |
| `gallery/4-anvil-ready.png` | Ready to take | The slots turn green when the right stacks are in. |
| `gallery/5-all-done.png` | Done | Every step checked off, with the finished item. |
| `gallery/6-chest-books.png` | Books from nearby chests | With automation on, it checks chests within reach and plans with their books too. |
| `gallery/7-do-it-for-me.png` | Do it for me | Automation fetches the books and does every anvil step, checking each price. |
| `gallery/8-settings.png` | Settings | Guide, highlights, auto-advance, default goal, sounds, and automation (off by default). |
| `gallery/9-mod-menu.png` | Mod Menu | Configure it from Mod Menu. |

## 5. External links

| Link | URL |
| --- | --- |
| Source code | https://github.com/PizzaSpark/anvil-order |
| Issue tracker | https://github.com/PizzaSpark/anvil-order/issues |

## 6. Other project settings

- **License**: MIT
- **Environment**: client-side only (works on vanilla servers)
- **Categories**: Utility (suggested; add Magic if you like it for enchanting)

## 7. Content disclosures

Based on Modrinth's Content Rules and its Content Disclosures help article (checked 2026-12-18):

| Disclosure | Applies? | Why |
| --- | --- | --- |
| AI-generated code | **Yes** | The mod's code was written with Claude (an AI assistant). Modrinth asks for this when "a substantial portion of the project's code is a product of AI output". |
| AI-generated text | No | Your decision (2026-12-18): disclose AI-generated code only. |
| AI-generated assets | No | Your decision (2026-12-18): disclose AI-generated code only, and the icon (from `art/make_icon.py`) is used on Modrinth. |
| AI functionality | No | Nothing uses AI while running. |
| Contains Advertisements | No | |
| Contains Paid Features | No | |
| Contains Telemetry | No | The mod makes no network requests. |
| Contains Derivative Content | No | The solver is ported from your own Anvil Order website, not someone else's work. |
| Photosensitivity Warning | No | Nothing flashes. |
| External System Interactions | No | It only writes its own config file, which Modrinth explicitly excludes. |

**Icon note:** the icon is the 32×32 pixel art from `art/make_icon.py`, saved at 512×512 as the mod's `icon.png`. It's used on Modrinth too (your decision, 2026-12-18). `.\modrinth.ps1 sync --apply` uploads it. The gallery images are real in-game screenshots.

## 8. Submit for review

Once 1–7 are done. Moderators review it before it's public.

## Regenerating the gallery

```powershell
$env:ANVILORDER_GALLERY = "1"; .\build.ps1 runClientGameTest; Remove-Item Env:ANVILORDER_GALLERY
```

Starts the game at 1280×720 with GUI scale 2 and saves `gallery-*` shots in
`build\run\clientGameTest\screenshots\`. Copy the good ones into `gallery/`.
