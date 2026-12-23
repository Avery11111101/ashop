package com.avery.shop.pricing;

import com.avery.shop.ShopPlugin;
import com.avery.shop.catalog.ItemCatalog;
import com.avery.shop.catalog.ItemMatcher;
import com.avery.shop.shop.ShopListing;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 動態定價 - 越買越貴、越賣越便宜、物以稀為貴
 * <p>
 * 漲停／跌停後的買賣仍寫入 total-buys / total-sells，但不增加有效 buys / sells，
 * 避免「買 100 個漲停、卻要賣 100 個才恢復」的問題。
 */
public final class DynamicPricingService {

    private static final double CAP_EPSILON = 1e-9;
    private static final long REVERSION_CHECK_TICKS = 60 * 20L;

    private final ShopPlugin plugin;
    private final ItemCatalog catalog;
    private final Object marketLock = new Object();
    private final Map<String, MarketData> market = new ConcurrentHashMap<>();
    private org.bukkit.scheduler.BukkitTask reversionTask;
    private volatile long lastReversionAt = 0L;
    private volatile boolean warnedInvalidMultRange = false;

    public DynamicPricingService(ShopPlugin plugin, ItemCatalog catalog) {
        this.plugin = plugin;
        this.catalog = catalog;
    }

    public void load() {
        var loaded = MarketStorage.loadSnapshot(plugin);
        synchronized (marketLock) {
            market.clear();
            market.putAll(loaded.items());
            lastReversionAt = loaded.lastReversionAt();
        }
        checkAndMigrateConfig();
        startReversionTask();
    }

    public void save() {
        Map<String, MarketData> snapshot;
        long savedLastReversionAt;
        synchronized (marketLock) {
            snapshot = Map.copyOf(market);
            savedLastReversionAt = lastReversionAt;
        }
        MarketStorage.saveSnapshot(plugin, snapshot, savedLastReversionAt);
    }

    public long getLastReversionAt() {
        return lastReversionAt;
    }

    public void setLastReversionAt(long lastReversionAt) {
        this.lastReversionAt = Math.max(0L, lastReversionAt);
    }

    /**
     * 重置指定物品的動態市場資料（買賣計數歸零），回傳是否原本存在資料。
     */
    public boolean resetItemMarket(String catalogKey) {
        if (catalogKey == null) return false;
        synchronized (marketLock) {
            return market.remove(catalogKey) != null;
        }
    }

    public void checkAndMigrateConfig() {
        var cfg = plugin.getConfig();
        if (!cfg.contains("dynamic-pricing.auto-reversion")) {
            cfg.set("dynamic-pricing.auto-reversion.enabled", false);
            cfg.set("dynamic-pricing.auto-reversion.interval-minutes", 60);
            cfg.set("dynamic-pricing.auto-reversion.increase-rate-percent", 1.0);
            cfg.set("dynamic-pricing.auto-reversion.decrease-rate-percent", 1.0);
            plugin.saveConfig();
            plugin.getLogger().info("已自動升級寫入物價自動回歸設定 (dynamic-pricing.auto-reversion) 至 config.yml");
        }
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("dynamic-pricing.enabled", true);
    }

    public boolean isAutoReversionEnabled() {
        return plugin.getConfig().getBoolean("dynamic-pricing.auto-reversion.enabled", false);
    }

    public void stopReversionTask() {
        if (reversionTask != null) {
            reversionTask.cancel();
            reversionTask = null;
        }
    }

