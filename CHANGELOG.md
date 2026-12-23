# Changelog

All notable changes to ashop are documented here.  
ashop 的所有重要變更皆記錄於此。

## [1.15.1] - 2026-12-23

### Fixed / 修復
- **Persisted Auto-Reversion Schedule & Clearer Status Logs (物價自動回歸時間序列化與狀態日誌優化)**:
  - Persisted `meta.last-reversion-at` (epoch ms) in `market-data.yml` via `MarketStorage.loadSnapshot()` / `saveSnapshot()` so server restarts and `/shop reload` no longer reset the reversion countdown (overdue cycles run automatically within 1 minute of startup).
  - Updated `AsyncSaveService.flushAsync()` to preserve `meta.last-reversion-at` during async trade saves.
  - Changed `DynamicPricingService.startReversionTask()` to poll every 1 minute via `checkAndRunDueReversion()`, initialize the timestamp on first enable, always persist timestamps on due checks, and log clear startup status when `auto-reversion.enabled` or `dynamic-pricing.system-shop` is `false`.
  **物價自動回歸時間序列化與狀態日誌優化**：
  - 透過 `MarketStorage.loadSnapshot()` / `saveSnapshot()` 在 `market-data.yml` 持久化 `meta.last-reversion-at`（epoch 毫秒），伺服器重啟與 `/shop reload` 不再重置倒數計時（若停機期間已超過週期，啟動後 1 分鐘內會自動補跑）。
  - 同步調整 `AsyncSaveService.flushAsync()`，避免交易非同步存檔覆寫遺失 `meta.last-reversion-at`。
  - `DynamicPricingService.startReversionTask()` 改為每 1 分鐘透過 `checkAndRunDueReversion()` 檢查到期時間、首次啟用時初始化起算點、到期檢查時固定落盤時間戳，並在 `auto-reversion.enabled` 或 `dynamic-pricing.system-shop` 為 `false` 時輸出明確提示日誌。

## [1.15.0] - 2026-12-21

### Added / 新增功能
- **Unified Price Breakdown Display (統一「定價／影響／實際價」明細顯示)**:
  - Added `PriceBreakdownFormatter` and extended `PriceQuote` to track `fixedPrice` (post-exchange price from `items.yml`) and structured `PriceFactor` entries (`DYNAMIC`, `SCARCITY`, `SELL_RATIO`, `DURABILITY`, `MULT_CAP_*`, `PRICE_CAP_*`, `ARBITRAGE_LOCK`).
  - Applied consistent breakdown display across shop GUI (catalog, buy quantity, buy confirm, sellable list, sell box preview), `/shop price`, Discord panel embeds, and sell box debug output.
  - Added corresponding keys in `zh_tw.properties` and `en_us.properties` (backwards-compatible with customized `data/locales/` files).
  **統一「定價／影響／實際價」明細顯示**：
  - 新增 `PriceBreakdownFormatter` 並擴充 `PriceQuote`，明確區分「定價（經固定匯率調整後）」與各項影響因子（動態、稀缺、收購比例、耐久、倍率上下限、金額上下限、套利防護鎖）。
  - 統一套用於商店 GUI（瀏覽、購買數量、購買確認、可收購列表、收購箱預覽）、`/shop price`、Discord 面板與收購箱 Debug 輸出。
  - 補齊 `zh_tw.properties` 與 `en_us.properties` 語系鍵（舊有自訂語系檔會自動由內建語系補齊，可無痛升級）。

### Changed & Fixed / 調整與修復
- **Per-Transaction Dynamic Pricing & Safer Config Reload (動態定價改為每筆交易計數與安全熱重載)**:
  - Changed dynamic buy/sell counting from per-unit quantity to per-transaction (and flagged `arbitrageLocked` on batch sell quotes).
  - Auto-resets an item's `market-data.yml` dynamic multiplier when its `items.yml` price changes on `/shop reload` or admin GUI price edit (first boot only captures baseline snapshot without wiping existing data).
  - Stopped `/shop resync-prices` from auto-writing individual `sell-ratio` fields so manual overrides are preserved.
  - Fixed `auto-reversion` to respect `dynamic-pricing.system-shop`, clamp overshot deviations, and show exchange-adjusted values in logs.
  - Applied `shop.pricing.min-price`, `max-price`, and `round-to` bounds in `DynamicPricingService`.
  - Fixed `listings` mode zero-stock scarcity bonus, aligned `system-shop.sell-ratio` fallback to `0.667`, added `min-multiplier <= max-multiplier` validation/auto-swap, synchronized `market` map for thread safety, removed duplicate `pricingService.load()`, and clarified `config.yml` comments (marked `shop.pricing.reference-price` deprecated).
  **動態定價改為每筆交易計數與安全熱重載**：
  - 動態定價買賣計數由「每件數量」改為「每筆交易」，批次收購報價新增 `arbitrageLocked` 標記。
  - `/shop reload` 或管理員 GUI 修改 `items.yml` 定價時，自動重置該物品的 `market-data.yml` 動態倍率（升級後首次啟動僅建立快照，不會誤清既有資料）。
  - `/shop resync-prices` 不再自動回寫個別 `sell-ratio`，完整保留手動覆寫。
  - 修復 `auto-reversion` 未檢查 `dynamic-pricing.system-shop`、超調未夾回上下限及日誌未套用固定匯率的問題。
  - `DynamicPricingService` 完整套用 `shop.pricing.min-price`、`max-price` 與 `round-to` 限制。
  - 修復 `listings` 模式零庫存稀缺誤加價、對齊 `sell-ratio` 預設值為 `0.667`、新增 `min-multiplier <= max-multiplier` 檢查與自動對調、強化 `market` 執行緒安全、移除重複 `pricingService.load()`，並更新 `config.yml` 註解（標記 `shop.pricing.reference-price` 為已棄用）。

## [1.14.0] - 2026-12-20

### Added / 新增功能
- **Sell Box Debug Inspection Mode (收購箱 Debug 比對診斷模式)**:
  - Added a built-in diagnostic mode in the sell chest (`SELL_TO_SYSTEM`) open to all players without extra permissions or toggles.
  - Unsellable items in the sell chest now display an extra Lore hint prompting players to press the Swap Offhand key (`F`) to inspect differences.
  - Pressing `F` (`SWAP_OFFHAND`) on any item in the sell chest deposit area (`0–44`) cancels the swap and outputs a structured chat report comparing shop configuration, `TradeMode`, active `ignored-data-components`, per-component diff statuses (`IGNORED` / `SAME` / `DIFFERENT` / `PLAYER_ONLY` / `SYSTEM_ONLY`), `hasExtraOverriddenData`, `matchesForTrade`, `fingerprint`, and `serializeAsBytes` byte lengths.
  - Added optional `item-matching.debug-log-console: false` in `config.yml` to mirror diagnostic reports to the server console.
  **收購箱 Debug 比對診斷模式**：
  - 於收購箱（`SELL_TO_SYSTEM`）新增常駐開放給所有玩家的 Debug 比對診斷模式（無需額外權限或開關）。
  - 不可收購物品的 Lore 新增提示：「按副手切換鍵 (F) 查看與系統的差異」。
  - 在收購箱投放區（`0 ~ 44`）對任何物品按 `F`（副手切換鍵）會攔截交換並於聊天室輸出完整診斷報告：商店分類與 `TradeMode`、目前生效的 `ignored-data-components`、各 Data Components 差異（`[已忽略]`／`[相同]`／`[不同]`／`[僅玩家有]`／`[僅系統有]`）、`hasExtraOverriddenData`、`matchesForTrade`、`fingerprint` 與 `serializeAsBytes` 長度比對。
  - `config.yml` 新增可選設定 `item-matching.debug-log-console: false`，開啟時可同步輸出至伺服器 Console。

