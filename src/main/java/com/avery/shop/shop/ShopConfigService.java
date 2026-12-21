package com.avery.shop.shop;

import com.avery.shop.ShopPlugin;
import com.avery.shop.catalog.CatalogEntry;
import com.avery.shop.catalog.ItemCatalog;
import com.avery.shop.catalog.ItemCategory;
import com.avery.shop.catalog.SurvivalObtainability;
import com.avery.shop.catalog.SurvivalPriceModel;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 系統商店 — 完全由 plugins/ashop/shop/ 資料夾驅動
 */
public final class ShopConfigService {

    private static final String TEMPLATE_FOLDER = "_template";

    private final ShopPlugin plugin;
    private final Map<String, ShopCategoryData> categories = new LinkedHashMap<>();
    private final Map<String, List<String>> childrenByParent = new LinkedHashMap<>();
    private final Map<String, Double> lastLoadedPrices = new java.util.HashMap<>();
    private boolean hasLoadedOnce = false;
    private final ItemPriceCalculator priceCalculator;
    private final ServerPriceExchange priceExchange;

    public ShopConfigService(ShopPlugin plugin) {
        this.plugin = plugin;
        this.priceCalculator = new ItemPriceCalculator(plugin);
        this.priceExchange = new ServerPriceExchange(plugin);
    }

    public ServerPriceExchange getPriceExchange() {
        return priceExchange;
    }

    public ItemPriceCalculator getPriceCalculator() {
        return priceCalculator;
    }

    /** 將 shop 基準價換算為伺服器實際金額（× multiply + add） */
    public double applyServerPrice(double basePrice) {
        return priceExchange.apply(basePrice);
    }

    public File getShopFolder() {
        var folderName = plugin.getConfig().getString("shop.folder", "shop");
        var folder = new File(plugin.getDataFolder(), folderName);
        if (!folder.exists()) {
            folder.mkdirs();
        }
        return folder;
    }

    public File getCategoryFile(String categoryId) {
        var dir = new File(getShopFolder(), categoryId.replace('/', File.separatorChar));
        return new File(dir, "items.yml");
    }

    public void extractTemplateIfAbsent() {
        writeShopReadmeIfAbsent();
        if (!plugin.getConfig().getBoolean("shop.extract-template", true)) {
            return;
        }

        var templateFile = getCategoryFile(TEMPLATE_FOLDER);
        if (templateFile.exists()) return;

        templateFile.getParentFile().mkdirs();
        try (InputStream stream = plugin.getResource("shop/_template/items.yml")) {
            if (stream == null) {
                plugin.getLogger().warning("找不到內建 shop 範本");
                return;
            }
            Files.copy(stream, templateFile.toPath());
            plugin.getLogger().info("已釋出 shop 範本：shop/" + TEMPLATE_FOLDER + "/items.yml");
        } catch (IOException e) {
            plugin.getLogger().warning("釋出 shop 範本失敗：" + e.getMessage());
        }
    }

    public void load(ItemCatalog catalog) {
        categories.clear();
        childrenByParent.clear();
        extractTemplateIfAbsent();

        var shopFolder = getShopFolder();
        int[] migratedCount = new int[]{0};
        migrateConfigsRecursively(shopFolder, migratedCount);
        if (migratedCount[0] > 0) {
            plugin.getLogger().info("已自動升級 " + migratedCount[0] + " 個舊版 shop 設定檔至 TradeMode 交易模式格式");
        }

        var loaded = new ArrayList<ShopCategoryData>();
        var topDirs = shopFolder.listFiles(File::isDirectory);
        if (topDirs != null) {
            for (var dir : topDirs) {
                loadCategoryFilesRecursively(shopFolder, dir, catalog, loaded);
            }
        }

        loaded.sort(Comparator
                .comparingInt((ShopCategoryData d) -> d.getDefinition().getSlot())
                .thenComparing(d -> d.getCategoryId()));

        for (var data : loaded) {
            categories.put(data.getCategoryId(), data);
        }
        buildChildrenIndex();

        if (plugin.getConfig().getBoolean("shop.pricing.backfill-missing-prices", true)) {
            backfillMissingPrices(catalog);
        }

        detectPriceChangesAndResetMarket();

        int total = categories.values().stream().mapToInt(d -> d.getEnabledEntries().size()).sum();
        int roots = getRootCategories().size();
        plugin.getLogger().info("商店載入完成：" + roots + " 個頂層分類、"
                + categories.size() + " 個節點、" + total + " 項商品");
    }

    /**
     * 比對本次載入與上次的 items.yml 定價；若有變更，自動重置該物品的動態市場倍率
     */
    private void detectPriceChangesAndResetMarket() {
        var currentPrices = new java.util.HashMap<String, Double>();
        for (var data : categories.values()) {
            for (var setting : data.getItems().values()) {
                var key = setting.getCatalogKey();
                if (key != null && !key.isBlank()) {
                    currentPrices.put(key, setting.getPrice());
                }
            }
        }

        if (hasLoadedOnce && plugin.getPricingService() != null) {
            int resetCount = 0;
            for (var entry : currentPrices.entrySet()) {
                var prev = lastLoadedPrices.get(entry.getKey());
                if (prev != null && Math.abs(prev - entry.getValue()) > 0.0001) {
                    if (plugin.getPricingService().resetItemMarket(entry.getKey())) {
                        resetCount++;
                    }
                }
            }
            if (resetCount > 0) {
                plugin.getPricingService().save();
                plugin.getLogger().info("偵測到商品定價變更，已自動重置 " + resetCount + " 項商品的動態倍率");
            }
        }

        lastLoadedPrices.clear();
        lastLoadedPrices.putAll(currentPrices);
        hasLoadedOnce = true;
    }

    /** shop/ 尚無有效分類或商品時，是否應自動建立預設全物品商店 */
    public boolean shouldAutoSeedDefaults() {
        if (!plugin.getConfig().getBoolean("shop.auto-seed-on-first-run", true)) {
            return false;
        }
        if (getRootCategories().isEmpty()) {
            return true;
        }
        return categories.values().stream().mapToInt(d -> d.getEnabledEntries().size()).sum() == 0;
    }