    public void startReversionTask() {
        stopReversionTask();
        if (!isEnabled()) {
            return;
        }
        if (!isAutoReversionEnabled()) {
            plugin.getLogger().info("[物價自動回歸] 目前已停用 (dynamic-pricing.auto-reversion.enabled: false)");
            return;
        }
        if (!plugin.getConfig().getBoolean("dynamic-pricing.system-shop", true)) {
            plugin.getLogger().warning("[物價自動回歸] 未啟動：dynamic-pricing.system-shop 為 false");
            return;
        }

        int intervalMinutes = Math.max(1, plugin.getConfig().getInt("dynamic-pricing.auto-reversion.interval-minutes", 60));
        long intervalMillis = intervalMinutes * 60_000L;
        long now = System.currentTimeMillis();
        if (lastReversionAt <= 0L) {
            lastReversionAt = now;
            save();
        }
        long remainingMinutes = Math.max(0L, (intervalMillis - (now - lastReversionAt) + 59_999L) / 60_000L);

        reversionTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            try {
                checkAndRunDueReversion(System.currentTimeMillis());
            } catch (Exception e) {
                plugin.getLogger().warning("物價自動回歸任務執行異常：" + e.getMessage());
            }
        }, REVERSION_CHECK_TICKS, REVERSION_CHECK_TICKS);

        plugin.getLogger().info(String.format(
                "已啟動物價自動回歸任務，執行週期：每 %d 分鐘一次（每 1 分鐘檢查到期，距下次回歸約 %d 分鐘）",
                intervalMinutes, remainingMinutes
        ));
    }

    /**
     * 依持久化時間戳檢查是否已達回歸週期；到期時執行回歸並寫回新的執行時間。
     */
    public int checkAndRunDueReversion(long nowMillis) {
        if (!isEnabled() || !isAutoReversionEnabled()) {
            return 0;
        }
        if (!plugin.getConfig().getBoolean("dynamic-pricing.system-shop", true)) {
            return 0;
        }

        int intervalMinutes = Math.max(1, plugin.getConfig().getInt("dynamic-pricing.auto-reversion.interval-minutes", 60));
        long intervalMillis = intervalMinutes * 60_000L;
        if (lastReversionAt <= 0L) {
            lastReversionAt = nowMillis;
            save();
            return 0;
        }
        if (nowMillis - lastReversionAt < intervalMillis) {
            return 0;
        }

        int adjusted = processAutoReversionInternal(nowMillis, true);
        return adjusted;
    }

    public int processAutoReversion() {
        return processAutoReversionInternal(System.currentTimeMillis(), false);
    }

    private int processAutoReversionInternal(long nowMillis, boolean alwaysPersistTimestamp) {
        if (!isEnabled() || !isAutoReversionEnabled()) {
            return 0;
        }
        if (!plugin.getConfig().getBoolean("dynamic-pricing.system-shop", true)) {
            return 0;
        }

        var cfg = readConfig();
        double increaseRatePercent = plugin.getConfig().getDouble("dynamic-pricing.auto-reversion.increase-rate-percent", 1.0);
        double decreaseRatePercent = plugin.getConfig().getDouble("dynamic-pricing.auto-reversion.decrease-rate-percent", 1.0);

        double increaseDelta = increaseRatePercent / 100.0;
        double decreaseDelta = decreaseRatePercent / 100.0;

        if (cfg.perBuy <= 0 && cfg.perSell <= 0) {
            if (alwaysPersistTimestamp) {
                lastReversionAt = nowMillis;
                save();
            }
            return 0;
        }

        double minDev = cfg.minMult - 1.0;
        double maxDev = cfg.maxMult - 1.0;
        var shopCfg = plugin.getShopConfigService();

        int adjustedCount = 0;
        synchronized (marketLock) {
            for (var entry : market.entrySet()) {
                String key = entry.getKey();
                MarketData data = entry.getValue();

                double rawBasePrice = shopCfg != null
                        ? shopCfg.getBasePrice(key, shopCfg.findCategoryIdForCatalogKey(key))
                        : plugin.getConfig().getDouble("dynamic-pricing.base-price", 10.0);
                double fixedBasePrice = shopCfg != null
                        ? shopCfg.applyServerPrice(rawBasePrice)
                        : rawBasePrice;

                double rawDev = data.getTotalBuys() * cfg.perBuy - data.getTotalSells() * cfg.perSell;
                double currentDev = clamp(rawDev, minDev, maxDev);

                if (currentDev > CAP_EPSILON) {
                    if (cfg.perBuy <= 0) continue;
                    double targetDev = Math.max(0.0, currentDev - decreaseDelta);

                    double oldMult = 1.0 + currentDev;
                    double newMult = 1.0 + targetDev;
                    double oldPrice = applyPriceBounds(fixedBasePrice * oldMult).price();
                    double newPrice = applyPriceBounds(fixedBasePrice * newMult).price();

                    double newBuys = (targetDev + data.getTotalSells() * cfg.perSell) / cfg.perBuy;
                    data.setTotalBuys(newBuys);
                    adjustedCount++;

                    plugin.getLogger().info(String.format(
                            "[物價調整] 物品 %s 價格從 $%.2f (偏離 +%.1f%%) 依跌幅 -%.1f%% 回歸至 $%.2f (定價: $%.2f)",
                            key, oldPrice, (oldMult - 1.0) * 100.0, decreaseRatePercent, newPrice, fixedBasePrice
                    ));
                } else if (currentDev < -CAP_EPSILON) {
                    if (cfg.perSell <= 0) continue;
                    double targetDev = Math.min(0.0, currentDev + increaseDelta);

                    double oldMult = 1.0 + currentDev;
                    double newMult = 1.0 + targetDev;
                    double oldPrice = applyPriceBounds(fixedBasePrice * oldMult).price();
                    double newPrice = applyPriceBounds(fixedBasePrice * newMult).price();

                    double newSells = (data.getTotalBuys() * cfg.perBuy - targetDev) / cfg.perSell;
                    data.setTotalSells(newSells);
                    adjustedCount++;

                    plugin.getLogger().info(String.format(
                            "[物價調整] 物品 %s 價格從 $%.2f (偏離 %.1f%%) 依漲幅 +%.1f%% 回歸至 $%.2f (定價: $%.2f)",
                            key, oldPrice, (oldMult - 1.0) * 100.0, increaseRatePercent, newPrice, fixedBasePrice
                    ));
                }
            }
            lastReversionAt = nowMillis;
        }

        if (adjustedCount > 0) {
            save();
            plugin.getLogger().info("[物價自動回歸] 已完成週期性物價調整，共調整 " + adjustedCount + " 項商品價格向基準值靠攏");
        } else if (alwaysPersistTimestamp) {
            save();
        }
        return adjustedCount;
    }

    /**
     * 取得物品 catalog key，無法辨識時用 fingerprint
     */
    public String resolveKey(ItemStack item) {
        if (item == null || item.getType().isAir()) return null;
        var entry = catalog.findMatching(item);
        if (entry != null) return entry.getKey();
        return ItemMatcher.fingerprint(item);
    }

    /**
     * 批次報價結果
     */
    public record BatchQuote(double totalPrice, double finalMultiplier, double averageUnitPrice, boolean arbitrageLocked) {
        public BatchQuote(double totalPrice, double finalMultiplier, double averageUnitPrice) {
            this(totalPrice, finalMultiplier, averageUnitPrice, false);
        }
    }

    private record BoundedPrice(double price, boolean cappedMin, boolean cappedMax) {}

    /**
     * 計算當前動態價格（含定價與影響因子明細）
     */
    public PriceQuote quote(String catalogKey, double basePrice, int activeStock) {
        if (!isEnabled() || catalogKey == null) {
            var bounded = applyPriceBounds(basePrice);
            var factors = new ArrayList<PriceQuote.PriceFactor>();
            if (bounded.cappedMax()) {
                factors.add(new PriceQuote.PriceFactor(PriceQuote.FactorType.PRICE_CAP_MAX, ""));
            } else if (bounded.cappedMin()) {
                factors.add(new PriceQuote.PriceFactor(PriceQuote.FactorType.PRICE_CAP_MIN, ""));
            }
            return new PriceQuote(bounded.price(), 1.0, 0.0, PriceQuote.PriceCap.NONE, basePrice, factors);
        }

        double totalBuys;
        double totalSells;
        synchronized (marketLock) {
            var data = market.getOrDefault(catalogKey, MarketData.EMPTY);
            totalBuys = data.getTotalBuys();
            totalSells = data.getTotalSells();
        }
        var cfg = readConfig();

        double tradeDelta = totalBuys * cfg.perBuy - totalSells * cfg.perSell;
        int shortage = Math.max(0, cfg.referenceStock - activeStock);
        double scarcityDelta = shortage * cfg.perShortage;
        double rawMultiplier = 1.0 + tradeDelta + scarcityDelta;
        double multiplier = clamp(rawMultiplier, cfg.minMult, cfg.maxMult);

        var bounded = applyPriceBounds(basePrice * multiplier);
        double changePercent = (multiplier - 1.0) * 100.0;
        var cap = resolveCap(rawMultiplier, multiplier, cfg);

        var factors = new ArrayList<PriceQuote.PriceFactor>();
        double tradePercent = tradeDelta * 100.0;
        if (Math.abs(tradePercent) > 0.05) {
            factors.add(new PriceQuote.PriceFactor(PriceQuote.FactorType.DYNAMIC, String.format("%+.1f%%", tradePercent)));
        }
        double scarcityPercent = scarcityDelta * 100.0;
        if (scarcityPercent > 0.05) {
            factors.add(new PriceQuote.PriceFactor(PriceQuote.FactorType.SCARCITY, String.format("+%.1f%%", scarcityPercent)));
        }
        if (cap == PriceQuote.PriceCap.MAX) {
            factors.add(new PriceQuote.PriceFactor(PriceQuote.FactorType.MULT_CAP_MAX, ""));
        } else if (cap == PriceQuote.PriceCap.MIN) {
            factors.add(new PriceQuote.PriceFactor(PriceQuote.FactorType.MULT_CAP_MIN, ""));
        }
        if (bounded.cappedMax()) {
            factors.add(new PriceQuote.PriceFactor(PriceQuote.FactorType.PRICE_CAP_MAX, ""));
        } else if (bounded.cappedMin()) {
            factors.add(new PriceQuote.PriceFactor(PriceQuote.FactorType.PRICE_CAP_MIN, ""));
        }

        return new PriceQuote(bounded.price(), multiplier, changePercent, cap, basePrice, factors);
    }

    public PriceQuote quoteForListing(ShopListing listing, int activeStock) {
        var key = resolveKey(listing.getItem());
        var base = getBasePrice(listing);
        return quote(key, base, activeStock);
    }

    /**
     * 取得上架的基準價（動態計算時的起點）
     */
    public double getBasePrice(ShopListing listing) {
        var systemId = java.util.UUID.fromString("00000000-0000-0000-0000-000000000001");
        if (listing.getSellerId().equals(systemId)) {
            var key = resolveKey(listing.getItem());
            var shopCfg = plugin.getShopConfigService();
            if (shopCfg != null && key != null) {
                return shopCfg.applyServerPrice(shopCfg.getBasePrice(key, shopCfg.findCategoryIdForCatalogKey(key)));
            }
            return plugin.getConfig().getDouble("dynamic-pricing.base-price",
                    plugin.getConfig().getDouble("default-prices.base-price", 10.0));
        }
        return listing.getPrice();
    }

    public boolean useDynamicForListing(ShopListing listing) {
        if (!isEnabled()) return false;
        var systemId = java.util.UUID.fromString("00000000-0000-0000-0000-000000000001");
        if (listing.getSellerId().equals(systemId)) {
            return plugin.getConfig().getBoolean("dynamic-pricing.system-shop", true);
        }
        return plugin.getConfig().getBoolean("dynamic-pricing.player-listings", false);
    }

    public double getEffectivePrice(ShopListing listing, int activeStock) {
        if (!useDynamicForListing(listing)) {
            return listing.getPrice();
        }
        return quoteForListing(listing, activeStock).price();
    }

    public double getSuggestedPrice(ItemStack item, int activeStock) {
        var key = resolveKey(item);
        var shopCfg = plugin.getShopConfigService();
        double base;
        if (shopCfg != null && key != null) {
            base = shopCfg.applyServerPrice(shopCfg.getBasePrice(key, shopCfg.findCategoryIdForCatalogKey(key)));
        } else {
            base = plugin.getConfig().getDouble("dynamic-pricing.base-price",
                    plugin.getConfig().getDouble("default-prices.base-price", 10.0));
        }
        return quote(key, base, activeStock).price();
    }

    /**
     * 計算單筆交易購買報價（動態定價依「每筆交易」計數，不再按數量累進）
     */
    public BatchQuote calculateBatchBuyQuote(String catalogKey, double basePrice, int activeStock, int amount) {
        if (amount <= 0) {
            return new BatchQuote(0.0, 1.0, applyPriceBounds(basePrice).price());
        }
        if (!isEnabled() || catalogKey == null) {
            double unitPrice = applyPriceBounds(basePrice).price();
            return new BatchQuote(unitPrice * amount, 1.0, unitPrice);
        }

        double simBuys;
        double simSells;
        synchronized (marketLock) {
            var data = market.getOrDefault(catalogKey, MarketData.EMPTY);
            simBuys = data.getTotalBuys();
            simSells = data.getTotalSells();
        }
        var cfg = readConfig();

        double rawMult = rawMultiplier(simBuys, simSells, activeStock, cfg);
        double clampedMult = clamp(rawMult, cfg.minMult, cfg.maxMult);
        double unitPrice = applyPriceBounds(basePrice * clampedMult).price();
        double totalPrice = unitPrice * amount;

        // 模擬本筆交易結束後的倍率（僅 +1 筆交易）
        if (rawMult < cfg.minMult - CAP_EPSILON) {
            double[] adjusted = alignToMinCap(simBuys, simSells, rawMult, cfg);
            simBuys = adjusted[0];
            simSells = adjusted[1];
            rawMult = rawMultiplier(simBuys, simSells, activeStock, cfg);
        }
        if (rawMult < cfg.maxMult - CAP_EPSILON) {
            simBuys += 1.0;
        }
        double finalMultiplier = clamp(rawMultiplier(simBuys, simSells, activeStock, cfg), cfg.minMult, cfg.maxMult);

        return new BatchQuote(totalPrice, finalMultiplier, unitPrice);
    }

    /**
     * 計算批次出售報價（動態定價依「每筆交易」計數，內含套利防護鎖）
     */
    public BatchQuote calculateBatchSellQuote(String catalogKey, double basePrice, int activeStock, int amount, double sellRatio) {
        return calculateIncrementalSellQuote(catalogKey, basePrice, activeStock, 0, amount, sellRatio, 1.0);
    }

    public BatchQuote calculateIncrementalSellQuote(String catalogKey, double basePrice, int activeStock,
                                                    int soldOffset, int amount, double sellRatio) {
        return calculateIncrementalSellQuote(catalogKey, basePrice, activeStock, soldOffset, amount, sellRatio, 1.0);
    }

    /**
     * 支援耐久度係數的出售報價計算（每筆交易只計算一次動態倍率，不再依數量遞減）
     */
    public BatchQuote calculateIncrementalSellQuote(String catalogKey, double basePrice, int activeStock,
                                                    int soldOffset, int amount, double sellRatio, double durabilityFactor) {
        if (amount <= 0) {
            return new BatchQuote(0.0, 1.0, 0.0);
        }
        double factor = Math.max(0.0, durabilityFactor);
        if (!isEnabled() || catalogKey == null) {
            double unitPrice = applyPriceBounds(basePrice * sellRatio * factor).price();
            return new BatchQuote(unitPrice * amount, 1.0, unitPrice);
        }

        double simBuys;
        double simSells;
        synchronized (marketLock) {
            var data = market.getOrDefault(catalogKey, MarketData.EMPTY);
            simBuys = data.getTotalBuys();
            simSells = data.getTotalSells();
        }
        var cfg = readConfig();

        double rawMult = rawMultiplier(simBuys, simSells, activeStock, cfg);
        double clampedMult = clamp(rawMult, cfg.minMult, cfg.maxMult);
        double unitPrice = applyPriceBounds(basePrice * clampedMult * sellRatio * factor).price();
        double totalIncome = unitPrice * amount;

        // 模擬本筆交易結束後的倍率（僅 +1 筆交易）
        if (rawMult > cfg.maxMult + CAP_EPSILON) {
            double[] adjusted = alignToMaxCap(simBuys, simSells, rawMult, cfg);
            simBuys = adjusted[0];
            simSells = adjusted[1];
            rawMult = rawMultiplier(simBuys, simSells, activeStock, cfg);
        }
        if (rawMult > cfg.minMult + CAP_EPSILON) {
            simSells += 1.0;
        }

        // 套利防護判斷：同一批次的總出售收入不得高於該筆交易後的重新買入成本
        boolean arbitrageLocked = false;
        double rebuyCost = simulateBatchBuyCost(simBuys, simSells, basePrice, activeStock, amount, cfg);
        if (totalIncome >= rebuyCost) {
            totalIncome = applyPriceBounds(rebuyCost * 0.99).price();
            arbitrageLocked = true;
        }

        double finalRawMult = rawMultiplier(simBuys, simSells, activeStock, cfg);
        double finalMultiplier = clamp(finalRawMult, cfg.minMult, cfg.maxMult);
        double averageUnitPrice = totalIncome / amount;

        return new BatchQuote(totalIncome, finalMultiplier, averageUnitPrice, arbitrageLocked);
    }

    /**
     * 模擬在指定的 buys/sells 狀態下單筆買入 amount 個物品所需的總成本
     */
    private double simulateBatchBuyCost(double startBuys, double startSells, double basePrice,
                                        int activeStock, int amount, PricingConfig cfg) {
        double rawMult = rawMultiplier(startBuys, startSells, activeStock, cfg);
        double clampedMult = clamp(rawMult, cfg.minMult, cfg.maxMult);
        double unitPrice = applyPriceBounds(basePrice * clampedMult).price();
        return unitPrice * amount;
    }

    /**
     * 記錄單筆購買
     */
    public void recordBuy(String catalogKey, int activeStock) {
        recordBatchBuy(catalogKey, activeStock, 1);
    }

    /**
     * 批次記錄購買：全部交易寫入 allBuys；
     * 達上限時停住不再增加有效 buys；若原低於下限，先拉回下限再計入本次買入，確保反方向變動立即生效
     */
    public void recordBatchBuy(String catalogKey, int activeStock, int amount) {
        if (!isEnabled() || catalogKey == null || amount <= 0) return;
        synchronized (marketLock) {
            var data = market.computeIfAbsent(catalogKey, k -> new MarketData(0, 0));
            var cfg = readConfig();
            double currentBuys = data.getTotalBuys();
            double currentSells = data.getTotalSells();
            boolean changed = false;
            for (int i = 0; i < amount; i++) {
                double rawMult = rawMultiplier(currentBuys, currentSells, activeStock, cfg);
                if (rawMult < cfg.minMult - CAP_EPSILON) {
                    double[] adjusted = alignToMinCap(currentBuys, currentSells, rawMult, cfg);
                    currentBuys = adjusted[0];
                    currentSells = adjusted[1];
                    changed = true;
                    rawMult = rawMultiplier(currentBuys, currentSells, activeStock, cfg);
                }
                if (rawMult < cfg.maxMult - CAP_EPSILON) {
                    currentBuys += 1.0;
                    changed = true;
                }
                data.recordAllBuy();
            }
            if (changed) {
                data.setTotalBuys(currentBuys);
                data.setTotalSells(currentSells);
            }
        }
    }

    /**
     * 記錄單筆出售
     */
    public void recordSell(String catalogKey, int activeStock) {
        recordBatchSell(catalogKey, activeStock, 1);
    }

    /**
     * 批次記錄出售：全部交易寫入 allSells；
     * 達下限時停住不再增加有效 sells；若原高於上限，先拉回上限再計入本次賣出，確保反方向變動立即生效
     */
    public void recordBatchSell(String catalogKey, int activeStock, int amount) {
        if (!isEnabled() || catalogKey == null || amount <= 0) return;
        synchronized (marketLock) {
            var data = market.computeIfAbsent(catalogKey, k -> new MarketData(0, 0));
            var cfg = readConfig();
            double currentBuys = data.getTotalBuys();
            double currentSells = data.getTotalSells();
            boolean changed = false;
            for (int i = 0; i < amount; i++) {
                double rawMult = rawMultiplier(currentBuys, currentSells, activeStock, cfg);
                if (rawMult > cfg.maxMult + CAP_EPSILON) {
                    double[] adjusted = alignToMaxCap(currentBuys, currentSells, rawMult, cfg);
                    currentBuys = adjusted[0];
                    currentSells = adjusted[1];
                    changed = true;
                    rawMult = rawMultiplier(currentBuys, currentSells, activeStock, cfg);
                }
                if (rawMult > cfg.minMult + CAP_EPSILON) {
                    currentSells += 1.0;
                    changed = true;
                }
                data.recordAllSell();
            }
            if (changed) {
                data.setTotalBuys(currentBuys);
                data.setTotalSells(currentSells);
            }
        }
    }

    public Map<String, MarketData> getMarketSnapshot() {
        synchronized (marketLock) {
            return Map.copyOf(market);
        }
    }

    private boolean isAtMaxCap(String catalogKey, int activeStock) {
        var cfg = readConfig();
        var data = market.getOrDefault(catalogKey, MarketData.EMPTY);
        return rawMultiplier(data, activeStock, cfg) >= cfg.maxMult - CAP_EPSILON;
    }

    private boolean isAtMinCap(String catalogKey, int activeStock) {
        var cfg = readConfig();
        var data = market.getOrDefault(catalogKey, MarketData.EMPTY);
        return rawMultiplier(data, activeStock, cfg) <= cfg.minMult + CAP_EPSILON;
    }

    private static double rawMultiplier(double totalBuys, double totalSells, int activeStock, PricingConfig cfg) {
        double multiplier = 1.0;
        multiplier += totalBuys * cfg.perBuy;
        multiplier -= totalSells * cfg.perSell;
        int shortage = Math.max(0, cfg.referenceStock - activeStock);
        multiplier += shortage * cfg.perShortage;
        return multiplier;
    }

    private static double rawMultiplier(MarketData data, int activeStock, PricingConfig cfg) {
        return rawMultiplier(data.getTotalBuys(), data.getTotalSells(), activeStock, cfg);
    }

    /**
     * 若歷史資料或設定調整導致 rawMult 低於下限，將有效計次拉回恰好等於下限的位置
     */
    private static double[] alignToMinCap(double buys, double sells, double rawMult, PricingConfig cfg) {
        double deficit = cfg.minMult - rawMult;
        if (deficit <= CAP_EPSILON) return new double[]{buys, sells};
        if (cfg.perSell > 0) {
            double reduce = Math.min(sells, deficit / cfg.perSell);
            sells -= reduce;
            deficit -= reduce * cfg.perSell;
        }
        if (deficit > CAP_EPSILON && cfg.perBuy > 0) {
            buys += deficit / cfg.perBuy;
        }
        return new double[]{buys, sells};
    }

    /**
     * 若歷史資料或設定調整導致 rawMult 高於上限，將有效計次拉回恰好等於上限的位置
     */
    private static double[] alignToMaxCap(double buys, double sells, double rawMult, PricingConfig cfg) {
        double excess = rawMult - cfg.maxMult;
        if (excess <= CAP_EPSILON) return new double[]{buys, sells};
        if (cfg.perBuy > 0) {
            double reduce = Math.min(buys, excess / cfg.perBuy);
            buys -= reduce;
            excess -= reduce * cfg.perBuy;
        }
        if (excess > CAP_EPSILON && cfg.perSell > 0) {
            sells += excess / cfg.perSell;
        }
        return new double[]{buys, sells};
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static PriceQuote.PriceCap resolveCap(double rawMultiplier, double clampedMultiplier,
                                                   PricingConfig cfg) {
        if (rawMultiplier >= cfg.maxMult - CAP_EPSILON
                || clampedMultiplier >= cfg.maxMult - CAP_EPSILON) {
            return PriceQuote.PriceCap.MAX;
        }
        if (rawMultiplier <= cfg.minMult + CAP_EPSILON
                || clampedMultiplier <= cfg.minMult + CAP_EPSILON) {
            return PriceQuote.PriceCap.MIN;
        }
        return PriceQuote.PriceCap.NONE;
    }

    private BoundedPrice applyPriceBounds(double rawPrice) {
        var cfg = plugin.getConfig();
        double minPrice = Math.max(0.01, cfg.getDouble("shop.pricing.min-price", 0.01));
        double maxPrice = Math.max(minPrice, cfg.getDouble("shop.pricing.max-price", 100000.0));
        double step = cfg.getDouble("shop.pricing.round-to", 0.01);

        boolean cappedMin = rawPrice < minPrice - CAP_EPSILON;
        boolean cappedMax = rawPrice > maxPrice + CAP_EPSILON;
        double bounded = Math.max(minPrice, Math.min(maxPrice, rawPrice));
        if (step > 0) {
            bounded = Math.round(bounded / step) * step;
            bounded = Math.max(minPrice, Math.min(maxPrice, bounded));
        }
        return new BoundedPrice(bounded, cappedMin, cappedMax);
    }

    private PricingConfig readConfig() {
        var cfg = plugin.getConfig();
        double minMult = cfg.getDouble("dynamic-pricing.min-multiplier", 0.2);
        double maxMult = cfg.getDouble("dynamic-pricing.max-multiplier", 5.0);
        if (minMult > maxMult) {
            if (!warnedInvalidMultRange) {
                plugin.getLogger().warning(String.format(
                        "設定錯誤：dynamic-pricing.min-multiplier (%.2f) 大於 max-multiplier (%.2f)，已自動對調以避免鎖死物價。",
                        minMult, maxMult));
                warnedInvalidMultRange = true;
            }
            double tmp = minMult;
            minMult = maxMult;
            maxMult = tmp;
        } else {
            warnedInvalidMultRange = false;
        }
        return new PricingConfig(
                cfg.getDouble("dynamic-pricing.per-buy-increase", 2.0) / 100.0,
                cfg.getDouble("dynamic-pricing.per-sell-decrease", 2.0) / 100.0,
                cfg.getDouble("dynamic-pricing.per-stock-shortage-increase", 3.0) / 100.0,
                cfg.getInt("dynamic-pricing.reference-stock", 5),
                minMult,
                maxMult
        );
    }

    private record PricingConfig(
            double perBuy,
            double perSell,
            double perShortage,
            int referenceStock,
            double minMult,
            double maxMult
    ) {}
}