## [1.13.0] - 2026-12-20

### Added & Fixed / 功能強化與問題修復
- **Version-Aware In-Game Updater (遊戲內自動更新多版本精準匹配)**:
  - Added `ReleaseAssetSelector` to parse `-mc<version>.jar` suffixes and select the best matching JAR for the running server's Minecraft version (`EXACT` > `MINOR` > `COMPATIBLE_OLDER` > `GENERIC` > `FALLBACK`).
  - Fixed an issue where servers (e.g., Paper `26.3`) could download the wrong release asset (e.g., `mc26.1`) because GitHub API returns assets alphabetically and the updater previously picked the first `.jar`.
  - Updated `/ashop update` output to display the detected server MC version, matched asset filename, and match status, with warnings listing available versions when not an exact match.
  - Added optional MC version override for `/ashop update install|download [release|beta] [mcVersion]` with Tab completion.
  **遊戲內自動更新多版本精準匹配**：
  - 新增 `ReleaseAssetSelector`，依伺服器 Minecraft 版本執行 5 階優先挑選（`精確匹配` > `同系列相容` > `向下相容` > `通用版本` > `備援版本`）。
  - 修復多版本 Release 中因僅抓第一個 `.jar` 導致伺服器（例如 `26.3`）誤裝 `26.1` 的問題。
  - `/ashop update` 檢查畫面新增顯示偵測到的伺服器 MC 版本、選用檔名與匹配狀態，若非精確匹配會列出可用版本清單。
  - 支援手動指定目標 MC 版本：`/ashop update install|download [release|beta] [mc版本]`（含 Tab 補全）。

## [1.12.1] - 2026-12-20

### Fixed / 問題修復
- **Ignored Data Components Matching Fix (修正忽略 Data Components 比對與收購問題)**:
  - Fixed `ItemMatcher.normalizeBase()` to normalize stack amount to `1` before stripping ignored data components, and to rebuild a clean prototype `ItemStack(type, 1)` when no non-ignored overridden components remain.
  - Resolves an issue where items with only overridden `minecraft:max_stack_size` (e.g., customized stack limit in `config.yml`) were still rejected in the sell chest.
  **修正忽略 Data Components 比對與收購問題**：
  - 調整 `ItemMatcher.normalizeBase()` 先將數量設為 `1` 再移除忽略的 Data Components，並在無其他非忽略覆寫組件時重建原版乾淨 `ItemStack(type, 1)`。
  - 解決設定 `ignored-data-components: ["minecraft:max_stack_size"]` 後，僅調整過堆疊上限的物品放入收購箱仍被拒收的問題。

## [1.11.0] - 2026-12-13

### Compatibility & CI/CD / 版本相容性與自動化發布
- **Paper 26.4 Compatibility (Paper 26.4 雙版本相容支援)**:
  - Maintained `api-version: '26.3'` in `plugin.yml` to support both Paper 26.3 and 26.4 servers seamlessly.
  - Mapped 26.4 new projectile `ICE_BALL` to `WEAPONS` in `ItemCatalog` and `ICICLE` to `natural/terrain` in `ShopSubcategoryResolver` (alongside stone-building normalization for `PACKED_ICE_BRICKS`, `SNOW_BRICKS`, `CALCITE_BRICKS`, `CHISELED_SOULSHALE`).
  - Added `26.4` and `26.3` official `zh_tw.json` language pack sources in `LocaleFileLoader` and expanded `CategoryVerification` tests for 26.4 items.
- **GitHub Actions CI/CD & Modrinth Release**:
  - Added `.github/workflows/release.yml` for automated builds, timestamped pre-releases, tagged releases, and Modrinth publishing (`26.3`, `26.4`).
  **Paper 26.4 相容與自動化發布**：
  - 維持 `api-version: '26.3'` 實現 Paper 26.3 與 26.4 雙版本無縫相容。
  - 補齊 26.4 新增物品分類（`ICE_BALL` 歸入武器、`ICICLE` 歸入自然地形等）與 `26.4`/`26.3` 官方繁體中文語言包優先來源，並擴充單元驗證測試。
  - 新增 GitHub Actions 自動編譯、預發佈／正式發佈與 Modrinth 同步上架流程。

## [1.10.1] - 2026-10-23

### Security / 安全性加固與修復
- **Security Audit Remediation (全方位白箱安全審計加固)**:
  - **FINDING-01 [Critical] Dynamic Marginal Pricing & Arbitrage Guard (動態定價邊際累進計價與套利防護鎖)**:
    - Replaced flat rate pricing in bulk buying and selling with discrete marginal integral pricing ($\sum_{k=0}^{N-1} P_{\text{unit}}(k)$).
    - Integrated mathematical Arbitrage Guard ensuring total bulk sell revenue can never exceed current rebuy cost ($R_{\text{income}} \le 0.99 \times C_{\text{rebuy}}$), eliminating infinite money arbitrage loops.
    - Added progressive sell price decay across bulk deposits in the `/shop sell` chest.
  - **FINDING-02 [High] UpdateService Path Traversal & JAR Extension Validation (更新服務路徑穿越與副檔名防護)**:
    - Enforced path stripping (`new File(targetJarName).getName()`), case-insensitive `.jar` extension whitelist, and canonical boundary check against the `plugins/` directory.
  - **FINDING-03 [Medium] Asynchronous Official Language Cache (語系檔背景異步下載)**:
    - Eliminated main-thread synchronous HTTP requests during `onEnable()`, completely preventing Watchdog server watchdog kill timeouts in offline or high-latency environments.
    - Upgraded locale dictionary to thread-safe `ConcurrentHashMap` with non-blocking merge.
  - **FINDING-04 [Medium] ReportService Debounced Batch Flush (營運報表 30 秒防抖批次寫入)**:
    - Mitigated high-frequency transaction disk I/O bottlenecks with a 30-second debounce flush queue, accompanied by immediate shutdown flushing in `onDisable()`.
  - **FINDING-05 [Low] Atomic File Save Persistence (原子化檔案覆寫替換)**:
    - Introduced `AtomicFileUtil` utilizing `.tmp` staging and `StandardCopyOption.ATOMIC_MOVE` to prevent file corruption and 0-byte truncations during crashes.
  - **FINDING-06 [Low] `/shop version` Permission Check (版本指令權限保護)**:
    - Restricted `/shop version` execution and tab completion to players with `ashop.admin.version` or `ashop.admin`, preventing GitHub API rate limit exhaustion.
  - Added full test suites (`DynamicPricingBatchTest`, `StorageAndReportTest`) passing 100%.

## [1.10.0] - 2026-10-23

