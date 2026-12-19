<div align="right">

[![繁體中文](https://img.shields.io/badge/🌐-繁體中文-red?style=for-the-badge)](README.md)

</div>

# ashop

> **Dynamic Economy Shop** — prices shift with supply and demand. Buy↑ Sell↓ Scarcity matters.

A Paper **26.1.x ~ 26.4** plugin built around a **player-driven dynamic market**, with a full vanilla catalog, multi-language search, and NBT trading.

---

## Dynamic Economy (Core)

ashop is not a fixed-price shop. Every transaction moves the market:

| Player Action | Market Response |
|---------------|-----------------|
| **Buy** | Price rises ↑ |
| **List/Sell** | Price falls ↓ |
| **Low stock** | Extra premium ↑ (scarcity) |

Prices use **effective** buy/sell counts in `market-data.yml` (plus live stock).  
The GUI shows trends in real time (`↑+25%`); at min/max multiplier you see **At max cap** / **At min cap**.  
All rates are configurable in **percentages**.

```yaml
dynamic-pricing:
  enabled: true
  base-price: 10.0
  per-buy-increase: 2.0              # +2% per buy
  per-sell-decrease: 2.0             # -2% per sell to system (1:1 recovery by default)
  per-stock-shortage-increase: 3.0   # +3% per missing stock unit
  reference-stock: 5
  min-multiplier: 0.2
  max-multiplier: 5.0
```

Buys while already at max cap still increment `total-buys` but not effective `buys`; sell the effective amount that caused the cap to restore base price.

Use `/shop price` to check **system sell and buyback prices** (with trends).

---

## Other Features

- **Full vanilla catalog** — potions, enchanted books, NBT variants
- **Sell Chest Valuation & Estimation** — View total shop buy cost, sellable vs non-sellable counts, sellable original cost vs current payout, and recovery rate
- **12 categories** — blocks, tools, weapons, armor, and more
- **Multi-language search** — item ID + localized names
- **In-game language switch** — `/lang zh_tw` / `/lang en_us`
- **Full NBT support** — trade enchanted books, potions, custom NBT items
- **Vault economy** — optional Vault integration

---

## Installation

1. Place `ashop-1.11.1.jar` in the `plugins/` folder
2. Install [Vault](https://www.spigotmc.org/resources/vault.34315/) and an economy plugin (e.g. EssentialsX)
3. Restart the server

---

## Commands

| Command | Description |
|---------|-------------|
| `/shop` | Open dynamic market GUI |
| `/shop price` | Check live market price |
| `/shop search <keyword>` | Search items |
| `/shop sell [price]` | List item (omit price for suggested) |
| `/shop reload` | Reload (admin) |
| `/lang <code>` | Switch language |

**Aliases:** `/商店` `/vs` `/language` `/語言`

---

## Configuration

See `plugins/ashop/config.yml`.  
Shop categories: `plugins/ashop/shop/<category>/items.yml` (auto-generated, editable by admins).  
Market stats: `plugins/ashop/market-data.yml`

---

## Data & Project Structure

### Server Runtime Data (`plugins/ashop/`)

```text
plugins/ashop/
├── config.yml                  # Main config (dynamic pricing, labor economy, Discord, updater, integrations)
├── config.backup-v<ver>.yml    # Automatic backup created on config migration
├── market-data.yml             # Dynamic pricing stats (effective & total buys/sells)
├── transactions.yml            # Sales report transaction records (debounced batch flush)
├── listings.yml                # Player listing data (when player listings are enabled)
├── player-locales.yml          # Per-player language preferences
├── player-settings.yml         # Per-player settings (e.g., buy confirmation preference)
├── locales/                    # Locale files & official translation cache
│   ├── zh_tw.properties
│   ├── en_us.properties
│   ├── _template.properties
│   ├── cache_zh_tw.json
│   └── README.txt
└── shop/                       # Nested shop categories & items (freely editable)
    ├── _template/
    │   └── items.yml
    ├── README.txt
    └── <category>/             # Supports nested subcategories (e.g., blocks/building/wood/items.yml)
        └── items.yml
```

### Source Code Layout (`src/`)

```text
src/
├── main/
│   ├── java/com/avery/shop/
│   │   ├── ShopPlugin.java     # Plugin entry point & service lifecycle
│   │   ├── catalog/            # Vanilla catalog, NBT matching, survival filter & price model
│   │   ├── command/            # /ashop (/shop) & /lang commands and tab completion
│   │   ├── config/             # config.yml migration & backup
│   │   ├── discord/            # JDA / DiscordSRV shop panels, listeners & report scheduler
│   │   ├── economy/            # Vault economy integration
│   │   ├── gui/                # In-game GUIs (shop, search, sell chest, confirm, admin)
│   │   ├── integration/        # Optional plugin bridges (e.g., acheckin)
│   │   ├── locale/             # Multi-language loader & official language cache
│   │   ├── pricing/            # Dynamic pricing, marginal batch pricing & auto-reversion
│   │   ├── report/             # Daily/weekly/monthly reports & debounced persistence
│   │   ├── shop/               # Core shop logic, category tree, trade modes & async save
│   │   ├── update/             # GitHub Releases updater & admin join notifications
│   │   └── util/               # Atomic file writes, Bedrock check, inventory space & webhooks
│   └── resources/
│       ├── config.yml
│       ├── plugin.yml
│       ├── locales/
│       └── shop/_template/
└── test/
    └── java/com/avery/shop/    # Verification tests for catalog, migration, pricing, storage, updater & integration
```

---

## Build

```bash
gradle build
```

Requires **Java 25+**.

---

## Changelog

Changelog is maintained separately in [CHANGELOG.md](CHANGELOG.md).
