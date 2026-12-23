package com.avery.shop.pricing;

import com.avery.shop.ShopPlugin;
import org.bukkit.configuration.file.YamlConfiguration;

import java.lang.reflect.Field;
import sun.misc.Unsafe;

/**
 * 動態定價「每筆交易計數」、套利防護、邊界驗證與價格明細單元測試
 */
public class DynamicPricingBatchTest {

    public static void main(String[] args) throws Exception {
        System.out.println("Running DynamicPricingBatchTest (每筆交易動態定價與修正驗證)...");

        ShopPlugin plugin = createMockPlugin();
        DynamicPricingService pricing = new DynamicPricingService(plugin, null);

        testPerTransactionBuyQuote(pricing);
        testPerTransactionSellQuote(pricing);
        testArbitrageProtectionNormal(pricing);
        testArbitrageProtectionExtremeRatio(pricing);
        testCapStopAndImmediateReverse(pricing);
        testOvershotCapImmediateReverse(pricing);
        testInvalidMinMaxMultiplierGuard(plugin, pricing);
        testResetItemMarket(pricing);
        testPriceBreakdownAndBounds(plugin, pricing);
        testMarketStorageReversionTimestampRoundTrip();
        testAutoReversionDueCheckAndAdjustment();

        System.out.println("==================================================");
        System.out.println("DynamicPricingBatchTest ALL PASSED 100%!");
        System.out.println("==================================================");
    }

    private static void testPerTransactionBuyQuote(DynamicPricingService pricing) {
        System.out.println("1. 測試單筆購買交易計數（買 10 個只推進 1 次倍率）...");
        String key = "test_diamond";
        double basePrice = 100.0;
        int activeStock = 5;
        int amount = 10;

        double singleUnit = pricing.quote(key, basePrice, activeStock).price();
        DynamicPricingService.BatchQuote batchQuote = pricing.calculateBatchBuyQuote(key, basePrice, activeStock, amount);

        if (Math.abs(batchQuote.totalPrice() - singleUnit * amount) > 1e-4) {
            throw new AssertionError(String.format("單筆購買總價 $%.2f 應等於單價×數量 $%.2f！",
                    batchQuote.totalPrice(), singleUnit * amount));
        }
        if (Math.abs(batchQuote.finalMultiplier() - 1.02) > 1e-6) {
            throw new AssertionError(String.format("買 10 個（1 筆交易）後倍率應為 1.02x，實際 %.4fx！",
                    batchQuote.finalMultiplier()));
        }

        pricing.recordBuy(key, activeStock);
        PriceQuote after = pricing.quote(key, basePrice, activeStock);
        if (Math.abs(after.multiplier() - 1.02) > 1e-6) {
            throw new AssertionError("recordBuy 後倍率應為 1.02x，實際：" + after);
        }

        System.out.printf("   OK: 買 %d 個總價=$%.2f, 交易後倍率=%.2fx%n",
                amount, batchQuote.totalPrice(), after.multiplier());
    }

    private static void testPerTransactionSellQuote(DynamicPricingService pricing) {
        System.out.println("2. 測試單筆出售交易計數（賣 10 個只推進 1 次倍率）...");
        String key = "test_gold";
        double basePrice = 50.0;
        int activeStock = 5;
        double sellRatio = 0.5;

        double singleSell = pricing.quote(key, basePrice, activeStock).price() * sellRatio;
        DynamicPricingService.BatchQuote sellBatch = pricing.calculateBatchSellQuote(key, basePrice, activeStock, 10, sellRatio);

        if (Math.abs(sellBatch.totalPrice() - singleSell * 10) > 1e-4) {
            throw new AssertionError(String.format("單筆出售總價 $%.2f 應等於單價×數量 $%.2f！",
                    sellBatch.totalPrice(), singleSell * 10));
        }
        if (Math.abs(sellBatch.finalMultiplier() - 0.98) > 1e-6) {
            throw new AssertionError(String.format("賣 10 個（1 筆交易）後倍率應為 0.98x，實際 %.4fx！",
                    sellBatch.finalMultiplier()));
        }
        if (sellBatch.arbitrageLocked()) {
            throw new AssertionError("正常收購比例不應觸發套利鎖！");
        }

        System.out.printf("   OK: 賣 10 個收益=$%.2f, 交易後倍率=%.2fx%n",
                sellBatch.totalPrice(), sellBatch.finalMultiplier());
    }