### Feature / 新功能
- **Standard Labor-Time Valuation Model & VeinMiner Dynamics (工時經濟定價模型體系與連鎖挖礦動態調整)**:
  - Scientific econometric pricing model based on standard labor-time valuation ($W_{\text{base}}$ = 1,000 currency/hr default).
  - Deep integration with server plugin ecosystems (SuperHarvest right-click auto-replanting, AutoPickup zero-loss drops, BetterRTP travel discounts, ChunkEntityLimiter automation dampening, and MoneyFromMobs anti-double-faucet controls).
  - Dynamic VeinMiner toggle (`shop.pricing.labor-economy.vein-miner: false/true`): automatically switches between standard manual harvest and vein-mining coefficients. Strictly isolated to minerals and logs to protect farming and beginner labor value.
  - Four-layer defensive architecture:
    1. Anti-arbitrage physical safety valve (`sellRatio = Math.min(0.99, systemBuyPrice / systemSellPrice)`) strictly ensuring buy price never exceeds sell price.
    2. Automation suppression coefficient ($A_{\text{farm}} = 2.5 \sim 3.5$) preventing runaway inflation from AFK iron and gold farms.
    3. Micro-value precision scaling (`min-price: 0.01` and `round-to: 0.01`) allowing accurate valuation for seeds ($0.02) and dirt ($0.15).
    4. Synchronized reload reminder urging administrators to execute `/shop resync-prices` to cleanly flush new labor rates into all category files.  
  **工時經濟定價模型體系與連鎖挖礦動態調整**：
  - 導入標準工時產出價值法，以玩家每小時基準產值（預設 1,000 遊戲幣/小時）為定價錨點。
  - 深度結合伺服器外掛生態（SuperHarvest、AutoPickup、BetterRTP、ChunkEntityLimiter、MoneyFromMobs 等）進行科學化係數校準。
  - 支援連鎖挖礦（VeinMiner）開關設定與動態降幅，作用域精準限定於礦石與原木，保障新手與基礎建材權益。
  - 落實 4 大防護：收購折讓比物理安全閥（保證 $\le 0.99$ 嚴防洗錢）、全自動產物折減（$A_{\text{farm}}$）、0.01 微利精度支援、以及 reload 與 resync-prices 資料流提示。

## [1.9.0] - 2026-10-10

### Official Release / 正式版發布
- **Wilderness Bound Support & Complete Categorization Refinements (原生支援 Paper 26.3 荒野之境與物品分類體系全面完善)**:
  - Consolidates all beta testing features into stable production release.
  - Native Minecraft 26.3 / Paper 26.3 (`api-version: '26.3'`) and Java 25 support.
  - Complete 26.3 item taxonomy: Poplar wood sets, 16-color wool/concrete stairs & slabs, cushions (`decorations/cushions`), camping straw beds, and Dappled Forest flora.
  - Modernized non-blocking asynchronous chat listener with Paper `AsyncChatEvent` and Adventure components.
  - Comprehensive classification fixes resolving false matches for sulfur, shulker boxes, spider eyes, rotten flesh, crafting tables, crafters, waxed copper building blocks, and bowls.
  - Full regression test suites ensuring 100% stability.  
  **正式版發布**：彙整 1.9.0 測試版期間之所有功能驗證與錯誤修復，正式釋出穩定版生產環境：
  - 原生支援 Minecraft 26.3 / Paper 26.3 與 Java 25 運行環境。
  - 完整分類 26.3 全新增物資：白楊木系列、16 色羊毛/混凝土階梯與半磚、坐墊、露營草蓆與斑駁森林植被。
  - 徹底重構聊天欄監聽器，採用現代化非同步 `AsyncChatEvent` 與 Adventure Component 體系。
  - 全面解決物品分類邊界誤判問題（烈性硫磺、界符盒、蜘蛛眼、腐肉、工作台、自動合成機、塗蠟銅製品、木碗等）。
  - 100% 通過單元測試與防回歸驗證。

## [1.9.0-beta.3] - 2026-09-30

### Fixed / 修復
- **Item Categorization False Positive Fixes (修復物品分類與子目錄路由誤判問題)** — Resolved widespread categorization edge-cases caused by loose substring matching:
  - **Potent Sulfur (烈性硫磺)**: Refined flower pot matchers (`_POT`) to eliminate false positive mapping to decorations/display. Accurately relocated to `blocks/natural/terrain`.
  - **Shulker Box (界符盒 / 潛影盒)**: Removed hardcoded `contains("SHULKER_BOX")` from `isStoneBuilding()`, allowing all 16-color shulker boxes to correctly route into `blocks/functional`.
  - **Spider Eye & Rotten Flesh (蜘蛛眼與腐肉)**: Excluded non-conventional edible materials from food categorization; relocated Spider Eye to brewing (`misc/brewing`) and Rotten Flesh to materials (`misc/materials`).
  - **Crafting Table & Crafter (工作台與自動合成機)**: Fixed loose `contains("RAFT")` substring matching; accurately restored Crafting Table to functional blocks (`blocks/functional`) and Crafter to Redstone (`redstone`).
  - **Waxed Copper Products (塗蠟銅製品)**: Fixed loose `contains("AXE")` matcher in tool detection that falsely matched `w-AXE-d`; restored 36+ waxed copper building blocks to `blocks/building/copper`.
  - **Wooden Bowl (木碗)**: Refined bow weapon matcher to prevent `BOWL` from being categorized as a ranged weapon.
  - Added full test regression suite covering all fixed categories and dynamic pricing validation.  
  **修復物品分類與子目錄路由誤判問題** — 徹底解決多項關鍵字子字串匹配導致的分類錯位問題：
  - **烈性硫磺 (`POTENT_SULFUR`)**：花盆判定改為精確後綴比對，解決被 `POT` 關鍵字劫持至展示品之問題，正確歸入地形方塊 (`blocks/natural/terrain`)。
  - **界符盒 (`SHULKER_BOX`)**：自 `isStoneBuilding()` 移除硬編碼，原色及 16 色塗色界符盒全數回歸功能性方塊 (`blocks/functional`)。
  - **蜘蛛眼與腐肉 (`SPIDER_EYE` / `ROTTEN_FLESH`)**：排除因可食用性被誤分至點心之問題，蜘蛛眼精確歸入鍊金釀造 (`misc/brewing`)，腐肉歸入材料 (`misc/materials`)。
  - **工作台與自動合成機 (`CRAFTING_TABLE` / `CRAFTER`)**：竹筏改為精確比對，避免 `c-RAFT-ing` 誤判為船隻，合成台正確回歸功能性方塊 (`blocks/functional`)，自動合成機回歸紅石。
  - **塗蠟銅製品 (`WAXED_*`)**：工具斧頭改為精準後綴比對，避免 `w-AXE-d` 誤判為斧頭，36 種塗蠟銅方塊全數回歸銅類建材 (`blocks/building/copper`)。
  - **木碗 (`BOWL`)**：弓類武器精確化，避免木碗落入作戰武器。
  - 完整補齊單元測試與防回歸斷言。

## [1.9.0-beta.2] - 2026-09-30

### Fixed / 修復
- **Raw Ore Categorization False Positive Fix (修復粗礦比對誤判 STRAW_BED 露營草蓆問題)** — Refined mineral matchers in `ItemCatalog` and `ShopSubcategoryResolver` to strictly require `startsWith("RAW_")` rather than substring matching `contains("RAW_")`. Completely eliminates false positive where `STRAW_BED` (camping straw bed / 甘草床) was miscategorized as a raw ore under "粗礦與金屬寶石". Added regression assertions in test suite.  
  **修復粗礦比對誤判 STRAW_BED 露營草蓆問題** — 修正 `ItemCatalog` 與 `ShopSubcategoryResolver` 中的粗礦判斷邏輯，改為嚴格前綴匹配 `startsWith("RAW_")`，移除 `contains("RAW_")`。徹底解決 `STRAW_BED`（露營草蓆 / 稻草床 / 甘草床）因名稱包含子字串 `RAW_` 而被誤分類至「粗礦與金屬寶石」的問題，並於測試套件補齊靜態字串防回歸斷言。

