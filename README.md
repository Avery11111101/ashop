<div align="right">

[![English](https://img.shields.io/badge/🌐-English-blue?style=for-the-badge)](README.en.md)

</div>

# ashop

> **動態經濟商店** — 價格隨供需即時浮動，越買越貴、越賣越便宜、物以稀為貴。

> ⚠️ **專案開發聲明**：本專案除了構想在 Minecraft 遊戲中進行實機測試之外，基本上全部程式碼與文檔均由 AI 生成與撰寫，人類開發者（Avery）僅進行架構審核以及功能發想與引導。

Paper **26.1 ~ 26.4.1** 伺服器插件（主要針對 **Paper 26.3 / 26.4** 實現與測試，CI 同步編譯 `26.1`、`26.2`、`26.3`、`26.4`、`26.4.1` 多版本，Java 25 運行環境），以**玩家驅動的動態市場**為核心，搭配原版全物品目錄、多語搜尋與可自訂 Data Components (NBT) 比對規則。

---

## 動態經濟（核心）

ashop 不是固定標價的傳統商店。每一筆交易都會影響市場：

| 玩家行為 | 市場反應 |
|----------|----------|
| **購買** | 該物品漲價 ↑ |
| **賣給系統** | 該物品跌價 ↓ |
| **庫存稀少** | 額外漲價 ↑（物以稀為貴） |

價格依 `market-data.yml` 累積的有效買賣次數與即時庫存計算，GUI 即時顯示趨勢（`↑+25%`）；觸及上下限時顯示「已達上限／下限」。  
所有浮動幅度皆可在 `config.yml` 以**百分比**自由調整。

```yaml
dynamic-pricing:
  enabled: true
  base-price: 10.0
  per-buy-increase: 2.0              # 每買一次 +2%
  per-sell-decrease: 2.0             # 每賣給系統一次 -2%（預設 1:1 恢復）
  per-stock-shortage-increase: 3.0   # 庫存每少 1 件 +3%
  reference-stock: 5                 # 稀缺基準
  min-multiplier: 0.2                # 最低 20%
  max-multiplier: 5.0                # 最高 500%

  # 基準值物價自動回歸機制（時間週期自動回調）
  auto-reversion:
    enabled: false                   # 預設關閉
    interval-minutes: 60             # 每 60 分鐘（1小時）執行一次
    increase-rate-percent: 1.0       # 物價低於基準價時每小時 +1.0% 回歸
    decrease-rate-percent: 1.0       # 物價高於基準價時每小時 -1.0% 回歸
```

漲停後的購買仍記錄於 `total-buys`，但不計入有效 `buys`；恢復原價只需賣出造成漲停的有效數量。

用 `/shop price` 可隨時查詢手持物品的**系統售價與收購價**（含趨勢）。

---

## 其他功能

- **獨立基礎資源分類與收購管控** — 頂層獨立「礦產與原礦」、「原木木材」、「天然石材」、「農耕作物」、「生鮮肉品」等 5 大採集資源分類，預設開放系統收購與玩家買賣（TradeMode.BOTH）；其餘分類（採集工具、作戰武器、防禦護甲、熟食料理、鍊金藥水、魔法附魔書、紅石機關、加工建材等）預設為只賣不收（TradeMode.BUY_ONLY），防止伺服器經濟被非必要或衍生商品無限制收購沖垮
- **收購箱價值估計與全面統計** — 開啟收購箱（`/shop sell`）時，底部總計按鈕完整顯示放入物品總組數與個數、全部物品的商店購買總估值、可收購與不可收購統計、可收購原買價與現售金額對比以及預估回收折率；放入各商品亦即時標註商店原買價，讓出售價值一目了然
- **全商品統一分頁瀏覽** — 主選單（Slot 49，知識之書圖示）提供「全部商品」快捷頁面，一站式分頁查看全伺服器所有已啟用分類之商品，支援即時動態定價、趨勢漲跌、左鍵購買與管理員右鍵編輯
- **可視化分類與子分類即時建立** — 主畫面左下角（Slot 45，箱子圖示）可直接點擊新增頂層新分類；進入各分類或商品目錄頁面（Slot 46，儲物車圖示）可一鍵在當前目錄下建立全新子分類，支援互動對話框輸入 ID 與自訂名稱，無需重啟伺服器或進入後台建立 YAML 資料夾
- **管理員自訂物品上架系統** — 支援 GUI 拖放工作台（分類列表與上層分類 Slot 47）與 `/shop add` 指令，可放入任何原版或帶有自訂 NBT/名稱/Lore/附魔的自訂裝備販售，自動判定最深層葉子子分類，上架後自動跳轉至目標頁面
- **防時運鎬套利定價體系** — 嚴密推導原礦與成品礦物價格比率，杜絕時運 III 刷錢漏洞
- **基岩版 (Bedrock) 觸控保護** — 自動辨識 Floodgate / Geyser 玩家，禁止開啟遊戲內 GUI 避免面板操作異常，引導至 Discord Bot 購買
- **Discord 線上商店預覽與購買** — 中文斜線指令 `/商店`、動態選單與 DiscordSRV 帳號繫結、背包空間防呆交割

- **Discord 每日/每週/每月營運報表** — 斜線指令 `/report` 查詢，Bot 頻道附帶永久按鈕與下拉選單（切換熱門商品 Top 10、活躍玩家榜與系統明細），支援定期自動推播與 Webhook
- **跨插件禮包商店連動 (`acheckin`)** — 若伺服器同時安裝 `acheckin`，商店主面板自動顯示「禮包商店」入口卡片，點擊可直接開啟每日簽到／隨機禮包商店並支援一鍵返回（管理員可 `Shift + 右鍵` 隱藏或於設定恢復）
- **購買前確認與個人偏好設定** — 支援全域預設 `gui.confirm-before-buy` 與玩家個人三態偏好（跟隨全域 / 手動開啟 / 手動關閉）；可透過 GUI 角落設定按鈕、確認視窗快捷關閉或 `/shop confirm [on|off|toggle|reset]` 隨時切換
- **GitHub Releases 自動更新與設定檔無縫銜接** — 支援遊戲內指令 `/ashop update` / `/ashop update install [release|beta] [mc版本]` 非同步檢查與下載最新發布版本，自動偵測伺服器 Minecraft 版本並精準匹配對應的 `-mc<版本>.jar`（亦支援手動指定版本與向下相容備援）；支援伺服器開機自動檢查/下載（預設關閉，可於設定檔自訂開啟）；外掛升級時自動無痛銜接保留所有自訂設定並補全新項目與中文註解（附帶自動備份）
- **多語搜尋** — 物品 ID + 本地化名稱，支援自訂語系檔
- **遊戲內語言切換** — `/lang`，可在 config 新增任意語言
- **NBT 完整支援與可忽略 Data Components** — 附魔書、藥水、自訂 NBT 皆可交易；支援於 `config.yml`（v5）的 `item-matching.ignored-data-components` 自訂要忽略的 Data Component 鍵值（例如 `minecraft:max_stack_size`、`minecraft:repair_cost`），統一套用至目錄、上架、收購與查價等所有比對流程
- **Vault 經濟** — 整合 Vault 及經濟插件

---

## 預設商店分類體系

ashop 預設提供完善的原版全物品分類體系。為了維持伺服器經濟平衡並防止通貨膨脹，系統將預設分類嚴格劃分為**「5 大基礎資源（預設開放收購）」**與**「12 大加工/產物分類（預設只賣不收）」**：

| 圖示 | 頂層分類 ID | 繁體中文名稱 | 預設交易模式 | 結構層級 | 包含核心範例與定位 |
|:---:|:---|:---|:---:|:---:|:---|
| ⛏️ | `minerals` | **礦產與原礦** | **可買可賣 (BOTH)** | 雙子分類 (Container) | 純挖掘產物（原礦石 vs 粗礦/天然寶石），防時運套利 |
| 🪵 | `logs` | **原木木材** | **可買可賣 (BOTH)** | 單層全品項 (Leaf) | 各樹種原生原木、去皮原木與菌柄（排除木板等加工品） |
| 🪨 | `stones` | **天然石材** | **可買可賣 (BOTH)** | 單層全品項 (Leaf) | 純石頭、深板岩、花崗岩、玄武岩等（排除階梯半磚石磚） |
| 🌾 | `crops` | **農耕作物** | **可買可賣 (BOTH)** | 單層全品項 (Leaf) | 小麥、馬鈴薯、胡蘿蔔、甘蔗、可可豆、南瓜、西瓜、各類種子 |
| 🥩 | `raw_meat` | **生鮮肉品** | **可買可賣 (BOTH)** | 單層全品項 (Leaf) | 生牛肉、生豬肉、生羊肉、生雞肉、生兔肉、生鱈魚、生鮭魚等 |
| 🧱 | `blocks` | **建築方塊** | **只賣不收 (BUY_ONLY)** | 巢狀多層 (Container) | 建築構件（木製品/石材變種/銅建材）、染色、自然、功能性方塊 |
| ⛏️ | `tools` | **採集工具** | **只賣不收 (BUY_ONLY)** | 容器 (Container) | 鎬、斧、鏟、鋤、工具雜項（剪刀/刷子/釣竿等） |
| ⚔️ | `weapons` | **作戰武器** | **只賣不收 (BUY_ONLY)** | 容器 (Container) | 劍、遠程武器（弓/弩）、特殊武器（三叉戟/重錘） |
| 🛡️ | `armor` | **防禦護甲** | **只賣不收 (BUY_ONLY)** | 容器 (Container) | 頭盔、胸甲、護腿、靴子、盾牌、鞘翅、馬鎧與狼鎧 |
| 🍲 | `food` | **熟食料理** | **只賣不收 (BUY_ONLY)** | 容器 (Container) | 熟食烹飪（熟牛排/熟豬排/麵包等）、點心與特色食品 |
| 🧪 | `potions` | **鍊金藥水** | **只賣不收 (BUY_ONLY)** | 容器 (Container) | 飲用藥水、噴濺藥水、滯留藥水各效果等級變體 |
| 📖 | `enchanted_books` | **魔法附魔書** | **只賣不收 (BUY_ONLY)** | 單層全品項 (Leaf) | 原版全附魔與全等級附魔書 |
| 🔴 | `redstone` | **紅石機關** | **只賣不收 (BUY_ONLY)** | 容器 (Container) | 紅石元件（線/火把/中繼器/比較器）、機械方塊（活塞/漏斗/發射器等） |
| 🛒 | `transport` | **交通載具** | **只賣不收 (BUY_ONLY)** | 容器 (Container) | 鐵軌、各式木船、礦車與鞍 |
| 🎨 | `decorations` | **裝飾物品** | **只賣不收 (BUY_ONLY)** | 容器 (Container) | 旗幟、蠟燭、坐墊 (Cushions)、花盆、物品展示框、盔甲架等 |
| 🥚 | `spawn_eggs` | **生物生怪蛋** | **只賣不收 (BUY_ONLY)** | 容器 (Container) | 被動、敵對與首領生怪蛋（預設受生存過濾器排除） |
| 📦 | `misc` | **雜項物資** | **只賣不收 (BUY_ONLY)** | 容器 (Container) | 金屬錠、皮革、羽毛、骨頭、合成材料與鍊金素材 |

> **提示**：管理員可隨時於 `plugins/ashop/shop/<分類>/items.yml` 自訂或修改各分類/商品的 `trade-mode`（`BOTH`、`BUY_ONLY` 或 `SELL_ONLY`）。

---

## 安裝

1. 依伺服器版本將對應 JAR（如 `ashop-1.13.0-mc26.3.jar`、`ashop-1.13.0-mc26.4.jar`；亦提供 `26.1`、`26.2`、`26.4.1` 建置產物）放入 `plugins/` 資料夾
2. 安裝 [Vault](https://www.spigotmc.org/resources/vault.34315/) 及經濟插件（如 EssentialsX）
3. 重啟伺服器

### 進階設定：忽略特定 NBT / Data Components 鍵值

若伺服器允許玩家調整物品堆疊上限（`minecraft:max_stack_size`）等屬性，導致收購或查價無法匹配商店範本，可於 `config.yml` 設定要忽略的 Data Component 鍵值（預設留空 `[]`，修改後執行 `/shop reload` 即刻生效）：

```yaml
item-matching:
  ignored-data-components:
    - "minecraft:max_stack_size"
    # 其他常見範例：
    # - "minecraft:repair_cost"
    # - "minecraft:custom_name"
    # - "minecraft:lore"
```

> 支援完整格式（`"minecraft:max_stack_size"`）與簡寫（`"max_stack_size"`）；此規則會統一套用至目錄、上架、收購、查價等所有比對流程。

---

## 指令

| 指令 | 說明 |
|------|------|
| `/ashop` 或 `/shop` | 開啟動態市場 GUI |
| `/ashop help` | 查看完整指令與 GUI 教學 |
| `/ashop price` | 查詢系統售價與收購價 |
| `/ashop version` | 查看目前外掛版本與 GitHub 最新 Release 詳細更新日誌 |
| `/ashop search <關鍵字>` | 搜尋物品 |
| `/ashop sell` | 開啟收購箱（角落支援一鍵填入與查看可收購商品） |
| `/ashop sellable` | 查看目前開放系統收購的所有商品清單 |
| `/ashop add <價格> [分類] [模式]` | 將手持自訂物品上架至商店（管理員） |
| `/ashop report <daily|weekly|monthly>` | 查詢商店營運報表，加上 `send` 可推播至 Discord（管理員） |
| `/ashop update [check\|download] [release\|beta]` | 檢查或下載 GitHub Releases 最新發行版本，支援正式版/測試版雙軌自選並自動替換外掛檔（管理員） |
| `/ashop reload` | 重新載入（管理員） |
| `/ashop reset` | 還原預設全物品商店（管理員） |
| `/lang <語言>` | 切換介面語言 |

**首次安裝**：若 `plugins/ashop/shop/` 尚無商品分類，插件會自動建立預設巢狀商店（僅含**生存可取得**物品，可在 `config.yml` 關閉 `shop.survival-only-defaults`）。

**別名：** `/商店` `/vs` `/language` `/語言`

---

## 設定

```yaml
# GitHub Releases 自動更新設定 (方案 C 雙重推播制)
updater:
  check-on-startup: false       # 伺服器開機時是否自動檢查更新（預設關閉）
  auto-download: false          # 發現新版本時是否自動下載至 plugins/（預設關閉，需重啟生效）
  notify-admin-on-join: true   # 管理員登入時是否提示新版本通知
  repo: "Avery11111101/ashop"   # GitHub 專案倉庫
  channel: RELEASE              # 自動更新偏好通道 (RELEASE: 正式穩定版 | BETA: 搶先測試版)

system-shop:
  enabled: true
  player-listings: false   # 禁止玩家上架
  sell-to-system: true     # 允許賣給系統
  sell-ratio: 0.5          # 收購價 = 購買價 × 50%
  require-listed-item: true

shop:
  pricing:
    labor-economy:
      hourly-wage: 1000.0   # 每小時基準工時產值（遊戲幣/小時）
      vein-miner: false     # 連鎖挖礦修正開關（true 啟用連鎖產能折減）
    exchange:
      multiply: 1.0   # 基準價 ×1
      add: 0.0        # 再加 0（先乘後加）

languages:
  default: zh_tw
  fallback: en_us
  locales:
    zh_tw: 繁體中文
    en_us: English
    ja_jp: 日本語          # 自訂語言：新增代碼 + 建立 locales/ja_jp.properties

gui:
  confirm-before-buy: true  # 全域預設：購買商品前是否彈出確認視窗

integration:
  acheckin:
    notify-missing: true      # 未安裝 acheckin 時是否對管理員顯示整合引導
    show-pack-category: true  # 是否於主面板顯示禮包商店分類入口
```

- 語系檔：`plugins/ashop/locales/`（首次啟動自動釋出 `zh_tw`、`en_us`、`_template`）
- **商店分類**：完全由 `plugins/ashop/shop/<分類>/items.yml` 定義（可自由新增/刪除分類）
- 自訂語言：在 `locales` 加入代碼，複製 `_template.properties` 翻譯即可
- 完整設定：`plugins/ashop/config.yml`
- 市場統計：`plugins/ashop/market-data.yml`

---

## 資料架構

### 伺服器執行期資料（`plugins/ashop/`）

```text
plugins/ashop/
├── config.yml                  # 主設定檔（動態定價、工時經濟、Discord、自動更新、跨插件整合）
├── config.backup-v<版>.yml     # 設定檔升級時自動建立的備份
├── market-data.yml             # 動態定價市場統計（有效與總計買賣次數）
├── transactions.yml            # 營運報表交易明細紀錄（防抖批次寫入）
├── listings.yml                # 玩家上架資料（非純系統商店模式使用）
├── player-locales.yml          # 玩家個人介面語系偏好
├── player-settings.yml         # 玩家個人設定（例如購買前確認三態偏好）
├── locales/                    # 語系檔與翻譯快取
│   ├── zh_tw.properties        # 繁體中文
│   ├── en_us.properties        # 英文
│   ├── _template.properties    # 自訂語系範本
│   ├── cache_zh_tw.json        # 官方繁中語言包快取（非同步更新）
│   └── README.txt              # 語系檔說明
└── shop/                       # 巢狀商店分類與商品設定（可自由增刪）
    ├── _template/
    │   └── items.yml           # 分類設定範本
    ├── README.txt              # 商店分類結構說明
    └── <分類>/                 # 支援多層子分類，例如 blocks/building/wood/items.yml
        └── items.yml           # 該分類的啟用狀態、trade-mode、商品價格與自訂 NBT
```

> 註：檔案寫入皆透過原子化覆寫機制（`.tmp` 暫存替換），降低當機造成資料損毀的風險。

### 專案原始碼結構（`src/`）

```text
src/
├── main/
│   ├── java/com/avery/shop/
│   │   ├── ShopPlugin.java     # 插件入口與各服務生命週期管理
│   │   ├── catalog/            # 原版全物品目錄、變體展開、NBT 比對、生存過濾與定價模型
│   │   ├── command/            # /ashop (/shop) 與 /lang 指令及 Tab 補全
│   │   ├── config/             # config.yml 版本檢測與無縫遷移備份
│   │   ├── discord/            # JDA / DiscordSRV 線上商店面板、互動監聽與報表排程
│   │   ├── economy/            # Vault 經濟介面整合
│   │   ├── gui/                # 遊戲內 GUI（主選單、分類、搜尋、收購箱、購買確認、管理員面板）
│   │   ├── integration/        # acheckin 等跨插件反射軟依賴橋接
│   │   ├── locale/             # 多語系載入、玩家偏好與官方語言包快取
│   │   ├── pricing/            # 動態定價、邊際累進計價、防套利與自動回歸排程
│   │   ├── report/             # 每日/每週/每月營運報表統計與防抖持久化
│   │   ├── shop/               # 商店核心邏輯、分類樹載入、交易模式、玩家設定與非同步存檔
│   │   ├── update/             # GitHub Releases 自動更新檢查、下載與通知
│   │   └── util/               # 原子寫檔、基岩版偵測、背包空間計算、Discord Webhook
│   └── resources/
│       ├── config.yml          # 預設設定檔
│       ├── plugin.yml          # 插件描述與指令/權限宣告
│       ├── locales/            # 內建繁中、英文與語系範本
│       └── shop/_template/     # 內建分類範本
└── test/
    └── java/com/avery/shop/    # 分類驗證、設定遷移、定價模型、動態定價、存檔報表、更新與整合測試
```

---

## 編譯

```bash
gradle build
```

需要 **Java 25+**。

---

## 參與貢獻：協助物品分類與發送 PR

歡迎協助改善 ashop 的**預設全物品分類**！如果你想幫忙調整物品歸類或子分類結構，請參考以下指引：

> 若只是想調整**自己伺服器**的商店分類，無需修改原始碼或發 PR，直接編輯 `plugins/ashop/shop/<分類>/items.yml` 即可。

### 1. 需要修改哪些檔案？

| 檔案路徑 | 用途 |
|:---|:---|
| `src/main/java/com/avery/shop/catalog/ItemCategory.java` | 定義 17 個頂層分類列舉與圖示 |
| `src/main/java/com/avery/shop/catalog/ItemCatalog.java` | 頂層分類判定邏輯（`categorize`、`isMineral`、`isLog`、`isPureStone`、`isRawMeat` 等） |
| `src/main/java/com/avery/shop/shop/ShopSubcategoryResolver.java` | 子分類路徑對應（如 `blocks/building/wood`）、圖示 `iconFor()` 與排序 `slotOrder()` |
| `src/main/java/com/avery/shop/catalog/SurvivalObtainability.java` | 生存可取得過濾器（排除指令方塊、測試方塊、生怪蛋等） |
| `src/main/resources/locales/zh_tw.properties`、`en_us.properties` | 若新增或重新命名子分類，同步補上對應的顯示名稱 |
| `src/test/java/com/avery/shop/catalog/CategoryVerification.java` | 分類斷言測試（請為你的調整補上或更新測試案例） |

> **補充**：若調整涉及特殊物品的價格計算（例如竹筏、工具、載具），可一併檢查 `src/main/java/com/avery/shop/catalog/SurvivalPriceModel.java`。

### 2. 分類原則（必讀）

- **保護伺服器經濟平衡**：5 大基礎資源（`minerals`、`logs`、`stones`、`crops`、`raw_meat`）預設為 `BOTH`（可買可賣），其餘 12 類預設為 `BUY_ONLY`（只賣不收）。**請勿將加工品或合成方塊放進 5 大基礎資源**（例如 `IRON_INGOT`、`RAW_IRON_BLOCK`、`STONE_BRICKS`、`OAK_PLANKS`），以免破壞經濟。
- **留意條件比對順序**：`ItemCatalog.java` 的 `categorize()` 由上往下依序判斷，請確認不會誤判關鍵字重疊的物品（如 `CRAFTING_TABLE` 含 `RAFT`、`STONE_BRICKS` 含 `STONE` 等）。
- **保持子分類命名一致**：子分類路徑請使用小寫英文與斜線（如 `blocks/functional`、`misc/brewing`），並同步更新 `iconFor()` 與 `slotOrder()`。

### 3. 本地測試與驗證

修改完成後，請先在本地執行測試（需要 **Java 25+**）：

```bash
# macOS / Linux
./gradlew check

# Windows (PowerShell)
.\gradlew.bat check

# 若本機已安裝系統 Gradle
gradle check
```

`check` 會自動執行 `verifyCategories`（`CategoryVerification`）等測試，確認所有分類與 `TradeMode` 驗證皆通過。若要確認可完整打包：

```bash
./gradlew build
```

### 4. 如何發送 Pull Request（PR）

1. **Fork 專案**：前往 [Avery11111101/ashop](https://github.com/Avery11111101/ashop) 點擊右上角 **Fork**。
2. **Clone 到本地並建立分支**：
   ```bash
   git clone https://github.com/<你的帳號>/ashop.git
   cd ashop
   git checkout -b fix/item-categories
   ```
3. **修改分類並補齊測試**：依上述檔案修改分類規則與 `CategoryVerification.java`。
4. **執行驗證**：執行 `./gradlew check` 確保全數通過。
5. **提交並推送到你的 Fork**：
   ```bash
   git add .
   git commit -m "修正部分原版物品預設分類歸屬"
   git push origin fix/item-categories
   ```
6. **發起 PR**：回到 GitHub 上的 `Avery11111101/ashop`，點擊 **Compare & pull request**，目標分支選擇 `main`。
7. **PR 說明建議包含**：
   - **調整的物品清單**：格式建議為 `物品 ID：原分類 → 新分類`（例如 `CRAFTING_TABLE：transport → blocks/functional`）
   - **調整原因**：簡述為何更適合放在新分類
   - **測試結果**：附上 `./gradlew check` 通過的結果（截圖或輸出摘要）

> 提示：一次 PR 建議專注於一組相關的分類調整，方便維護者快速審查與合併。

---

## 更新日誌

更新日誌已獨立維護於 [CHANGELOG.md](CHANGELOG.md)。