    private static void testArbitrageProtectionNormal(DynamicPricingService pricing) {
        System.out.println("3. 測試常規參數下套利防護（買入後立即全數賣出）...");
        String key = "test_emerald";
        double basePrice = 100.0;
        int activeStock = 5;
        int amount = 50;
        double sellRatio = 0.6;

        double buyCost = pricing.calculateBatchBuyQuote(key, basePrice, activeStock, amount).totalPrice();
        pricing.recordBuy(key, activeStock);
        double sellIncome = pricing.calculateBatchSellQuote(key, basePrice, activeStock, amount, sellRatio).totalPrice();

        double profit = sellIncome - buyCost;
        if (profit >= 0) {
            throw new AssertionError(String.format("套利漏洞存在！買入 $%.2f，賣出 $%.2f，獲利 $%.2f >= 0！",
                    buyCost, sellIncome, profit));
        }

        System.out.printf("   OK: 買入=$%.2f, 賣出=$%.2f, 玩家淨虧損=$%.2f%n",
                buyCost, sellIncome, -profit);
    }

    private static void testArbitrageProtectionExtremeRatio(DynamicPricingService pricing) {
        System.out.println("4. 測試極端異常參數套利防護 (sellRatio = 1.5)...");
        String key = "test_netherite";
        double basePrice = 1000.0;
        int activeStock = 5;
        int amount = 20;
        double extremeSellRatio = 1.5;

        DynamicPricingService.BatchQuote sellQuote = pricing.calculateBatchSellQuote(
                key, basePrice, activeStock, amount, extremeSellRatio);
        if (!sellQuote.arbitrageLocked()) {
            throw new AssertionError("極端收購比例 1.5x 下應標記 arbitrageLocked=true！");
        }

        System.out.printf("   OK: 在極端收購比例 1.5x 下，受套利鎖約束為 $%.2f (arbitrageLocked=true)%n",
                sellQuote.totalPrice());
    }

    private static void testCapStopAndImmediateReverse(DynamicPricingService pricing) {
        System.out.println("5. 測試達下限／上限停住，反方向交易 1 次立即啟動...");
        String key = "test_cap_reverse";
        double basePrice = 100.0;
        int activeStock = 5;

        pricing.recordBatchSell(key, activeStock, 200);
        PriceQuote atMin = pricing.quote(key, basePrice, activeStock);
        if (Math.abs(atMin.multiplier() - 0.2) > 1e-6 || atMin.cap() != PriceQuote.PriceCap.MIN) {
            throw new AssertionError("賣出 200 次後應停在下限 0.2x，實際：" + atMin);
        }

        pricing.recordBuy(key, activeStock);
        PriceQuote afterOneBuy = pricing.quote(key, basePrice, activeStock);
        if (Math.abs(afterOneBuy.multiplier() - 0.22) > 1e-6 || afterOneBuy.cap() != PriceQuote.PriceCap.NONE) {
            throw new AssertionError("跌停後買 1 次應立即回升至 0.22x，實際：" + afterOneBuy);
        }

        pricing.recordBatchBuy(key, activeStock, 400);
        PriceQuote atMax = pricing.quote(key, basePrice, activeStock);
        if (Math.abs(atMax.multiplier() - 5.0) > 1e-6 || atMax.cap() != PriceQuote.PriceCap.MAX) {
            throw new AssertionError("買入 400 次後應停在上限 5.0x，實際：" + atMax);
        }

        pricing.recordSell(key, activeStock);
        PriceQuote afterOneSell = pricing.quote(key, basePrice, activeStock);
        if (Math.abs(afterOneSell.multiplier() - 4.98) > 1e-6 || afterOneSell.cap() != PriceQuote.PriceCap.NONE) {
            throw new AssertionError("漲停後賣 1 次應立即回落至 4.98x，實際：" + afterOneSell);
        }

        System.out.printf("   OK: 跌停=%.2fx→買1次=%.2fx, 漲停=%.2fx→賣1次=%.2fx%n",
                atMin.multiplier(), afterOneBuy.multiplier(), atMax.multiplier(), afterOneSell.multiplier());
    }