## [1.9.0-beta.1] - 2026-09-29

### Added / 新增
- **Paper 26.3 Wilderness Bound Native Support (原生支援 Paper 26.3「荒野之境」與全新物品分類體系)** — Full native support for Minecraft 26.3 / Paper 26.3 (`api-version: '26.3'`) and Java 25. Accurately mapped and categorized all 26.3 new items: Poplar wood set (logs in `LOGS`, planks/stairs/slabs/doors/fences in `blocks/building/wood`, leaves/saplings in `blocks/natural`), 16-color wool stairs and slabs (restored to `blocks/dyed/wool`), 16-color concrete stairs and slabs (`blocks/dyed/concrete`), 16-color sit-able cushions (`decorations/cushions`), single-use camping straw beds (`blocks/functional`), and Dappled Forest vegetation including shelf mushrooms and red shrubs (`blocks/natural/flowers`). Added survival dynamic pricing and multi-language keys (`category.decorations.cushions`).  
  **原生支援 Paper 26.3「荒野之境」與全新物品分類體系** — 完整原生支援 Minecraft 26.3 / Paper 26.3（`api-version: '26.3'`）與 Java 25 運行環境。全數精確分類 26.3 新增物資：白楊木系列（原木進 `LOGS` 支援雙向買賣、建材與門欄進 `blocks/building/wood`、樹葉樹苗進自然環境）、16 色羊毛階梯與半磚（精確歸入 `blocks/dyed/wool`）、16 色混凝土階梯與半磚（`blocks/dyed/concrete`）、16 色家具坐墊（獨立新增裝飾子目錄 `decorations/cushions`）、單次使用露營草蓆（`blocks/functional`）、斑駁森林之架狀真菌與紅灌木（`blocks/natural/flowers`）。同步擴充生存基準定價模型與繁簡中英語系標籤。
- **Modern Non-blocking Async Chat Listener (現代化非同步聊天監聽器重構)** — Fully removed deprecated-for-removal Bukkit Conversation API (`ConversationFactory`, `StringPrompt`). Modernized `ChatPrompt` to native Paper `AsyncChatEvent` and Adventure Component architecture (`PlainTextComponentSerializer`) with lowest-priority cancellation to prevent price prompt input from leaking into public chat, alongside UUID-bound single-fire handling and a 60-second automatic safety timeout.  
  **現代化非同步聊天監聽器重構** — 徹底拔除在 Paper 26.3 被標註為即將移除之舊式 Bukkit Conversation API。將 `ChatPrompt` 重構為 Paper 原生 `AsyncChatEvent` 與 Adventure Component 體系，具備最低優先權攔截防公頻洩漏、UUID 精確單次觸發與 60 秒超時自動清理防呆。

## [1.8.0-beta.9] - 2026-09-13

### Added / 新增
- **Sell Chest Valuation & Comprehensive Estimation Feature (收購箱價值估計與全面統計功能)** — Resolved GitHub Issue #2. In the sell-to-system panel (`SELL_TO_SYSTEM`), the summary button (`SELL_TOTAL_SLOT`) now displays comprehensive valuation information: total deposited stacks and items, total shop purchase valuation across all deposited items, breakdown of sellable vs. non-sellable items, original purchase cost for sellable items, estimated instant sell payout, and estimated recovery rate percentage. Deposited items now also preview their shop buy price alongside unit sell prices, and non-sellable items clearly show warnings that they will be returned upon confirmation.  
  **收購箱價值估計與全面統計功能** — 實做 GitHub Issue #2。收購箱（`/shop sell`）介面底部的總計按鈕（`SELL_TOTAL_SLOT`）升級為完整價值估計面板：包含總放入物品組數與個數、全部物品的商店購買總估值、可收購與不可收購統計、可收購物品的原購買成本、現在賣掉可獲得的收購總額，以及預估回收折率（%）。同時在放入的各商品標籤中同步標註商店原買價，若有不可收購之物品亦清晰標示並註明出售時退還背包。

## [1.8.0-beta.8] - 2026-09-13

### Fixed / 修復
- **Admin Add Item Custom Price Adjustment Vanishing Fix (修復管理員上架自訂物品調整售價時物品消失問題)** — Resolved GitHub Issue #1. In `GuiSession`, added session-scoped caching for the pending custom item (`pendingCustomItem`). When clicking the price setting button (`ADD_ITEM_PRICE_DISPLAY_SLOT`) to initiate the chat prompt, the item in the workbench slot 13 is safely preserved and restored upon reopen. Closing or canceling properly refunds the item to the player's inventory without item duplication or loss.  
  **修復管理員上架自訂物品調整售價時物品消失問題** — 修復 GitHub Issue #1。於 `GuiSession` 新增暫存自訂商品欄位（`pendingCustomItem`）。當管理員在自訂上架介面放入物品並點擊設定價格（Slot 22）彈出聊天欄時，系統安全暫存第 13 格物品並於價格設定完成重新開啟 GUI 時自動還原。退回或非對話關閉介面時亦完善執行背包退還與掉落防呆，徹底防止自訂物品遺失。

## [1.8.0-beta.7] - 2026-09-13

### Added / 新增
- **Main Menu Create Category Button (商店主選單新增頂層分類按鈕)** — Added an admin button (`ADMIN_CREATE_CATEGORY_MAIN_SLOT = 45`, Material: `CHEST`) to the bottom-left corner of the main shop menu. Admins with `shop.admin` permission can click to input a category ID and display name via chat prompt (supports `id:Display Name` or plain `Category Name`), instantly generating a new `shop/<categoryId>/items.yml` category and redirecting directly into it.  
  **商店主選單新增頂層分類按鈕** — 主畫面面板左下角（Slot 45，箱子圖示）新增「新增頂層分類」管理員按鈕。具備 `shop.admin` 權限之管理員點擊後，可於聊天欄輸入新分類 ID 與顯示名稱（支援 `分類ID:顯示名稱` 或純輸入 `分類名稱`），即時生成對應 `shop/<categoryId>/items.yml` 並無縫開啟該分類目錄。
- **In-Category Create Subcategory Button (分類頁面建立全新子分類按鈕)** — Added an admin button (`ADMIN_CREATE_SUBCATEGORY_SLOT = 46`, Material: `CHEST_MINECART`) across all category listing and subcategory navigation pages. Allows admins to dynamically create nested subcategories under the current parent category (e.g. `weapons/magic` or `minerals/rare`) via interactive chat prompt without manually creating folders in the file system.  
  **分類頁面建立全新子分類按鈕** — 在所有分類導航與商品瀏覽頁面的管理員控制列（Slot 46，儲物車圖示）新增「建立新子分類」按鈕。管理員可直接在目前所在的分類下即時建立子資料夾結構與 `items.yml`（例如在 `weapons` 下新增 `magic` 形成 `weapons/magic`），省去手動開啟伺服器後台建檔繁瑣流程。
- **Admin Custom Item Listing Flow Enhancement (管理員自訂物品上架機制無縫整合)** — Strengthened custom item listing workflow through GUI and backend services. Automatically generates category definitions if not pre-existing, normalizes stack items, preserves complete custom names, Lore, enchantments, and NBT attributes, and automatically navigates the admin to the target page upon listing.  
  **管理員自訂物品上架機制無縫整合** — 全面升級自訂物品上架流程與底層 API。支援放置任何自訂名稱、Lore、附魔與 NBT 神裝，若該分類尚未建立會自動補全基礎 YAML 結構，上架成功後立即重載記憶體快取並定位至該商品頁數。