    /** 首次啟動自動建立預設商店（等同 /shop reset，但不刪除既有自訂分類以外的內容） */
    public ShopRestoreResult seedDefaultsIfEmpty(ItemCatalog catalog) {
        if (!shouldAutoSeedDefaults()) {
            return null;
        }
        plugin.getLogger().info("偵測到 shop/ 尚無商品分類，正在自動建立預設全物品商店…");
        return restoreDefaults(catalog);
    }

    private void loadCategoryFilesRecursively(File shopRoot, File dir, ItemCatalog catalog,
                                              List<ShopCategoryData> loaded) {
        if (dir.getName().startsWith(".") || dir.getName().equalsIgnoreCase(TEMPLATE_FOLDER)) {
            return;
        }

        var itemsFile = new File(dir, "items.yml");
        String categoryId = shopRoot.toPath().relativize(dir.toPath())
                .toString().replace('\\', '/');
        if (categoryId.isEmpty()) {
            categoryId = dir.getName();
        }

        if (itemsFile.exists() && !categoryId.equals(TEMPLATE_FOLDER)) {
            try {
                loaded.add(parseCategoryFile(categoryId, parentCategoryId(categoryId), itemsFile, catalog));
            } catch (Exception e) {
                plugin.getLogger().warning("載入分類 " + categoryId + " 失敗：" + e.getMessage());
            }
        }

        var children = dir.listFiles(File::isDirectory);
        if (children == null) return;
        for (var child : children) {
            if (child.getName().startsWith(".") || child.getName().equalsIgnoreCase(TEMPLATE_FOLDER)) {
                continue;
            }
            loadCategoryFilesRecursively(shopRoot, child, catalog, loaded);
        }
    }

    private void migrateConfigsRecursively(File dir, int[] counter) {
        var itemsFile = new File(dir, "items.yml");
        if (itemsFile.exists() && !dir.getName().equalsIgnoreCase(TEMPLATE_FOLDER)) {
            try {
                var yaml = YamlConfiguration.loadConfiguration(itemsFile);
                boolean fileChanged = false;

                if (!yaml.contains("trade-mode")) {
                    boolean allowBuy = yaml.getBoolean("allow-buy", true);
                    yaml.set("trade-mode", allowBuy ? TradeMode.BOTH.name() : TradeMode.SELL_ONLY.name());
                    fileChanged = true;
                }

                var currentDisplayName = yaml.getString("display-name");
                if (currentDisplayName == null || currentDisplayName.isBlank() || !containsChinese(currentDisplayName)) {
                    var shopFolder = getShopFolder();
                    String categoryId = shopFolder.toPath().relativize(dir.toPath()).toString().replace('\\', '/');
                    if (categoryId.isEmpty()) categoryId = dir.getName();
                    var translated = plugin.getLocaleService().getCategoryName((Player) null, categoryId);
                    if (!translated.equalsIgnoreCase(categoryId) && containsChinese(translated)) {
                        yaml.set("display-name", translated);
                        fileChanged = true;
                    }
                }

                var section = yaml.getConfigurationSection("items");
                if (section != null) {
                    for (var yamlKey : section.getKeys(false)) {
                        var itemSection = section.getConfigurationSection(yamlKey);
                        if (itemSection != null && !itemSection.contains("trade-mode")) {
                            itemSection.set("trade-mode", TradeMode.BOTH.name());
                            fileChanged = true;
                        }
                    }
                }

                if (fileChanged) {
                    saveYaml(itemsFile, yaml);
                    counter[0]++;
                }
            } catch (Exception e) {
                plugin.getLogger().warning("自動升級商店設定檔 " + itemsFile.getName() + " 失敗：" + e.getMessage());
            }
        }

        var children = dir.listFiles(File::isDirectory);
        if (children == null) return;
        for (var child : children) {
            if (child.getName().startsWith(".") || child.getName().equalsIgnoreCase(TEMPLATE_FOLDER)) {
                continue;
            }
            migrateConfigsRecursively(child, counter);
        }
    }

    private static String parentCategoryId(String categoryId) {
        var idx = categoryId.lastIndexOf('/');
        return idx < 0 ? null : categoryId.substring(0, idx);
    }

    private void buildChildrenIndex() {
        childrenByParent.clear();
        for (var data : categories.values()) {
            var parent = data.getDefinition().getParentId();
            if (parent != null) {
                childrenByParent.computeIfAbsent(parent, k -> new ArrayList<>())
                        .add(data.getCategoryId());
            }
        }
        for (var entry : childrenByParent.entrySet()) {
            entry.getValue().sort(Comparator
                    .<String>comparingInt(id -> categories.get(id).getDefinition().getSlot())
                    .thenComparing(id -> id));
        }
    }

    public List<ShopCategoryDefinition> getCategories() {
        return getRootCategories();
    }

    public List<ShopCategoryDefinition> getRootCategories() {
        return categories.values().stream()
                .map(ShopCategoryData::getDefinition)
                .filter(ShopCategoryDefinition::isRoot)
                .sorted(Comparator.comparingInt(ShopCategoryDefinition::getSlot)
                        .thenComparing(ShopCategoryDefinition::getId))
                .toList();
    }

    public List<ShopCategoryDefinition> getChildCategories(String parentId) {
        var childIds = childrenByParent.getOrDefault(parentId, List.of());
        return childIds.stream()
                .map(categories::get)
                .filter(data -> data != null && data.getDefinition().isEnabled())
                .map(ShopCategoryData::getDefinition)
                .toList();
    }

    public boolean hasChildCategories(String categoryId) {
        return !getChildCategories(categoryId).isEmpty();
    }

    public String getParentCategoryId(String categoryId) {
        var data = categories.get(categoryId);
        return data != null ? data.getDefinition().getParentId() : null;
    }