    private static void testOvershotCapImmediateReverse(DynamicPricingService pricing) throws Exception {
        System.out.println("6. 測試超出邊界之歷史資料，反方向交易 1 次立即拉回並啟動...");
        Field marketField = DynamicPricingService.class.getDeclaredField("market");
        marketField.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<String, MarketData> market = (java.util.Map<String, MarketData>) marketField.get(pricing);

        double basePrice = 100.0;
        int activeStock = 5;

        market.put("test_oversell", new MarketData(0, 100));
        pricing.recordBuy("test_oversell", activeStock);
        PriceQuote afterBuy = pricing.quote("test_oversell", basePrice, activeStock);
        if (Math.abs(afterBuy.multiplier() - 0.22) > 1e-6) {
            throw new AssertionError("超賣狀態買 1 次應拉回下限並立即升至 0.22x，實際：" + afterBuy);
        }

        market.put("test_overbuy", new MarketData(400, 0));
        pricing.recordSell("test_overbuy", activeStock);
        PriceQuote afterSell = pricing.quote("test_overbuy", basePrice, activeStock);
        if (Math.abs(afterSell.multiplier() - 4.98) > 1e-6) {
            throw new AssertionError("超買狀態賣 1 次應拉回上限並立即降至 4.98x，實際：" + afterSell);
        }

        System.out.printf("   OK: 超賣拉回→買1次=%.2fx, 超買拉回→賣1次=%.2fx%n",
                afterBuy.multiplier(), afterSell.multiplier());
    }

    private static void testInvalidMinMaxMultiplierGuard(ShopPlugin plugin, DynamicPricingService pricing) {
        System.out.println("7. 測試 min-multiplier > max-multiplier 自動對調防呆...");
        var cfg = plugin.getConfig();
        double origMin = cfg.getDouble("dynamic-pricing.min-multiplier");
        double origMax = cfg.getDouble("dynamic-pricing.max-multiplier");
        try {
            cfg.set("dynamic-pricing.min-multiplier", 3.0);
            cfg.set("dynamic-pricing.max-multiplier", 0.5);
            // 透過反射避開 Bukkit getLogger() 在 mock 環境回傳 null
            Field warnedField = DynamicPricingService.class.getDeclaredField("warnedInvalidMultRange");
            warnedField.setAccessible(true);
            warnedField.setBoolean(pricing, true);

            PriceQuote q = pricing.quote("test_swap_guard", 100.0, 5);
            if (Math.abs(q.multiplier() - 1.0) > 1e-6) {
                throw new AssertionError("對調後 [0.5, 3.0] 正常價格倍率應為 1.0x，實際：" + q);
            }
            System.out.printf("   OK: 誤設 [3.0, 0.5] 已安全對調，未鎖死物價 (multiplier=%.2fx)%n", q.multiplier());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        } finally {
            cfg.set("dynamic-pricing.min-multiplier", origMin);
            cfg.set("dynamic-pricing.max-multiplier", origMax);
        }
    }