## [1.8.0-beta.6] - 2026-09-13

### Added / 新增
- **Dual-Track Update Pipeline - Scheme C (GitHub Releases 雙重推播更新機制 - 方案 C)** — Upgraded `UpdateService` to fetch all releases via the GitHub API and parse both the latest Official Release (`latestOfficial`) and the latest Beta Pre-release (`latestBeta`). Admins running `/shop update [check]` receive dual-track notifications with release titles, formatted Markdown changelog summaries, and direct options to download either channel (`/shop update download release` or `/shop update download beta`).  
  **GitHub Releases 雙重推播更新機制 (方案 C)** — 全面重構 `UpdateService`，對接 GitHub Releases 清單 API，雙軌分辨並同時呈現最新「正式穩定版」與「搶先測試版」之版本資訊、更新日誌精選摘要與獨立下載指令（`/shop update download release` 與 `/shop update download beta`）。管理員進服時亦會顯示對應版本類型標記。
- **Dynamic In-Game Version & GitHub Release Notes Command (`/shop version`)** — Added `/shop version` (aliases: `/shop ver`, `/shop 查看版本`, `/shop 版本`) which dynamically fetches and displays the current plugin version's release title, publish timestamp, and full release notes directly from GitHub Releases, formatted with a custom Markdown-to-Minecraft chat color engine. Eliminates outdated hardcoded version strings.  
  **動態版本說明與更新日誌指令 (`/shop version`)** — 新增 `/shop version`（別名 `/shop ver`、`/shop 查看版本`、`/shop 版本`）。外掛非同步連線 GitHub Releases API 即時抓取對應版本之發布標題、時間與 Markdown 更新日誌，並以 Minecraft 專屬色彩排版輸出，徹底解決傳統外掛版本說明寫死容易過期的問題。
- **Physical Plugin Jar Replacement & Windows Lock Safe Handling (外掛 Jar 實體安全替換機制)** — When executing update download commands, the updater directly downloads the asset into `plugins/`. For differing filenames, the new jar is written immediately and the old file is scheduled for automatic unlinked deletion on JVM shutdown (`deleteOnExit()`). For identical filenames, atomic replacement or Bukkit `plugins/update/` staging is used to safely handle Windows file locking without crashing.  
  **外掛 Jar 實體安全替換機制** — 執行下載指令時直接將新版本寫入伺服器 `plugins/` 目錄。若檔名不同，新檔直接落地生效並標記舊檔於伺服器關機瞬間自動清除；若檔名相同且遭遇 Windows 檔案鎖定，自動轉存至 `plugins/update/` 於下次重啟時原生覆蓋，杜絕多版本 Jar 重疊衝突。
- **Config Migration Version 3 (設定檔無痛升級至 v3)** — Bumped `config-version` to `3` and added `updater.channel: RELEASE` (options: `RELEASE` or `BETA`). Existing server configs are safely backed up and seamlessly merged with new fields and comments.  
  **設定檔無痛升級至 v3** — 設定檔版本升級至 `3`，新增 `updater.channel` 更新通道偏好設定。既有服主升級時自動備份並保留所有舊數值。

## [1.8.0-beta.5] - 2026-09-12

### Added / 新增
- **Main Menu "All Items" Catalog View (主選單全部商品快捷瀏覽與管理)** — Added an "All Items" button (`ALL_ITEMS_SLOT = 49`, Material: `KNOWLEDGE_BOOK`) on the main shop menu. Players and admins can browse all available items across all enabled categories in a single unified paginated interface, supporting full purchasing, selling, price trend display, and admin direct item modification.  
  **主選單全部商品快捷瀏覽與管理** — 主選單第 5 行中間（Slot 49，知識之書圖示）新增「全部商品」快捷瀏覽功能。玩家與管理員可在此一站式分頁查看所有已啟用的商品，完整支援動態定價、趨勢顯示、購買、收購以及管理員快捷編輯。

### Fixed / 修復
- **Admin Custom Item Display on Container Categories (修復管理員自訂物品在上層分類頁面隱形未顯示的問題)** — Fixed an issue where items added to container categories (e.g. `weapons`, `tools`, `minerals`, `armor`, `blocks`, `food`) through the admin GUI workbench (Slot 47) or `/shop add` were not rendered in `openSubcategoryPage`. Container category pages now dynamically render subcategory folders in top rows and display direct custom items in remaining slots with full pricing lore and interactions.  
  **修復管理員自訂物品在上層分類頁面隱形未顯示問題** — 修復管理員透過 GUI 工作台（Slot 47）或 `/shop add` 上架商品至具有子分類的目錄（如武器、工具、礦產、防具、方塊等）後，`openSubcategoryPage` 僅顯示子分類資料夾而未渲染自訂物品的缺陷。現在上層分類介面會在頂行排列子分類資料夾，並於下方直接展示該分類之自訂商品，支援完整價格標籤、購買與管理操作。
- **Item Amount Normalization on Custom Item Listing & Fingerprinting (自訂物品堆疊數量規格化與防指紋雜湊偏移)** — Fixed item stack amounts > 1 affecting `ItemMatcher.fingerprint(ItemStack)` byte serialization and custom item registration in `ShopConfigService`. Stacks are now normalized to 1 count during fingerprinting and saving, and GUI automatically redirects admins to the target page upon listing.  
  **自訂物品堆疊數量規格化與防指紋雜湊偏移** — 修復管理員放置超過 1 個數量之物品至工作台時，導致 `ItemMatcher` 位元組雜湊偏移及上架範本數量異常的問題。上架與雜湊計算時均統一規格化為 1 個，且管理員上架完成後介面會自動跳轉至商品所在之目標頁數。
- **Automatic Leaf Subcategory Resolution in `/shop add` (指令上架自動解析最深層葉子子分類)** — When the category argument is omitted in `/shop add <price>`, the system now automatically resolves the leaf subcategory path via `ShopSubcategoryResolver` (e.g. Diamond Sword -> `weapons/swords`) instead of placing it into the top-level container.  
  **指令上架自動解析最深層葉子子分類** — 當使用 `/shop add <價格>` 省略分類參數時，系統會透過 `ShopSubcategoryResolver` 自動判定並導向至最底層子分類（如鑽石劍自動分類至 `weapons/swords`），避免直接寫入頂層容器。

## [1.8.0-beta.4] - 2026-09-12

### Fixed / 修復
- **Survival Price Model Netherite Recursion Fix (修復定價模型獄髓物品無限遞迴 StackOverflowError)** — Fixed infinite recursion in `SurvivalPriceModel` caused by matching on `NETHERITE_` prefix before validating tool/armor suffixes (`_HELMET`, `_SWORD`, etc.). Non-equipment netherite materials (`NETHERITE_INGOT`, `NETHERITE_SCRAP`, `NETHERITE_BLOCK`, `NETHERITE_UPGRADE_SMITHING_TEMPLATE`) now cleanly return base resource or pattern pricing, and `calculateBuyPrice(Material, ItemCategory)` overload was introduced for modular pricing.  
  **修復定價模型獄髓物品無限遞迴錯誤** — 修復 `SurvivalPriceModel` 中因在驗證工具/裝備後綴前過早匹配 `NETHERITE_` 前綴（如 `NETHERITE_INGOT` 獄髓錠），導致在計算獄髓鍛造升級配方時與 `res()` 方法相互呼叫引發 `StackOverflowError` 的問題。非裝備類獄髓物品現在能精準回傳基礎資源單價，並新增 `calculateBuyPrice(Material, ItemCategory)` 解耦多載。