    public Optional<ShopCategoryData> getCategory(String categoryId) {
        return Optional.ofNullable(categories.get(categoryId));
    }

    public boolean isCategoryVisible(String categoryId) {
        var data = categories.get(categoryId);
        return data != null && data.getDefinition().isEnabled();
    }

    /** 此分類自身 trade-mode 設定（不含父分類） */
    public TradeMode getCategoryTradeModeLocal(String categoryId) {
        var data = categories.get(categoryId);
        return data != null ? data.getDefinition().getTradeMode() : TradeMode.DISABLED;
    }

    /**
     * 取得分類有效交易模式（允許子分類單獨設定覆寫生效）
     */
    public TradeMode getCategoryTradeMode(String categoryId) {
        var data = categories.get(categoryId);
        if (data == null || !data.getDefinition().isEnabled()) {
            return TradeMode.DISABLED;
        }
        return data.getDefinition().getTradeMode();
    }

    /**
     * 取得單一商品有效交易模式（允許單一商品單獨設定覆寫生效）
     */
    public TradeMode getItemTradeMode(String catalogKey) {
        var setting = findItemSetting(catalogKey);
        if (setting.isEmpty() || !setting.get().isEnabled()) {
            return TradeMode.DISABLED;
        }
        var categoryId = findCategoryIdForKey(catalogKey);
        if (categoryId == null || !isCategoryVisible(categoryId)) {
            return TradeMode.DISABLED;
        }
        var catMode = getCategoryTradeMode(categoryId);
        var itemMode = setting.get().getTradeMode();

        // 若商品設定為 BOTH (預設/未獨立特別指定)，完全繼承所屬分類有效模式
        if (itemMode == TradeMode.BOTH) {
            return catMode;
        }
        return itemMode;
    }

    /** 檢查分類下是否有子分類或商品設定了與本分類不同的顯式 TradeMode 覆寫 */
    public boolean hasDifferingChildTradeModes(String categoryId) {
        var data = categories.get(categoryId);
        if (data == null) return false;
        var targetMode = data.getDefinition().getTradeMode();

        for (var itemSetting : data.getItems().values()) {
            var mode = itemSetting.getTradeMode();
            if (mode != TradeMode.BOTH && mode != targetMode) {
                return true;
            }
        }

        return hasDifferingChildTradeModesRecursive(categoryId, targetMode);
    }

    private boolean hasDifferingChildTradeModesRecursive(String categoryId, TradeMode targetMode) {
        var childIds = childrenByParent.getOrDefault(categoryId, List.of());
        for (var childId : childIds) {
            var childData = categories.get(childId);
            if (childData == null) continue;
            var childMode = childData.getDefinition().getTradeMode();
            if (childMode != TradeMode.BOTH && childMode != targetMode) {
                return true;
            }
            for (var itemSetting : childData.getItems().values()) {
                var mode = itemSetting.getTradeMode();
                if (mode != TradeMode.BOTH && mode != targetMode) {
                    return true;
                }
            }
            if (hasDifferingChildTradeModesRecursive(childId, targetMode)) {
                return true;
            }
        }
        return false;
    }

    /** 此分類自身 allow-buy 設定（不含父分類） */
    public boolean isCategoryAllowBuyLocal(String categoryId) {
        return getCategoryTradeModeLocal(categoryId).allowsBuy();
    }

    /**
     * 分類是否允許玩家購買（含父分類繼承：任一上層關閉則整棵子樹不可購買）
     */
    public boolean isCategoryAllowBuy(String categoryId) {
        return getCategoryTradeMode(categoryId).allowsBuy();
    }

    /** 父分類關閉購買時，回傳阻擋繼承的最近上層分類 id */
    public Optional<String> findBuyBlockedByAncestor(String categoryId) {
        var data = categories.get(categoryId);
        if (data == null) return Optional.empty();
        if (!data.getDefinition().getTradeMode().allowsBuy()) {
            return Optional.of(categoryId);
        }
        var parent = data.getDefinition().getParentId();
        if (parent != null) {
            return findBuyBlockedByAncestor(parent);
        }
        return Optional.empty();
    }

    public String getCategoryDisplayName(Player player, String categoryId) {
        var data = categories.get(categoryId);
        var translated = plugin.getLocaleService().getCategoryName(player, categoryId);

        if (data != null) {
            var yamlName = data.getDefinition().getDisplayName();
            if (yamlName != null && !yamlName.isBlank() && containsChinese(yamlName) && !yamlName.equalsIgnoreCase(categoryId)) {
                return yamlName;
            }
        }

        if (!translated.equalsIgnoreCase(categoryId)) {
            return translated;
        }

        return data != null && data.getDefinition().getDisplayName() != null ? data.getDefinition().getDisplayName() : categoryId;
    }

    private static boolean containsChinese(String str) {
        if (str == null) return false;
        for (char c : str.toCharArray()) {
            var block = Character.UnicodeBlock.of(c);
            if (block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                    || block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
                    || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A) {
                return true;
            }
        }
        return false;
    }

    public List<CatalogEntry> getEnabledEntries(String categoryId) {
        var data = categories.get(categoryId);
        if (data == null || !isCategoryVisible(categoryId)) {
            return List.of();
        }
        return data.getEnabledEntries();
    }

    /** 取得全商店所有已啟用分類的全部商品（依 catalog key 去重） */
    public List<CatalogEntry> getAllEnabledEntries() {
        var list = new ArrayList<CatalogEntry>();
        var seenKeys = new java.util.HashSet<String>();
        for (var data : categories.values()) {
            if (!data.getDefinition().isEnabled()) continue;
            for (var entry : data.getEnabledEntries()) {
                if (seenKeys.add(entry.getKey())) {
                    list.add(entry);
                }
            }
        }
        return list;
    }

    public int getEnabledCount(String categoryId) {
        return countEnabledRecursive(categoryId);
    }

