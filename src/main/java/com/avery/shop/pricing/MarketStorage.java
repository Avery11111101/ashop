package com.avery.shop.pricing;

import com.avery.shop.ShopPlugin;
import com.avery.shop.util.AtomicFileUtil;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * 市場統計持久化
 * <p>
 * buys / sells：有效計價次數；total-buys / total-sells：含漲停／跌停期間的全部交易；
 * meta.last-reversion-at：上次執行物價自動回歸的時間戳（epoch 毫秒）
 */
public final class MarketStorage {

    public record MarketSnapshot(Map<String, MarketData> items, long lastReversionAt) {}

    private MarketStorage() {}

    public static Map<String, MarketData> load(ShopPlugin plugin) {
        return loadSnapshot(plugin).items();
    }

    public static MarketSnapshot loadSnapshot(ShopPlugin plugin) {
        var file = getFile(plugin);
        var result = new HashMap<String, MarketData>();
        if (!file.exists()) return new MarketSnapshot(result, 0L);

        var yaml = YamlConfiguration.loadConfiguration(file);
        long lastReversionAt = Math.max(0L, yaml.getLong("meta.last-reversion-at", 0L));
        var section = yaml.getConfigurationSection("items");
        if (section == null) return new MarketSnapshot(result, lastReversionAt);

        for (var key : section.getKeys(false)) {
            var buys = section.getDouble(key + ".buys", 0.0);
            var sells = section.getDouble(key + ".sells", 0.0);
            var allBuys = section.getInt(key + ".total-buys", (int) Math.round(buys));
            var allSells = section.getInt(key + ".total-sells", (int) Math.round(sells));
            result.put(key, new MarketData(buys, sells, allBuys, allSells));
        }
        return new MarketSnapshot(result, lastReversionAt);
    }

    public static void save(ShopPlugin plugin, Map<String, MarketData> market) {
        saveSnapshot(plugin, market, 0L);
    }

    public static void saveSnapshot(ShopPlugin plugin, Map<String, MarketData> market, long lastReversionAt) {
        var file = getFile(plugin);
        var yaml = new YamlConfiguration();

        if (lastReversionAt > 0L) {
            yaml.set("meta.last-reversion-at", lastReversionAt);
        }

        for (var entry : market.entrySet()) {
            var path = "items." + entry.getKey();
            var data = entry.getValue();
            yaml.set(path + ".buys", data.getTotalBuys());
            yaml.set(path + ".sells", data.getTotalSells());
            yaml.set(path + ".total-buys", data.getAllBuys());
            yaml.set(path + ".total-sells", data.getAllSells());
        }

        try {
            AtomicFileUtil.saveYaml(yaml, file);
        } catch (IOException e) {
            plugin.getLogger().severe("儲存市場資料失敗：" + e.getMessage());
        }
    }

    private static File getFile(ShopPlugin plugin) {
        var name = plugin.getConfig().getString("storage.market-file", "market-data.yml");
        return new File(plugin.getDataFolder(), name);
    }
}