## [1.8.0-beta.3] - 2026-09-12

### Added / 新增
- **GitHub Releases Auto-Updater & Safe Update Pipeline (GitHub Releases 自動更新系統與安全管道)** — Integrated asynchronous GitHub Releases checking and asset downloading (`/shop update` & `/shop update download`). Downloaded files are placed in `plugins/update/` to prevent Windows file locking issues during runtime and safely replace the plugin jar on server restart. Includes startup auto-check/auto-download toggles (disabled by default) and admin join notifications.  
  **GitHub Releases 自動更新系統與安全管道** — 整合 GitHub REST API 異步查詢與安全下載機制（支援 `/shop update` 檢查與 `/shop update download` 下載）。下載檔案存放於 `plugins/update/` 資料夾，解決 Windows 系統下 JVM 檔案鎖定無法覆蓋的難題，並於伺服器重啟時由伺服器核心原生安全替換。包含開機自動檢查／自動下載設定項（預設關閉）與管理員進服更新提示。
- **Seamless Config Migration & Comment Preservation Engine (設定檔無痛銜接升級與註解保留引擎)** — Created `ConfigMigrationService` with automatic version tracking (`config-version: 2`). Upon upgrading, existing user configurations (prices, multipliers, tokens, options) are 100% preserved while newly introduced configuration sections, default values, and full Traditional Chinese comments are seamlessly injected without comment stripping. Includes automatic backup generation (`config.backup-v1.yml`).  
  **設定檔無痛銜接升級與註解保留引擎** — 建立 `ConfigMigrationService` 與版本追蹤機制（`config-version: 2`）。外掛升級時 100% 保留服主原先自訂的數值（貨幣符號、價格倍率、Discord Token 等），並將新版本新增的設定項目與完整繁中註解自動注入合併，徹底解決 SnakeYAML 清除註解的通病，並自動產生備份檔案。

## [1.8.0-beta.2] - 2026-09-12

### Added / 新增
- **Dedicated Top-Level Resource Categories & Strict Filtering (頂層獨立五大基礎資源分類與精準過濾)** — Elevated 5 primary gatherable survival resources into independent top-level categories: Logs (`LOGS`), Pure Stones (`STONES`), Farm Crops (`CROPS`), Raw Meat (`RAW_MEAT`), and Minerals (`MINERALS`). Strict filtering ensures only direct mining/harvesting products are included, excluding processed stairs, slabs, ingots, compacted blocks, and cooked foods.  
  **頂層獨立五大基礎資源分類與精準過濾** — 將原木木材 (`LOGS`)、天然石材 (`STONES`)、農耕作物 (`CROPS`)、生鮮肉品 (`RAW_MEAT`) 與礦產原礦 (`MINERALS`) 提升為頂層主分類（Slot 0~4）。嚴密過濾機制確保僅納入純採集收穫物，排除階梯、半磚、石磚、金屬錠與合成方塊。
- **Selective Default Trade Mode Control (預設收購模式精確管控)** — Implemented selective default trade modes: only the 5 primary gatherable resource categories default to `TradeMode.BOTH` (buy & sell enabled). All remaining 12 categories (building blocks, tools, weapons, armor, cooked food, potions, books, redstone, transport, decorations, misc) default to `TradeMode.BUY_ONLY` to prevent economy collapse from mass selling non-resource or manufactured items.  
  **預設收購模式精確管控** — 僅 5 大基礎資源分類預設開啟系統收購 (`TradeMode.BOTH`)，其餘 12 大加工、裝備與衍生分類預設為只賣不收 (`TradeMode.BUY_ONLY`)，杜絕非採集商品無限傾銷沖垮伺服器經濟。
- **Documentation & Category Matrix (分類體系表與文檔更新)** — Added comprehensive default category matrix and hierarchy specifications to `README.md`.  
  **分類體系說明更新** — 於 `README.md` 新增完整預設 17 大分類表格與收購模式說明。

## [1.8.0-beta.1] - 2026-09-12

### Added / 新增
- **Dedicated Mineral Top-Level Category & Silk Touch Subcategories (頂層獨立礦物分類與絲綢鎬子分類)** — Added a dedicated top-level `MINERALS` category (Slot 0), cleanly split into `silk_touch` (ore blocks requiring silk touch to drop as blocks) and `non_silk_touch` (raw ores, ingots, gems, nuggets, and compressed blocks). Block category is now cleanly purged of mineral clutter.  
  **頂層獨立礦物分類與子分類** — 新增頂層獨立主分類「礦物」（Slot 0），並細分為「方塊類礦物（絲綢鎬採集）」與「無絲綢鎬採集礦物（粗礦、寶石、金屬錠等）」。原有方塊分類全面移出礦物，回歸乾淨建材。
- **Fortune-Proof Pricing Model & Rarity Rebalancing (防時運鎬套利定價模型與稀有度重構)** — Adjusted raw ore buying/selling price formulas and survival price anchor baselines to mathematically prevent infinite money exploits using Fortune III picks, while giving deepslate variants and rare ores (like deepslate emerald ore) authentic survival rarity value.  
  **防時運鎬套利定價模型與稀有度重構** — 嚴格調整原礦售價與收購比率，確保原礦售價高於時運 III 期望掉落價值，杜絕透過絲綢鎬速挖、時運鎬暴擊再賣回商店的洗錢漏洞；同時賦予深板岩綠寶石等罕見原礦應有的稀有度價值。
- **Admin Custom Item Selling Workbench & Quick Command (管理員自訂物品上架工作台與指令)** — Admins can now list and sell custom items (custom name, lore, enchants, custom model data, and NBT) via an intuitive 6-row GUI workbench (Slot 47) or quick command `/shop add <price> [category] [mode]`. Items are safely refunded on inventory close or disconnect to prevent loss.  
  **管理員自訂物品上架販售系統** — 提供管理員專屬 6 行 GUI 工作台（分類頁面 Slot 47）與 `/shop add <價格> [分類] [模式]` 指令，完整保留自訂物品之客製化名稱、Lore、附魔與 NBT 數據（以 Base64 持久化），並具備返回、關閉與斷線安全退還防吃裝機制。

## [1.7.4] - 2026-09-12

### Fixed / 修復
- **Sell Chest Item Lore Extraction Prevention (修復物品放進收購箱拿出來標籤殘留問題)** — Implemented PersistentDataContainer (PDC) tracking for sell preview lore, preserving original item lore without overwrite, and intercepting manual item takeout, cursor drags, inventory close, and hotbar swaps to ensure items returned to players are completely clean vanilla items.  
  **修復物品放進收購箱拿出來標籤殘留問題** — 採用 PDC 精確追蹤收購箱價格預覽 Lore 行數，完整保留原物品原有的自訂 Lore，並於點擊拿取、Shift 快速移動、快捷鍵交換、游標拖曳與介面關閉等所有途徑即時還原純淨原物，徹底杜絕單價/小計/───────── 標籤殘留於玩家物品上的問題。

## [1.7.3] - 2026-09-12

### Fixed / 修復
- **Repository Cleanup (儲存庫清理)** — Removed mistakenly tracked `ashop-*.jar` build artifacts from the repository root directory and added `/*.jar` to `.gitignore` to prevent future clutter.  
  **儲存庫清理** — 移除專案根目錄下誤追蹤的編譯產物 `ashop-*.jar`，並於 `.gitignore` 補上 `/*.jar` 規則，避免未來編譯結果再次意外推入儲存庫。