    private int countEnabledRecursive(String categoryId) {
        var data = categories.get(categoryId);
        if (data == null || !isCategoryVisible(categoryId)) {
            return 0;
        }
        int count = data.getEnabledEntries().size();
        for (var childId : childrenByParent.getOrDefault(categoryId, List.of())) {
            count += countEnabledRecursive(childId);
        }
        return count;
    }

    public Optional<ShopItemSetting> findItemSetting(String catalogKey) {
        for (var data : categories.values()) {
            var setting = data.getItemSetting(catalogKey);
            if (setting.isPresent()) return setting;
        }
        return Optional.empty();
    }

    public double getBasePrice(String catalogKey, String categoryId) {
        var data = categories.get(categoryId);
        if (data != null) {
            return data.resolveBasePrice(catalogKey);
        }
        return findItemSetting(catalogKey).map(ShopItemSetting::getPrice).orElse(globalDefaultPrice());
    }

    public double getBasePriceForEntry(CatalogEntry entry) {
        return findItemSetting(entry.getKey())
                .map(ShopItemSetting::getPrice)
                .orElseGet(() -> priceCalculator.calculate(entry));
    }

    public double resolveBasePrice(ItemCatalog catalog, String catalogKey, double globalDefault) {
        var setting = findItemSetting(catalogKey);
        if (setting.isPresent()) {
            return setting.get().getPrice();
        }
        var entry = catalog.getByKey(catalogKey);
        if (entry != null) {
            return priceCalculator.calculate(entry);
        }
        return globalDefault;
    }

    public List<CatalogEntry> search(Player player, String query, ItemCatalog catalog) {
        if (query == null || query.isBlank()) return List.of();

        var catalogResults = catalog.search(player, query);
        var enabledKeys = new java.util.HashSet<String>();
        for (var data : categories.values()) {
            if (!data.getDefinition().isEnabled()) continue;
            for (var entry : data.getEnabledEntries()) {
                enabledKeys.add(entry.getKey());
            }
        }

        var results = new ArrayList<CatalogEntry>();
        for (var entry : catalogResults) {
            if (enabledKeys.contains(entry.getKey())) {
                results.add(entry);
            }
        }
        return results;
    }

    public boolean isItemInShop(CatalogEntry entry) {
        if (entry == null) return false;
        return findItemSetting(entry.getKey())
                .map(s -> s.isEnabled() && isCategoryContaining(entry.getKey()))
                .orElse(false);
    }

    private boolean isCategoryContaining(String catalogKey) {
        for (var data : categories.values()) {
            if (!data.getDefinition().isEnabled()) continue;
            if (data.getItemSetting(catalogKey).filter(ShopItemSetting::isEnabled).isPresent()) {
                return true;
            }
        }
        return false;
    }

    private ShopCategoryData parseCategoryFile(String categoryId, String parentId, File file,
                                             ItemCatalog catalog) {
        var yaml = YamlConfiguration.loadConfiguration(file);
        var yamlCategoryId = yaml.getString("category", categoryId);
        var displayName = yaml.getString("display-name", "");
        var icon = parseIcon(yaml.getString("icon",
                ShopLayoutResolver.iconFor(categoryId).name()));
        var enabled = yaml.getBoolean("enabled", true);
        var tradeMode = TradeMode.parse(yaml.getString("trade-mode"),
                yaml.getBoolean("allow-buy", true) ? TradeMode.BOTH : TradeMode.SELL_ONLY);
        var defaultSlot = defaultSlotFor(categoryId);
        var slot = yaml.getInt("slot", defaultSlot);
        var defaultPrice = yaml.getDouble("default-price", globalDefaultPrice());

        var definition = new ShopCategoryDefinition(yamlCategoryId, parentId, displayName, icon, enabled, tradeMode, slot);
        var data = new ShopCategoryData(definition, defaultPrice);

        var section = yaml.getConfigurationSection("items");
        if (section != null) {
            for (var yamlKey : section.getKeys(false)) {
                var itemSection = section.getConfigurationSection(yamlKey);
                if (itemSection == null) continue;

                var materialId = itemSection.getString("material", yamlKey);
                var catalogKey = itemSection.getString("catalog-key", "");
                var itemData = itemSection.getString("item-data", null);
                var itemEnabled = itemSection.getBoolean("enabled", true);
                var price = resolveItemPrice(itemSection, catalogKey, materialId, catalog, defaultPrice);
                Double sellRatio = itemSection.contains("sell-ratio")
                        ? itemSection.getDouble("sell-ratio") : null;
                var itemTradeMode = TradeMode.parse(itemSection.getString("trade-mode"), TradeMode.BOTH);

                CatalogEntry customEntry = null;
                if (itemData != null && !itemData.isBlank()) {
                    var customStack = com.avery.shop.catalog.ItemStackUtil.deserialize(itemData);
                    if (customStack != null) {
                        var customKey = com.avery.shop.catalog.ItemMatcher.fingerprint(customStack);
                        var meta = customStack.getItemMeta();
                        String tag = null;
                        if (meta != null && meta.hasDisplayName()) {
                            tag = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(meta.displayName());
                        }
                        var cat = ItemCategory.fromId(definition.getId().split("/")[0]);
                        if (cat == null) cat = ItemCategory.MISC;
                        customEntry = new CatalogEntry(customKey, customStack, cat, customStack.getType().name().toLowerCase(Locale.ROOT), tag);
                        catalog.registerCustomEntry(customEntry);
                    }
                }

                var resolved = customEntry != null ? Optional.of(customEntry) : ShopItemResolver.resolve(catalogKey, materialId, catalog);
                var resolvedKey = resolved.map(CatalogEntry::getKey).orElse(
                        catalogKey != null && !catalogKey.isBlank() ? catalogKey : yamlKey);

                data.putItem(new ShopItemSetting(resolvedKey, materialId, itemEnabled, price, sellRatio, itemTradeMode));
            }
        }

        data.rebuildEnabledEntries(catalog);
        return data;
    }