    private static void testResetItemMarket(DynamicPricingService pricing) {
        System.out.println("8. 測試 resetItemMarket 重置單項動態倍率...");
        String key = "test_reset";
        pricing.recordBatchBuy(key, 5, 10);
        if (Math.abs(pricing.quote(key, 100.0, 5).multiplier() - 1.2) > 1e-6) {
            throw new AssertionError("買 10 次後倍率應為 1.2x");
        }
        boolean removed = pricing.resetItemMarket(key);
        if (!removed) {
            throw new AssertionError("resetItemMarket 應回傳 true");
        }
        if (Math.abs(pricing.quote(key, 100.0, 5).multiplier() - 1.0) > 1e-6) {
            throw new AssertionError("重置後倍率應回到 1.0x");
        }
        System.out.println("   OK: 已清除殘留動態倍率並回到 1.00x");
    }

    private static void testPriceBreakdownAndBounds(ShopPlugin plugin, DynamicPricingService pricing) {
        System.out.println("9. 測試價格上下限夾限與 PriceBreakdownFormatter 輸出...");
        plugin.getConfig().set("shop.pricing.max-price", 150.0);
        try {
            String key = "test_breakdown";
            pricing.recordBatchBuy(key, 5, 30); // +60% → 160 被上限 150 夾住
            PriceQuote q = pricing.quote(key, 100.0, 5);
            if (Math.abs(q.fixedPrice() - 100.0) > 1e-6 || Math.abs(q.price() - 150.0) > 1e-6) {
                throw new AssertionError("定價應為 100、實際價應被夾在 150，實際：" + q);
            }
            var lines = PriceBreakdownFormatter.formatLines(null, null, q, v -> String.format("$%.1f", v), false);
            if (lines.size() != 3 || !lines.get(0).contains("定價：$100.0") || !lines.get(1).contains("動態")
                    || !lines.get(1).contains("達金額上限") || !lines.get(2).contains("實際價：$150.0")) {
                throw new AssertionError("價格明細格式不符預期：" + lines);
            }
            System.out.println("   OK: " + String.join(" / ", lines));
        } finally {
            plugin.getConfig().set("shop.pricing.max-price", 100000.0);
        }
    }