## [1.7.2] - 2026-08-15

### Fixed / 修復
- **Discord Shop Button Interaction Timeout & Parameter Inversion (修復 Discord 商店購買與數量按鈕無回應、超時未及時回應 Bug)** — Fixed mismatched parameter order in `shop:qty:` component ID between builder and listener, fixed missing custom quantity modal handler (`shop:qty_custom:`), aligned purchase button prefix (`shop:buy:`), and wrapped purchase processing with JDA `deferReply(true)` to guarantee instant gateway acknowledgment within milliseconds, completely eliminating the "未及時回應" (Interaction Failed) timeout.  
  **修復 Discord 商店購買與數量按鈕無回應及超時問題** — 修正 `DiscordPanelBuilder` 與 `DiscordShopListener` 在商品數量按鈕上的參數順序不一致問題、補齊自訂數量彈窗 (`shop:qty_custom:`) 互動邏輯、對齊確認購買按鈕 ID 前綴，並在購買交易處理時全面採用 `deferReply(true)` 非同步即時響應機制，徹底解決 Discord 提示「未及時回應」與點擊無效的異常。

## [1.7.1] - 2026-08-11

### Fixed / 修復
- **Bedrock Touch GUI Item Extraction Prevention (徹底修復觸控版/基岩版玩家拖曳 GUI 方塊離線帶走 Bug)** — Implemented PersistentDataContainer (PDC) item tagging (`ashop:gui_item`) on all shop GUI display items, auto-clearing cursor items on inventory close and player disconnect, and cancelling block placement and drop events if any GUI item ever reaches a player's inventory  
  **徹底修復觸控版/基岩版玩家拖曳 GUI 方塊離線帶走 Bug** — 為所有商店 GUI 面板顯示圖示注入 `ashop:gui_item` PDC 標籤，並於介面關閉、玩家離線與重新登入時自動抹除游標與背包內殘留的 GUI 物品；同時監聽放置方塊與丟棄物品事件徹底進行防呆攔截。

### Added / 新增
- **Bedrock Edition GUI Blocking Option (基岩版玩家 GUI 商店限制選項)** — Added `bedrock.block-gui` option in `config.yml` (default `false`), allowing server admins to optionally restrict Bedrock players to Discord bot purchasing if desired  
  **基岩版玩家 GUI 限制設定** — `config.yml` 新增 `bedrock.block-gui` 開關（預設為 `false`，開放全平台使用；管理員可視需要設為 `true` 限制基岩版僅能用 Discord 機器人購買）


---

## [1.7.0] - 2026-08-10


### Fixed / 修復
- **Discord Item Purchasing with Colons (修復 Discord 購買含冒號標籤商品失敗 Bug)** — Fixed an issue where clicking the purchase or quantity buttons on Discord for items containing colons (`:`) in their `catalogKey` (such as enchanted books `enchanted_book:ench:minecraft:luck_of_the_sea:3` or potions) split the key on colons, causing purchase validation to fail with "該商品目前未開放購買". Catalog keys containing colons are now shortened to clean hash keys (`k_...`), and component ID parsing handles colon-delimited parameters safely.  
  **修復 Discord 含冒號商品購買失敗** — 修復 Discord 點擊附魔書（如 `海洋的祝福 III`）、藥水等 `catalogKey` 包含冒號（`:`）之商品時，`componentId.split(":")` 會將 key 切碎導致傳入不完整 ID 報錯「該商品目前未開放購買」。現已強化短 Key 雜湊對照表機制並對冒號參數進行安全防呆組合。

### Added / 新增
- **Discord Online Shop Preview & Purchase (Discord 線上商店預覽與購買)** — Chinese slash command `/商店` (`/shop`), StringSelectMenu category & item browser with real-time dynamic pricing, DiscordSRV account binding verification, and inventory space pre-check protection  
  **Discord 線上商店面板與斜線指令** — 中文斜線指令 `/商店`，支援選單下拉切換 12 大分類與商品、預覽即時動態價格趨勢、DiscordSRV 帳號繫結與遊戲內背包空間防呆預檢直接發貨
- **Backward Compatible Config Auto-Migration (設定檔平滑無縫升級)** — Automatically populates missing `discord:` config fields on plugin enable without requiring user re-configuration  
  **舊設定檔向下相容** — 啟動時自動補充新增之 `discord:` 設定區塊，無需重新設定舊有 `config.yml`

---

### Added / 新增
- **Trade Mode Control (交易模式控制)** — Support `BOTH` (買賣皆可), `BUY_ONLY` (只賣不收), `SELL_ONLY` (只收不賣), `DISABLED` (禁用交易) per item & per category with tree inheritance  
  **商品與分類交易模式** — 支援單一商品與整個分類獨立設定「買賣皆可、只賣不收、只收不賣、禁用交易」，包含層級繼承與收購箱連動
- **Disabled Item Display (禁用交易顯示)** — Items in `DISABLED` mode remain visible in shop GUI, but purchase and sell actions are blocked with status hint  
  **禁用交易仍可瀏覽** — 設定為禁用交易之商品依然會顯示於商店 GUI 中供玩家查看，但禁止買賣並提示「暫不開放交易」
- **Middle Click Admin Edit (滾輪中鍵編輯)** — Admins can use Middle Click (mouse wheel) or Shift+Right Click on items/categories to open Edit GUI  
  **滾輪中鍵編輯** — 管理員除 Shift+右鍵外，亦可使用「滾輪中鍵」點擊物品或分類直接進入編輯選單
- **Independent Category Delete (獨立刪除分類選項)** — Added explicit Delete Category button in Category Admin GUI  
  **獨立刪除分類** — 分類編輯面板提供獨立刪除按鈕，可直接從 GUI 刪除整個分類資料夾

---

## [1.6.6] - 2026-07-11

### Added / 新增
- **Price cap indicators** — GUI and `/shop price` show `已達上限` / `已達下限` when min/max multiplier is hit  
  **漲跌停提示** — 觸及價格上下限時，GUI 與 `/shop price` 顯示「已達上限／下限」
- **Sell price trend** — sell panel and `/shop price` show buyback trend (e.g. `↓-12%`)  
  **收購價趨勢** — 收購面板與查價指令顯示收購價漲跌幅
- **Dual market counters** in `market-data.yml`: `buys`/`sells` (effective) and `total-buys`/`total-sells` (all trades)  
  **雙軌市場統計** — 有效計價次數與全部交易次數分開記錄

### Changed / 變更
- **Effective buy/sell at cap** — purchases while at max cap (or sales at min cap) no longer inflate effective counters; restoring base price only requires selling the effective amount that caused the cap (1:1 by default)  
  **漲停有效計次** — 漲停後多買、跌停後多賣不計入有效次數；賣出漲停前的有效數量即可恢復原價
- Default `per-sell-decrease` changed to `2.0` (matches `per-buy-increase` for 1:1 recovery)  
  預設 `per-sell-decrease` 改為 `2.0`，與 `per-buy-increase` 對齊（1:1 恢復）

---

## [1.6.5] - 2026-07-11

### Changed / 變更
- **Survival-based pricing** — prices derived from obtain method, crafting cost, and loot rarity  
  **生存定價** — 依取得方式、配方成本、戰利品稀有度計算基準價
- Calibrated anchors: Diorite 9/6, Diamond Pickaxe 1000/700, Mace 180000/120000, Elytra 130000/9500  
  校準基準：閃長岩、鑽石鎬、重錘、鞘翅