    public boolean addCustomItem(String categoryId, org.bukkit.inventory.ItemStack stack,
                                 double price, TradeMode tradeMode, ItemCatalog catalog) {
        if (stack == null || stack.getType().isAir()) return false;
        var itemToSave = stack.clone();
        itemToSave.setAmount(1);

        var file = getCategoryFile(categoryId);
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            var newYaml = new YamlConfiguration();
            newYaml.set("category", categoryId);
            newYaml.set("display-name", categoryId);
            newYaml.set("icon", itemToSave.getType().name());
            newYaml.set("enabled", true);
            newYaml.set("trade-mode", TradeMode.BOTH.name());
            newYaml.set("allow-buy", true);
            newYaml.set("slot", defaultSlotFor(categoryId));
            newYaml.set("default-price", globalDefaultPrice());
            saveYaml(file, newYaml);
        }

        var yaml = YamlConfiguration.loadConfiguration(file);
        var baseKey = itemToSave.getType().name().toLowerCase(Locale.ROOT);
        var usedKeys = new java.util.HashSet<String>();
        var section = yaml.getConfigurationSection("items");
        if (section != null) {
            usedKeys.addAll(section.getKeys(false));
        }

        String itemKey = baseKey;
        int index = 1;
        while (usedKeys.contains(itemKey)) {
            itemKey = baseKey + "_" + (index++);
        }

        var path = "items." + itemKey;
        var itemData = com.avery.shop.catalog.ItemStackUtil.serialize(itemToSave);
        var fingerprint = com.avery.shop.catalog.ItemMatcher.fingerprint(itemToSave);

        yaml.set(path + ".material", itemToSave.getType().name());
        yaml.set(path + ".catalog-key", fingerprint);
        yaml.set(path + ".item-data", itemData);
        yaml.set(path + ".price", price);
        yaml.set(path + ".trade-mode", tradeMode.name());
        yaml.set(path + ".enabled", true);