    private static ShopPlugin createMockPlugin() throws Exception {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Unsafe unsafe = (Unsafe) unsafeField.get(null);

        ShopPlugin plugin = (ShopPlugin) unsafe.allocateInstance(ShopPlugin.class);

        YamlConfiguration config = new YamlConfiguration();
        config.set("dynamic-pricing.enabled", true);
        config.set("dynamic-pricing.per-buy-increase", 2.0);
        config.set("dynamic-pricing.per-sell-decrease", 2.0);
        config.set("dynamic-pricing.per-stock-shortage-increase", 3.0);
        config.set("dynamic-pricing.reference-stock", 5);
        config.set("dynamic-pricing.min-multiplier", 0.2);
        config.set("dynamic-pricing.max-multiplier", 5.0);
        config.set("shop.pricing.min-price", 0.01);
        config.set("shop.pricing.max-price", 100000.0);
        config.set("shop.pricing.round-to", 0.01);

        Class<?> current = ShopPlugin.class;
        Field configField = null;
        while (current != null) {
            try {
                configField = current.getDeclaredField("newConfig");
                break;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        if (configField != null) {
            configField.setAccessible(true);
            configField.set(plugin, config);
        }

        return plugin;
    }

    private static void testMarketStorageReversionTimestampRoundTrip() throws Exception {
        System.out.println("10. 測試 MarketStorage 序列化／反序列化 last-reversion-at...");
        java.io.File tempDir = java.nio.file.Files.createTempDirectory("ashop_market_test").toFile();
        try {
            ShopPlugin plugin = createMockPluginWithIO(tempDir);
            var data = new java.util.HashMap<String, MarketData>();
            data.put("minecraft:diamond", new MarketData(12.5, 2.0, 15, 2));
            long expectedTs = 1766491200000L;

            MarketStorage.saveSnapshot(plugin, data, expectedTs);
            var loaded = MarketStorage.loadSnapshot(plugin);

            if (loaded.lastReversionAt() != expectedTs) {
                throw new AssertionError("lastReversionAt 反序列化不一致：預期 " + expectedTs + "，實際 " + loaded.lastReversionAt());
            }
            var item = loaded.items().get("minecraft:diamond");
            if (item == null || Math.abs(item.getTotalBuys() - 12.5) > 1e-6 || Math.abs(item.getTotalSells() - 2.0) > 1e-6) {
                throw new AssertionError("商品市場資料反序列化不一致：" + item);
            }
            System.out.println("   OK: meta.last-reversion-at 與商品資料完整保存並還原");
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testAutoReversionDueCheckAndAdjustment() throws Exception {
        System.out.println("11. 測試 checkAndRunDueReversion 到期檢查、回歸調整與時間戳持久化...");
        java.io.File tempDir = java.nio.file.Files.createTempDirectory("ashop_reversion_test").toFile();
        try {
            ShopPlugin plugin = createMockPluginWithIO(tempDir);
            plugin.getConfig().set("dynamic-pricing.system-shop", true);
            plugin.getConfig().set("dynamic-pricing.auto-reversion.enabled", true);
            plugin.getConfig().set("dynamic-pricing.auto-reversion.interval-minutes", 60);
            plugin.getConfig().set("dynamic-pricing.auto-reversion.increase-rate-percent", 1.0);
            plugin.getConfig().set("dynamic-pricing.auto-reversion.decrease-rate-percent", 1.0);

            DynamicPricingService pricing = new DynamicPricingService(plugin, null);
            String key = "test_revert_item";
            pricing.recordBatchBuy(key, 5, 10); // +20% (1.20x)

            long baseNow = 1766500000000L;
            pricing.setLastReversionAt(baseNow - 10 * 60_000L); // 僅過 10 分鐘
            int notDue = pricing.checkAndRunDueReversion(baseNow);
            if (notDue != 0) {
                throw new AssertionError("未滿週期不應執行回歸，實際調整數：" + notDue);
            }
            if (Math.abs(pricing.quote(key, 100.0, 5).multiplier() - 1.20) > 1e-6) {
                throw new AssertionError("未滿週期時倍率應維持 1.20x");
            }

            long dueNow = baseNow + 60 * 60_000L; // 已超過 60 分鐘
            int adjusted = pricing.checkAndRunDueReversion(dueNow);
            if (adjusted != 1) {
                throw new AssertionError("到期後應調整 1 項商品，實際：" + adjusted);
            }
            double afterMult = pricing.quote(key, 100.0, 5).multiplier();
            if (Math.abs(afterMult - 1.19) > 1e-6) {
                throw new AssertionError("跌幅 1% 後倍率應為 1.19x，實際：" + afterMult);
            }

            var persisted = MarketStorage.loadSnapshot(plugin);
            if (persisted.lastReversionAt() != dueNow) {
                throw new AssertionError("到期執行後 lastReversionAt 應寫入磁碟為 " + dueNow + "，實際：" + persisted.lastReversionAt());
            }
            System.out.printf("   OK: 未到期略過，到期後 1.20x→%.2fx 並已寫入 last-reversion-at%n", afterMult);
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static ShopPlugin createMockPluginWithIO(java.io.File dataFolder) throws Exception {
        ShopPlugin plugin = createMockPlugin();
        setFieldOnHierarchy(plugin, "dataFolder", dataFolder);
        setFieldOnHierarchy(plugin, "logger", java.util.logging.Logger.getLogger("ashop-test"));
        return plugin;
    }

    private static void setFieldOnHierarchy(Object target, String name, Object value) throws Exception {
        Class<?> current = target.getClass();
        while (current != null) {
            try {
                Field f = current.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static void deleteRecursively(java.io.File file) {
        if (file == null || !file.exists()) return;
        java.io.File[] children = file.listFiles();
        if (children != null) {
            for (java.io.File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}