- Default `sell-ratio` changed to 2/3 (0.667); Elytra uses per-item sell-ratio override  
  預設收購比例改為 2/3；鞘翅另設低收購比例
- Admin: `/ashop resync-prices` recalculates existing `shop/` prices without wiping categories  
  管理員可用 `/ashop resync-prices` 重算現有商品價格

---

## [1.6.0] - 2026-07-11

### Added / 新增
- **Nested shop categories** — folders like `shop/blocks/building/wood/items.yml`; GUI browses subcategories like Creative mode  
  **巢狀子分類** — 支援 `shop/方塊/建築/木材/items.yml` 多層結構，GUI 像創造模式一樣逐層瀏覽
- Blocks split into building (wood/stone/copper), dyed (wool/carpet/concrete/glass…), natural (ores/leaves/terrain…), etc.  
  方塊細分為建築、染色、自然、功能性等子分類
- `/shop reset` generates full nested default tree for all 12 top categories  
  `/shop reset` 會產生完整巢狀預設分類樹

### Fixed / 修復
- Large categories (e.g. blocks) no longer freeze GUI on click — async open with loading hint  
  大型分類（如方塊）點擊不再卡住 — 非同步開啟並顯示載入提示

---

## [1.6.3] - 2026-07-11

### Changed / 變更
- Default shop (`/shop reset` & first-run seed) now only includes survival-obtainable items  
  預設商店僅含生存可取得物品，排除指令方塊、光源方塊、生怪蛋等
- Config: `shop.survival-only-defaults: true` (set false to restore old all-items behavior)  
  設定檔可關閉此過濾

### Fixed / 修復
- Shift+Right-click admin edit works in search results GUI  
  搜尋結果頁 Shift+右鍵管理員編輯

---

## [1.6.2] - 2026-07-11

### Added / 新增
- `/ashop help` full command & GUI tutorial (`/shop help` also works)  
  `/ashop help` 完整指令與 GUI 教學
- Auto-seed default full-item nested shop on first install when shop/ is empty  
  首次安裝且 shop/ 為空時，自動建立預設全物品商店

---

## [1.6.1] - 2026-07-11

### Added / 新增
- **Category purchase toggle** — `allow-buy: false` on any category blocks player purchases for that branch (inherited by subcategories)  
  **分類購買開關** — 在 `items.yml` 設 `allow-buy: false` 可禁止該分類（含所有子分類）的購買
- Admin category settings GUI (slot 48 or Shift+Right-click subcategory)  
  管理員分類設定 GUI（slot 48 或 Shift+右鍵子分類）

---

## [1.5.1] - 2026-07-11

### Fixed / 修復
- Unified price lookup and sell acceptance logic (no more “price shows OK but sell rejected”)  
  統一查價與收購判定，避免查價可收購但實際被拒
- GUI flow fixes: chat await cleanup, ESC no longer reopens sub-menus, sell confirm anti double-click  
  GUI 流程修復：清除聊天等待狀態、ESC 不再拉回子介面、收購確認防連點
- Admin item editor shows effective price after server exchange rate  
  管理員商品編輯顯示匯率換算後的實際單價
- Offline seller payments via Vault offline deposit  
  賣家離線時款項仍會入帳

---

## [1.2.6] - 2026-07-11

### Changed / 變更
- **System shop only** — players buy from / sell to system; player listings disabled by default  
  **純系統商店** — 玩家只能跟系統買賣，預設禁止玩家上架
- `/shop sell` now sells held item to system at dynamic buy price × `sell-ratio`  
  `/shop sell` 改為賣給系統，收購價 = 動態購買價 × 比例
- `/shop price` shows both system sell and buy prices  
  `/shop price` 同時顯示系統售價與收購價
- Removed「我的上架」from GUI  
  GUI 移除「我的上架」

---

## [1.2.5] - 2026-07-11

### Added / 新增
- **Shop category configs** — `plugins/ashop/shop/<category>/items.yml` auto-generated on first run  
  **分類商店設定** — 首次啟動自動建立 `shop/<分類>/items.yml`，管理員可直接編輯上下架與單項基準價
- `/shop reload` reloads shop category files  
  `/shop reload` 會重新載入 shop 分類設定

---

## [1.2.4] - 2026-07-11

### Added / 新增
- Custom language files in `plugins/ashop/locales/` with config-driven locale registration  
  支援 data 資料夾自訂語系檔，config 可登記任意語言代碼
- Auto-extract `_template.properties` for new custom languages  
  自訂語言首次載入自動產生翻譯範本

---

### Fixed / 修復
- **Major lag fix** — catalog browse mode, indexed lookups, debounced async saves  
  **大幅修復卡頓** — 目錄即時瀏覽、索引快取、延遲非同步存檔

### Changed / 變更
- Default `default-prices.mode: catalog` (no thousands of YAML listings)  
  預設改為 `catalog` 模式，不再建立數千筆系統上架
- Item matching O(1) via fingerprint index  
  物品比對改為 O(1) 指紋索引

---

### Changed / 變更
- Repositioned branding around **dynamic economy** as the core feature  
  品牌定位調整為以**動態經濟**為核心賣點
- README, plugin description, and GUI title updated  
  更新 README、插件描述與 GUI 標題

---

### Changed / 變更
- README defaults to Traditional Chinese; English version at `README.en.md` with switch button  
  README 預設繁體中文，英文版見 `README.en.md`（頂部按鈕切換）

---

## [1.2.0] - 2026-07-11

### Added / 新增
- **Dynamic pricing** — buy increases price, sell/list decreases, scarcity raises price  
  **動態定價** — 越買越貴、越賣越便宜、物以稀為貴
- Configurable float rates in `dynamic-pricing.*` (% per buy/sell/stock shortage)  
  `dynamic-pricing.*` 可設定浮動幅度（%）
- `/shop price` — check market price for held item  
  `/shop price` 查詢手持物品市價
- GUI shows price trend (↑/↓ +%)  
  GUI 顯示價格趨勢（↑/↓ +%）
- Market stats persisted in `market-data.yml`  
  市場統計持久化至 `market-data.yml`

### Changed / 變更
- `/shop sell` without price uses suggested dynamic price (if enabled)  
  `/shop sell` 省略價格時使用建議動態價

---

## [1.1.0] - 2026-07-11

### Added / 新增
- **Multi-language support** — UI messages, categories, and commands are localized  
  **多語言支援** — 介面訊息、分類、指令皆已本地化
- **`/lang` command** — switch language in-game (`zh_tw`, `en_us`)  
  **`/lang` 指令** — 遊戲內切換語言（`zh_tw`、`en_us`）
- Per-player language preference persisted in `player-locales.yml  
  玩家語言偏好持久化至 `player-locales.yml`
- Cross-locale item search (match names in any loaded language)  
  跨語系物品搜尋（任一已載入語言名稱皆可命中）
- Bilingual README and separate CHANGELOG  
  雙語 README 與獨立 CHANGELOG

### Changed / 變更
- `config.yml`: `locale` replaced by `languages.default` + `languages.available`  
  `config.yml`：`locale` 改為 `languages.default` + `languages.available`
- Category display names moved to locale files (`category.*`)  
  分類顯示名稱移至語系檔（`category.*`）

---

## [1.0.0] - 2026-07-11

### Added / 新增
- Initial release: full vanilla catalog, categories, search, NBT listing/buying  
  初版發布：全物品目錄、分類、搜尋、NBT 上架購買
- Enchanted book and potion variant support  
  附魔書與藥水變體支援
- Vault economy integration  
  Vault 經濟整合