        saveYaml(file, yaml);
        load(catalog);
        return true;
    }

    public boolean createCategory(String categoryId, String displayName, Material icon, ItemCatalog catalog) {
        if (categoryId == null || categoryId.isBlank()) return false;
        var cleanId = categoryId.trim().replace('\\', '/').replaceAll("/+", "/");
        if (cleanId.startsWith("/")) cleanId = cleanId.substring(1);
        if (cleanId.endsWith("/")) cleanId = cleanId.substring(0, cleanId.length() - 1);
        if (cleanId.isBlank()) return false;

        var file = getCategoryFile(cleanId);
        if (file.exists()) {
            return false;
        }

        var dir = file.getParentFile();
        if (!dir.exists()) {
            dir.mkdirs();
        }

        var yaml = new YamlConfiguration();
        yaml.set("category", cleanId);
        yaml.set("display-name", (displayName != null && !displayName.isBlank()) ? displayName.trim() : cleanId);
        yaml.set("icon", (icon != null && !icon.isAir()) ? icon.name() : Material.CHEST.name());
        yaml.set("enabled", true);
        yaml.set("trade-mode", TradeMode.BOTH.name());
        yaml.set("allow-buy", true);
        yaml.set("slot", defaultSlotFor(cleanId));
        yaml.set("default-price", globalDefaultPrice());
        yaml.createSection("items");

        saveYaml(file, yaml);
        load(catalog);
        return true;
    }

    private double resolveItemPrice(org.bukkit.configuration.ConfigurationSection section,
                                    String catalogKey, String materialId,
                                    ItemCatalog catalog, double fallback) {
        if (section.contains("price")) {
            return section.getDouble("price");
        }
        var entry = ShopItemResolver.resolve(catalogKey, materialId, catalog).orElse(null);
        if (entry != null) {
            return priceCalculator.calculate(entry);
        }
        return fallback;
    }

    private static String relativePath(String categoryId) {
        var idx = categoryId.indexOf('/');
        return idx < 0 ? categoryId : categoryId.substring(idx + 1);
    }

    private static int defaultSlotFor(String categoryId) {
        return ShopLayoutResolver.slotOrder(categoryId);
    }

    private void backfillMissingPrices(ItemCatalog catalog) {
        int updated = 0;
        for (var categoryId : categories.keySet()) {
            var file = getCategoryFile(categoryId);
            if (!file.exists()) continue;

            var yaml = YamlConfiguration.loadConfiguration(file);
            var section = yaml.getConfigurationSection("items");
            if (section == null) continue;

            boolean changed = false;
            for (var yamlKey : section.getKeys(false)) {
                var itemSection = section.getConfigurationSection(yamlKey);
                if (itemSection == null || itemSection.contains("price")) continue;

                var materialId = itemSection.getString("material", yamlKey);
                var catalogKey = itemSection.getString("catalog-key", "");
                var entry = ShopItemResolver.resolve(catalogKey, materialId, catalog).orElse(null);
                if (entry == null) continue;

                yaml.set("items." + yamlKey + ".price", priceCalculator.calculate(entry));
                changed = true;
                updated++;
            }

            if (changed) {
                saveYaml(file, yaml);
            }
        }

        if (updated > 0) {
            plugin.getLogger().info("已補上 " + updated + " 項缺漏 price 至 shop 設定檔");
        }
    }

    private Material parseIcon(String name) {
        var material = ShopItemResolver.parseMaterial(name);
        return material != null ? material : Material.CHEST;
    }

    private double globalDefaultPrice() {
        return plugin.getConfig().getDouble("dynamic-pricing.base-price",
                plugin.getConfig().getDouble("default-prices.base-price", 10.0));
    }

    private void saveYaml(File file, YamlConfiguration yaml) {
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("儲存商店設定失敗 " + file.getName() + "：" + e.getMessage());
        }
    }

    private void writeShopReadmeIfAbsent() {
        var readme = new File(getShopFolder(), "README.txt");
        if (readme.exists()) return;

        try {
            Files.writeString(readme.toPath(), """
                    ashop 系統商店 — 完全由資料夾設定
                    ==================================

                    結構：
                      shop/
                        <分類名稱>/items.yml
                        <分類名稱>/<子分類>/items.yml   （支援多層子分類）
                        _template/items.yml   （範例，不會顯示在 GUI）

                    巢狀子分類：
                      有子資料夾時，父分類 items.yml 可只設定 display-name / icon，
                      實際商品放在子資料夾的 items.yml。
                      例：shop/blocks/building/wood/items.yml

                    新增分類：
                      1. 建立 shop/我的分類/items.yml
                      2. 參考 _template/items.yml 格式填寫
                      3. 執行 /shop reload

                    items.yml 格式：
                      category: my_category      # 可選，預設為資料夾名稱
                      display-name: 我的分類     # GUI 顯示名稱
                      icon: DIAMOND              # GUI 圖示（Material 名稱）
                      enabled: true              # 是否顯示此分類
                      allow-buy: true            # 是否允許玩家購買（false 時子分類一併禁止）
                      slot: 0                    # 排序（數字越小越前面）
                      default-price: 10.0        # 未指定 price 時的預設值

                      items:
                        stone:
                          material: STONE        # 或 minecraft:stone
                          price: 2.5
                          enabled: true
                        custom_potion:
                          material: POTION
                          catalog-key: "..."     # NBT 變體用（可選）
                          price: 20.0

                    修改後執行 /shop reload 或重啟伺服器。
                    """, StandardCharsets.UTF_8);
        } catch (IOException e) {
            plugin.getLogger().warning("無法寫入 shop/README.txt：" + e.getMessage());
        }
    }

    public boolean isItemSellable(CatalogEntry entry) {
        if (entry == null || !isItemInShop(entry)) return false;
        return getItemTradeMode(entry.getKey()).allowsSell();
    }

    public boolean isItemPurchasable(CatalogEntry entry) {
        if (entry == null || !isItemInShop(entry)) return false;
        return getItemTradeMode(entry.getKey()).allowsBuy();
    }

    /**
     * 解析玩家手持物品是否在 shop 設定中（含耐久/normalized 比對）
     */
    public Optional<ResolvedShopItem> resolvePlayerItem(org.bukkit.inventory.ItemStack stack,
                                                          ItemCatalog catalog) {
        if (stack == null || stack.getType().isAir()) {
            return Optional.empty();
        }

        var entry = catalog.findMatching(stack);
        if (entry != null) {
            var resolved = resolveByCatalogKey(entry);
            if (resolved.isPresent()) return resolved;
        }

        var fingerprint = com.avery.shop.catalog.ItemMatcher.fingerprint(
                normalizeForLookup(stack));
        var byFingerprint = resolveByCatalogKey(catalog.getByKey(fingerprint));
        if (byFingerprint.isPresent()) return byFingerprint;

        for (var data : categories.values()) {
            if (!data.getDefinition().isEnabled()) continue;
            for (var shopEntry : data.getEnabledEntries()) {
                if (!com.avery.shop.catalog.ItemMatcher.matchesForTrade(stack, shopEntry.getTemplate())) {
                    continue;
                }
                var setting = data.getItemSetting(shopEntry.getKey());
                if (setting.isPresent() && setting.get().isEnabled()) {
                    return Optional.of(new ResolvedShopItem(shopEntry, setting.get(), data.getCategoryId()));
                }
            }
        }
        return Optional.empty();
    }

    private Optional<ResolvedShopItem> resolveByCatalogKey(CatalogEntry entry) {
        if (entry == null) return Optional.empty();
        var setting = findItemSetting(entry.getKey());
        if (setting.isEmpty() || !setting.get().isEnabled()) return Optional.empty();
        var categoryId = findCategoryIdForKey(entry.getKey());
        if (categoryId == null || !isCategoryVisible(categoryId)) return Optional.empty();
        return Optional.of(new ResolvedShopItem(entry, setting.get(), categoryId));
    }

    private String findCategoryIdForKey(String catalogKey) {
        for (var data : categories.values()) {
            if (data.getItemSetting(catalogKey).isPresent()) {
                return data.getCategoryId();
            }
        }
        return null;
    }

    public String findCategoryIdForCatalogKey(String catalogKey) {
        return findCategoryIdForKey(catalogKey);
    }

    private static org.bukkit.inventory.ItemStack normalizeForLookup(org.bukkit.inventory.ItemStack stack) {
        return com.avery.shop.catalog.ItemMatcher.normalizeForTrade(stack);
    }

    public double resolveSellRatio(String catalogKey, Material material) {
        var setting = findItemSetting(catalogKey);
        if (setting.isPresent() && setting.get().getSellRatio() != null) {
            return setting.get().getSellRatio();
        }
        boolean vein = priceCalculator.isVeinMiner();
        return SurvivalPriceModel.sellRatioOverride(material, vein)
                .orElse(plugin.getConfig().getDouble("system-shop.sell-ratio",
                        SurvivalPriceModel.defaultSellRatio()));
    }

    /**
     * 依生存定價模型重算 shop/ 內所有商品價格（管理員用，不刪除分類結構）
     */
    public int resyncSurvivalPrices(ItemCatalog catalog) {
        var counter = new int[]{0};
        resyncPricesInDirectory(getShopFolder(), catalog, counter);
        load(catalog);
        plugin.getLogger().info("已依工時經濟模型重算 " + counter[0] + " 項商品價格與折讓比");
        return counter[0];
    }

    private void resyncPricesInDirectory(File dir, ItemCatalog catalog, int[] counter) {
        var itemsFile = new File(dir, "items.yml");
        if (itemsFile.exists() && !dir.getName().equalsIgnoreCase(TEMPLATE_FOLDER)) {
            var yaml = YamlConfiguration.loadConfiguration(itemsFile);
            var section = yaml.getConfigurationSection("items");
            if (section != null) {
                boolean fileChanged = false;
                for (var yamlKey : section.getKeys(false)) {
                    var itemSection = section.getConfigurationSection(yamlKey);
                    if (itemSection == null) continue;

                    var materialId = itemSection.getString("material", yamlKey);
                    var catalogKey = itemSection.getString("catalog-key", "");
                    var entry = ShopItemResolver.resolve(catalogKey, materialId, catalog).orElse(null);
                    if (entry == null) continue;

                    boolean itemChanged = false;
                    var result = priceCalculator.calculateResult(entry);
                    var newPrice = result.systemSellPrice();
                    if (Math.abs(itemSection.getDouble("price") - newPrice) > 0.001) {
                        yaml.set("items." + yamlKey + ".price", newPrice);
                        itemChanged = true;
                    }
                    // 不再自動寫入個別 sell-ratio，保留手動覆寫並讓未覆寫商品跟隨模型／全域 system-shop.sell-ratio

                    if (itemChanged) {
                        counter[0]++;
                        fileChanged = true;
                    }
                }
                if (fileChanged) {
                    saveYaml(itemsFile, yaml);
                }
            }
        }

        var children = dir.listFiles(File::isDirectory);
        if (children == null) return;
        for (var child : children) {
            if (child.getName().startsWith(".") || child.getName().equalsIgnoreCase(TEMPLATE_FOLDER)) {
                continue;
            }
            resyncPricesInDirectory(child, catalog, counter);
        }
    }

    public boolean canPlayerSell(org.bukkit.inventory.ItemStack stack, ItemCatalog catalog) {
        var resolved = resolvePlayerItem(stack, catalog);
        return resolved.isPresent() && getItemTradeMode(resolved.get().setting().getCatalogKey()).allowsSell();
    }

    public boolean canPlayerBuy(org.bukkit.inventory.ItemStack stack, ItemCatalog catalog) {
        var entry = catalog.findMatching(stack);
        return entry != null && isItemPurchasable(entry);
    }

    private boolean includeInDefaultShop(CatalogEntry entry) {
        if (!plugin.getConfig().getBoolean("shop.survival-only-defaults", true)) {
            return true;
        }
        return SurvivalObtainability.isObtainableInSurvival(entry);
    }

    /**
     * 還原 shop/ 為預設 12 分類 + 生存可取得之原版物品（管理員指令用）
     */
    public ShopRestoreResult restoreDefaults(ItemCatalog catalog) {
        var shopFolder = getShopFolder();
        int removed = 0;

        var dirs = shopFolder.listFiles(File::isDirectory);
        if (dirs != null) {
            for (var dir : dirs) {
                if (dir.getName().equalsIgnoreCase(TEMPLATE_FOLDER)) continue;
                try {
                    deleteDirectory(dir);
                    removed++;
                } catch (IOException e) {
                    plugin.getLogger().warning("刪除分類資料夾失敗 " + dir.getName() + "：" + e.getMessage());
                }
            }
        }

        int itemCount = 0;
        var locale = "zh_tw";

        var byShopPath = new LinkedHashMap<String, List<CatalogEntry>>();
        for (var category : ItemCategory.values()) {
            var entries = catalog.getByCategory(category).stream()
                    .filter(this::includeInDefaultShop)
                    .toList();
            if (entries.isEmpty()) continue;

            for (var entry : entries) {
                var shopPath = ShopLayoutResolver.resolveShopPath(category, entry);
                byShopPath.computeIfAbsent(shopPath, k -> new ArrayList<>()).add(entry);
            }
            itemCount += entries.size();
        }

        int categoryCount = writeDefaultShopTree(byShopPath, locale);

        extractTemplateIfAbsent();
        load(catalog);

        plugin.getLogger().info("shop 已還原預設：" + categoryCount + " 個分類節點、" + itemCount + " 項物品"
                + (plugin.getConfig().getBoolean("shop.survival-only-defaults", true)
                ? "（僅生存可取得）" : ""));
        return new ShopRestoreResult(categoryCount, itemCount, removed);
    }

    public static TradeMode defaultTradeModeForCategory(ItemCategory category) {
        if (category == null) return TradeMode.BUY_ONLY;
        return switch (category) {
            case MINERALS, LOGS, STONES, CROPS, RAW_MEAT -> TradeMode.BOTH;
            default -> TradeMode.BUY_ONLY;
        };
    }

    private int writeDefaultShopTree(Map<String, List<CatalogEntry>> byShopPath, String localeCode) {
        int nodes = 0;

        // 收集所有非葉節點（中繼容器與頂層容器）
        var containerPaths = new java.util.TreeSet<String>();
        for (var path : byShopPath.keySet()) {
            var parts = path.split("/");
            for (int i = 1; i < parts.length; i++) {
                var container = String.join("/", java.util.Arrays.copyOfRange(parts, 0, i));
                if (!byShopPath.containsKey(container)) {
                    containerPaths.add(container);
                }
            }
        }

        for (var containerPath : containerPaths) {
            var file = getCategoryFile(containerPath);
            file.getParentFile().mkdirs();
            var tradeMode = ShopLayoutResolver.defaultTradeModeForShopPath(containerPath);
            writeContainerCategoryFile(containerPath, parentCategoryId(containerPath),
                    ShopLayoutResolver.iconFor(containerPath),
                    ShopLayoutResolver.slotOrder(containerPath),
                    file, localeCode, containerPath, tradeMode);
            nodes++;
        }

        for (var entry : byShopPath.entrySet()) {
            var fullId = entry.getKey();
            var file = getCategoryFile(fullId);
            file.getParentFile().mkdirs();
            var tradeMode = ShopLayoutResolver.defaultTradeModeForShopPath(fullId);
            writeLeafCategoryFile(fullId, parentCategoryId(fullId),
                    ShopLayoutResolver.iconFor(fullId),
                    ShopLayoutResolver.slotOrder(fullId),
                    entry.getValue(), file, localeCode, fullId, tradeMode);
            nodes++;
        }

        return nodes;
    }

    private void writeContainerCategoryFile(String categoryId, String parentId, Material icon,
                                            int slot, File file, String localeCode,
                                            String localeKey, TradeMode tradeMode) {
        var yaml = new YamlConfiguration();
        var displayName = plugin.getLocaleService().msg(localeCode, "category."
                + ShopSubcategoryResolver.toLocaleSuffix(localeKey));

        yaml.set("category", categoryId);
        yaml.set("display-name", displayName.equals("category." + ShopSubcategoryResolver.toLocaleSuffix(localeKey))
                ? categoryId : displayName);
        yaml.set("icon", icon.name());
        yaml.set("enabled", true);
        yaml.set("trade-mode", tradeMode.name());
        yaml.set("allow-buy", tradeMode.allowsBuy());
        yaml.set("slot", slot);
        yaml.set("default-price", globalDefaultPrice());
        yaml.options().header("""
                ashop 分類容器 — %s
                可在此資料夾下建立子資料夾作為子分類，或直接在此 items 區塊加入商品
                """.formatted(categoryId));
        saveYaml(file, yaml);
    }

    private void writeLeafCategoryFile(String categoryId, String parentId, Material icon,
                                       int slot, List<CatalogEntry> entries, File file,
                                       String localeCode, String localeKey, TradeMode tradeMode) {
        var yaml = new YamlConfiguration();
        var displayName = plugin.getLocaleService().msg(localeCode, "category."
                + ShopSubcategoryResolver.toLocaleSuffix(localeKey));

        yaml.set("category", categoryId);
        yaml.set("display-name", displayName.equals("category." + ShopSubcategoryResolver.toLocaleSuffix(localeKey))
                ? categoryId : displayName);
        yaml.set("icon", icon.name());
        yaml.set("enabled", true);
        yaml.set("trade-mode", tradeMode.name());
        yaml.set("allow-buy", tradeMode.allowsBuy());
        yaml.set("slot", slot);
        yaml.set("default-price", globalDefaultPrice());
        yaml.options().header("""
                ashop 商品分類 — %s
                由 /shop reset 產生，可自由編輯後 /shop reload
                """.formatted(categoryId));

        var usedKeys = new java.util.HashSet<String>();
        for (var entry : entries) {
            var yamlKey = uniqueYamlKey(entry, usedKeys);
            var path = "items." + yamlKey;
            yaml.set(path + ".catalog-key", entry.getKey());
            yaml.set(path + ".material", entry.getMaterialId());
            yaml.set(path + ".enabled", true);
            var result = priceCalculator.calculateResult(entry);
            yaml.set(path + ".price", result.systemSellPrice());
            yaml.set(path + ".sell-ratio", result.sellRatio());
            var itemMat = entry.getTemplate() != null ? entry.getTemplate().getType() : null;
            var itemTradeMode = ShopLayoutResolver.defaultTradeModeForItem(entry.getCategory(), itemMat);
            if (tradeMode == TradeMode.BOTH && itemTradeMode != TradeMode.BOTH) {
                yaml.set(path + ".trade-mode", itemTradeMode.name());
            } else if (tradeMode != TradeMode.BOTH) {
                yaml.set(path + ".trade-mode", tradeMode.name());
            }
        }

        saveYaml(file, yaml);
    }

    private void writeDefaultCategoryFile(ItemCategory category, List<CatalogEntry> entries,
                                          File file, String localeCode) {
        writeLeafCategoryFile(category.getId(), null, category.getIcon(), category.ordinal(),
                entries, file, localeCode, category.getId(), defaultTradeModeForCategory(category));
    }

    private static String sanitizeYamlKey(CatalogEntry entry) {
        var base = entry.getMaterialId();
        if (entry.getDisplayTag() != null && !entry.getDisplayTag().isBlank()) {
            base = base + "_" + entry.getDisplayTag();
        }
        return base.toLowerCase(Locale.ROOT).replace(':', '_');
    }

    private static String uniqueYamlKey(CatalogEntry entry, java.util.Set<String> used) {
        var base = sanitizeYamlKey(entry);
        var key = base;
        int i = 1;
        while (used.contains(key)) {
            key = base + "_" + i++;
        }
        used.add(key);
        return key;
    }

    public record MaterialCandidate(
            String categoryId,
            boolean categoryEnabled,
            boolean categoryVisible,
            CatalogEntry entry,
            ShopItemSetting setting,
            TradeMode effectiveTradeMode
    ) {}

    /**
     * 查詢商店設定中所有同材質的候選項目（含停用分類與停用商品），供收購箱 Debug 模式診斷使用。
     */
    public List<MaterialCandidate> findMaterialCandidates(Material material, ItemCatalog catalog) {
        if (material == null || material.isAir()) {
            return List.of();
        }
        var results = new ArrayList<MaterialCandidate>();
        for (var data : categories.values()) {
            var def = data.getDefinition();
            boolean catEnabled = def.isEnabled();
            boolean catVisible = isCategoryVisible(data.getCategoryId());
            for (var setting : data.getItems().values()) {
                var parsed = ShopItemResolver.parseMaterial(setting.getMaterialId());
                if (parsed != material) {
                    continue;
                }
                var entry = ShopItemResolver.resolve(setting.getCatalogKey(), setting.getMaterialId(), catalog)
                        .orElse(null);
                if (entry == null && catalog != null) {
                    entry = catalog.getByKey(setting.getCatalogKey());
                }
                var tradeMode = getItemTradeMode(setting.getCatalogKey());
                results.add(new MaterialCandidate(
                        data.getCategoryId(),
                        catEnabled,
                        catVisible,
                        entry,
                        setting,
                        tradeMode
                ));
            }
        }
        return results;
    }

    private static void deleteDirectory(File dir) throws IOException {
        var children = dir.listFiles();
        if (children != null) {
            for (var child : children) {
                deleteDirectory(child);
            }
        }
        if (!dir.delete()) {
            throw new IOException("無法刪除 " + dir.getAbsolutePath());
        }
    }
}
