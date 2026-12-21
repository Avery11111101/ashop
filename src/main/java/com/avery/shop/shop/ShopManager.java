package com.avery.shop.shop;

import com.avery.shop.ShopPlugin;
import com.avery.shop.catalog.CatalogEntry;
import com.avery.shop.catalog.ItemCatalog;
import com.avery.shop.catalog.ItemCategory;
import com.avery.shop.economy.EconomyService;
import com.avery.shop.gui.GuiListener;
import com.avery.shop.pricing.DynamicPricingService;
import com.avery.shop.pricing.PriceQuote;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 商店核心邏輯 - 系統商店買賣、瀏覽、動態定價
 */
public final class ShopManager {

    public static final UUID SYSTEM_SELLER_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final ShopPlugin plugin;
    private final ItemCatalog catalog;
    private final EconomyService economy;
    private final DynamicPricingService pricing;
    private final ShopConfigService shopConfig;
    private GuiListener guiListener;
    private final ListingIndex index = new ListingIndex();
    private AsyncSaveService asyncSave;
    private final List<ShopListing> listings = new ArrayList<>();
    private final Object listingLock = new Object();

    public ShopManager(ShopPlugin plugin, ItemCatalog catalog, EconomyService economy,
                       DynamicPricingService pricing, ShopConfigService shopConfig) {
        this.plugin = plugin;
        this.catalog = catalog;
        this.economy = economy;
        this.pricing = pricing;
        this.shopConfig = shopConfig;
    }

    public void bindGuiListener(GuiListener guiListener) {
        this.guiListener = guiListener;
    }

    public void resetPlayerGuiFlow(Player player) {
        if (guiListener != null) {
            guiListener.resetFlowState(player);
        }
    }

    public void bindAsyncSave(AsyncSaveService asyncSave) {
        this.asyncSave = asyncSave;
    }

    public void load() {
        synchronized (listingLock) {
            listings.clear();
            if (isPlayerListingsEnabled()) {
                var loaded = ShopStorage.load(plugin);
                if (usesCatalogBrowse()) {
                    int skipped = 0;
                    for (var listing : loaded) {
                        if (listing.getSellerId().equals(SYSTEM_SELLER_ID)) {
                            skipped++;
                            continue;
                        }
                        listings.add(listing);
                    }
                    if (skipped > 0) {
                        plugin.getLogger().info("目錄模式：略過 " + skipped
                                + " 筆系統上架，改為 shop 設定檔瀏覽");
                        markDirty();
                    }
                } else {
                    listings.addAll(loaded);
                    seedDefaultListings();
                }
            } else {
                var loaded = ShopStorage.load(plugin);
                int removed = loaded.size();
                if (removed > 0) {
                    plugin.getLogger().info("系統商店模式：已清除 " + removed + " 筆玩家上架資料");
                    markDirty();
                }
            }
        }
        pricing.load();
        rebuildIndex();
    }

    public boolean isSystemShopEnabled() {
        return plugin.getConfig().getBoolean("system-shop.enabled", true);
    }

    public boolean isPlayerListingsEnabled() {
        return plugin.getConfig().getBoolean("system-shop.player-listings", false);
    }

    public boolean isSellToSystemEnabled() {
        return plugin.getConfig().getBoolean("system-shop.sell-to-system", true);
    }

    public double getSellRatio() {
        return plugin.getConfig().getDouble("system-shop.sell-ratio",
                com.avery.shop.catalog.SurvivalPriceModel.defaultSellRatio());
    }

    public boolean usesCatalogBrowse() {
        return isCatalogMode() || !isPlayerListingsEnabled();
    }

    public void save() {
        if (asyncSave != null) {
            asyncSave.flushSync();
        } else {
            synchronized (listingLock) {
                ShopStorage.save(plugin, listings);
                pricing.save();
            }
        }
    }

    private void markDirty() {
        if (asyncSave != null) {
            asyncSave.markDirty();
        } else {
            synchronized (listingLock) {
                ShopStorage.save(plugin, listings);
                pricing.save();
            }
        }
    }

    public boolean isCatalogMode() {
        return plugin.getConfig().getString("default-prices.mode", "catalog")
                .equalsIgnoreCase("catalog");
    }

    private void rebuildIndex() {
        synchronized (listingLock) {
            index.rebuild(listings, catalog, pricing);
        }
    }

    private void seedDefaultListings() {
        if (!plugin.getConfig().getBoolean("default-prices.enabled", true)) return;
        if (!listings.isEmpty()) return;

        double basePrice = plugin.getConfig().getDouble("dynamic-pricing.base-price",
                plugin.getConfig().getDouble("default-prices.base-price", 10.0));
        var systemName = plugin.getLocaleService().msg(
                plugin.getLocaleService().getDefaultLocale(), "msg.system.shop-name");

        boolean survivalOnly = plugin.getConfig().getBoolean("shop.survival-only-defaults", true);

        for (var entry : catalog.getAll()) {
            if (survivalOnly && !com.avery.shop.catalog.SurvivalObtainability.isObtainableInSurvival(entry)) {
                continue;
            }
            var item = entry.getTemplate();
            item.setAmount(1);
            var listing = new ShopListing(
                    UUID.randomUUID(),
                    SYSTEM_SELLER_ID,
                    systemName,
                    item,
                    basePrice,
                    System.currentTimeMillis()
            );
            listings.add(listing);
            index.register(listing, catalog, pricing);
        }
        markDirty();
    }

    public int getCategoryDisplayCount(String categoryId) {
        if (usesCatalogBrowse()) {
            return shopConfig.getEnabledCount(categoryId);
        }
        var legacy = com.avery.shop.catalog.ItemCategory.fromId(categoryId);
        return legacy != null ? index.getCategoryCount(legacy) : 0;
    }

    public List<CatalogEntry> getCatalogByCategory(String categoryId) {
        return shopConfig.getEnabledEntries(categoryId);
    }

    public List<CatalogEntry> searchCatalog(org.bukkit.entity.Player player, String query) {
        return shopConfig.search(player, query, catalog);
    }

    public double getCatalogBasePrice(String catalogKey) {
        var entry = catalog.getByKey(catalogKey);
        return entry != null
                ? shopConfig.applyServerPrice(shopConfig.getBasePriceForEntry(entry))
                : shopConfig.applyServerPrice(plugin.getConfig().getDouble("dynamic-pricing.base-price",
                        plugin.getConfig().getDouble("default-prices.base-price", 10.0)));
    }

    public DynamicPricingService.BatchQuote getCatalogBatchBuyQuote(String catalogKey, int amount) {
        double base = getCatalogBasePrice(catalogKey);
        return pricing.calculateBatchBuyQuote(catalogKey, base, quoteStock(catalogKey), amount);
    }

    public PriceQuote getCatalogPriceQuote(String catalogKey) {
        double base = getCatalogBasePrice(catalogKey);
        return pricing.quote(catalogKey, base, quoteStock(catalogKey));
    }

    /** catalog 模式視為系統無限供應；listings 模式若目前無掛單也視為無稀缺資料，避免虛高 */
    private int quoteStock(String catalogKey) {
        int refStock = plugin.getConfig().getInt("dynamic-pricing.reference-stock", 5);
        if (isCatalogMode()) {
            return refStock;
        }
        int stock = index.getStock(catalogKey);
        return stock <= 0 ? refStock : stock;
    }

    public double getEffectivePrice(ShopListing listing) {
        var key = index.getKey(listing.getId());
        if (key == null) key = pricing.resolveKey(listing.getItem());
        return pricing.getEffectivePrice(listing, index.getStock(key));
    }

    public double getSuggestedPrice(ItemStack item) {
        var key = pricing.resolveKey(item);
        return pricing.getSuggestedPrice(item, index.getStock(key));
    }

    public PriceQuote getPriceQuote(ShopListing listing) {
        var key = index.getKey(listing.getId());
        if (key == null) key = pricing.resolveKey(listing.getItem());
        return pricing.quoteForListing(listing, index.getStock(key));
    }

    public PriceQuote getItemPriceQuote(ItemStack item) {
        var resolved = shopConfig.resolvePlayerItem(tradeItem(item), catalog);
        if (resolved.isEmpty()) {
            return PriceQuote.unavailable();
        }
        var key = resolved.get().entry().getKey();
        var base = shopConfig.applyServerPrice(resolved.get().setting().getPrice());
        return pricing.quote(key, base, quoteStock(key));
    }

    public Optional<ResolvedShopItem> resolvePlayerItem(ItemStack item) {
        return shopConfig.resolvePlayerItem(tradeItem(item), catalog);
    }

    /** 交易前移除收購箱 GUI 寫入的 lore，避免比對失敗 */
    private static ItemStack tradeItem(ItemStack item) {
        if (item == null || item.getType().isAir()) return item;
        return stripSellGuiLore(item.clone());
    }

    public boolean canSellToSystem(ItemStack item) {
        return shopConfig.canPlayerSell(tradeItem(item), catalog);
    }

    public boolean canBuyFromSystem(ItemStack item) {
        return shopConfig.canPlayerBuy(tradeItem(item), catalog);
    }

    public List<CatalogEntry> getSellableCatalogEntries(Player player) {
        var results = new ArrayList<CatalogEntry>();
        var seenKeys = new java.util.HashSet<String>();
        for (var entry : catalog.getAll()) {
            if (shopConfig.isItemInShop(entry) && shopConfig.getItemTradeMode(entry.getKey()).allowsSell()) {
                if (seenKeys.add(entry.getKey())) {
                    results.add(entry);
                }
            }
        }
        results.sort(java.util.Comparator.comparing(e -> plugin.getLocaleService().getDisplayName(player, e.getTemplate().getType())));
        return results;
    }

    public PriceQuote getSellToSystemQuote(ItemStack item) {
        var tradeItem = tradeItem(item);
        if (!shopConfig.canPlayerSell(tradeItem, catalog)) {
            return PriceQuote.unavailable();
        }
        var buyQuote = getItemPriceQuote(tradeItem);
        if (!buyQuote.available()) {
            return PriceQuote.unavailable();
        }
        var ratio = resolveSellRatio(tradeItem);
        var baseSellPrice = buyQuote.price() * ratio;
        var sellPrice = baseSellPrice;

        var factors = new ArrayList<PriceQuote.PriceFactor>();
        if (Math.abs(ratio - 1.0) > 0.0001) {
            factors.add(new PriceQuote.PriceFactor(
                    PriceQuote.FactorType.SELL_RATIO,
                    String.format("%.1f%%", ratio * 100.0)));
        }
        for (var f : buyQuote.factors()) {
            if (f.type() != PriceQuote.FactorType.PRICE_CAP_MAX
                    && f.type() != PriceQuote.FactorType.PRICE_CAP_MIN) {
                factors.add(f);
            }
        }

        var meta = tradeItem.getItemMeta();
        if (meta instanceof org.bukkit.inventory.meta.Damageable damageable) {
            int maxDurability = tradeItem.getType().getMaxDurability();
            if (maxDurability > 0 && damageable.getDamage() > 0) {
                double remainingDurability = Math.max(0, maxDurability - damageable.getDamage());
                double durabilityRatio = remainingDurability / maxDurability;
                double durabilityFactor = 0.5 + 0.5 * durabilityRatio;
                sellPrice = baseSellPrice * durabilityFactor;
                factors.add(new PriceQuote.PriceFactor(
                        PriceQuote.FactorType.DURABILITY,
                        String.format("%.0f%%", durabilityFactor * 100.0)));
            }
        }

        sellPrice = Math.max(0.01, sellPrice);
        // 收購價的「定價」同樣為經固定匯率調整後的商品定價，再列出收購比例／動態／耐久等影響
        return new PriceQuote(sellPrice, buyQuote.multiplier(), buyQuote.changePercent(),
                buyQuote.cap(), buyQuote.fixedPrice(), factors);
    }

    private double resolveSellRatio(ItemStack item) {
        var resolved = shopConfig.resolvePlayerItem(item, catalog);
        if (resolved.isPresent()) {
            var shopItem = resolved.get();
            return shopConfig.resolveSellRatio(
                    shopItem.setting().getCatalogKey(),
                    shopItem.entry().getTemplate().getType());
        }
        return getSellRatio();
    }

    /**
     * 計算單個 ItemStack 批次出售報價（支援同批次 soldOffset 遞減計價與耐久度計算）
     */
    public DynamicPricingService.BatchQuote getIncrementalSellQuote(ItemStack item, int soldOffset, int amount) {
        var tradeItem = tradeItem(item);
        if (!shopConfig.canPlayerSell(tradeItem, catalog)) {
            return new DynamicPricingService.BatchQuote(0, 1.0, 0);
        }
        var resolved = shopConfig.resolvePlayerItem(tradeItem, catalog);
        if (resolved.isEmpty()) {
            return new DynamicPricingService.BatchQuote(0, 1.0, 0);
        }
        var key = resolved.get().entry().getKey();
        var base = shopConfig.applyServerPrice(resolved.get().setting().getPrice());
        var ratio = resolveSellRatio(tradeItem);

        double durabilityFactor = 1.0;
        var meta = tradeItem.getItemMeta();
        if (meta instanceof org.bukkit.inventory.meta.Damageable damageable) {
            int maxDurability = tradeItem.getType().getMaxDurability();
            if (maxDurability > 0 && damageable.getDamage() > 0) {
                double remainingDurability = Math.max(0, maxDurability - damageable.getDamage());
                double durabilityRatio = remainingDurability / maxDurability;
                durabilityFactor = 0.5 + 0.5 * durabilityRatio;
            }
        }

        return pricing.calculateIncrementalSellQuote(key, base, quoteStock(key), soldOffset, amount, ratio, durabilityFactor);
    }

    public List<ShopListing> getAllListings() {
        synchronized (listingLock) {
            return Collections.unmodifiableList(new ArrayList<>(listings));
        }
    }

    List<ShopListing> getListingsInternal() {
        return listings;
    }

    Object getListingLock() {
        return listingLock;
    }

    public List<ShopListing> getListingsByCategory(String categoryId) {
        var enabledKeys = shopConfig.getEnabledEntries(categoryId).stream()
                .map(CatalogEntry::getKey)
                .collect(Collectors.toSet());

        synchronized (listingLock) {
            return listings.stream()
                    .filter(l -> {
                        var match = catalog.findMatching(l.getItem());
                        return match != null && enabledKeys.contains(match.getKey());
                    })
                    .collect(Collectors.toList());
        }
    }

    public List<ShopListing> searchListings(org.bukkit.entity.Player player, String query) {
        if (isCatalogMode()) return List.of();

        var catalogResults = catalog.search(player, query);
        var keys = catalogResults.stream().map(CatalogEntry::getKey).collect(Collectors.toSet());

        synchronized (listingLock) {
            return listings.stream()
                    .filter(l -> {
                        var match = catalog.findMatching(l.getItem());
                        if (match != null && keys.contains(match.getKey())) return true;
                        return l.getSellerName().toLowerCase(Locale.ROOT)
                                .contains(query.toLowerCase(Locale.ROOT));
                    })
                    .collect(Collectors.toList());
        }
    }

    public List<ShopListing> getPlayerListings(UUID playerId) {
        synchronized (listingLock) {
            return listings.stream()
                    .filter(l -> l.getSellerId().equals(playerId))
                    .collect(Collectors.toList());
        }
    }

    public Optional<ShopListing> getListing(UUID id) {
        synchronized (listingLock) {
            return listings.stream().filter(l -> l.getId().equals(id)).findFirst();
        }
    }

    public double calculateStackSellTotal(ItemStack stack) {
        if (!canSellToSystem(stack)) return 0;
        var batchQuote = getIncrementalSellQuote(stack, 0, stack.getAmount());
        return batchQuote.totalPrice();
    }

    public SellBatchResult sellDepositToSystem(Player player, org.bukkit.inventory.Inventory depositInv,
                                               int startSlot, int endSlot) {
        if (!isSellToSystemEnabled()) {
            return new SellBatchResult(0, 0, collectDepositItems(depositInv, startSlot, endSlot));
        }
        if (!player.hasPermission("shop.sell")) {
            return new SellBatchResult(0, 0, collectDepositItems(depositInv, startSlot, endSlot));
        }
        if (!economy.isEnabled()) {
            return new SellBatchResult(0, 0, collectDepositItems(depositInv, startSlot, endSlot));
        }

        double total = 0;
        int soldCount = 0;
        var rejected = new ArrayList<ItemStack>();
        var pendingSold = new ArrayList<ItemStack>();
        var sellCounts = new HashMap<String, Integer>();
        var keyEarned = new HashMap<String, Double>();

        for (int slot = startSlot; slot <= endSlot; slot++) {
            var stack = depositInv.getItem(slot);
            if (stack == null || stack.getType().isAir()) continue;

            var tradeStack = tradeItem(stack);
            if (!canSellToSystem(tradeStack)) {
                rejected.add(tradeStack);
                depositInv.setItem(slot, null);
                continue;
            }

            var resolved = resolvePlayerItem(tradeStack);
            if (resolved.isEmpty()) {
                rejected.add(tradeStack);
                depositInv.setItem(slot, null);
                continue;
            }

            var key = resolved.get().entry().getKey();
            int amount = stack.getAmount();
            int currentSoldOffset = sellCounts.getOrDefault(key, 0);

            var batchQuote = getIncrementalSellQuote(stack, currentSoldOffset, amount);
            if (batchQuote.totalPrice() <= 0) {
                rejected.add(tradeStack);
                depositInv.setItem(slot, null);
                continue;
            }

            double subtotal = batchQuote.totalPrice();
            total += subtotal;
            soldCount += amount;

            sellCounts.put(key, currentSoldOffset + amount);
            keyEarned.merge(key, subtotal, Double::sum);

            pendingSold.add(tradeStack);
            depositInv.setItem(slot, null);
        }

        if (total > 0 && !economy.deposit(player, total)) {
            rejected.addAll(pendingSold);
            return new SellBatchResult(0, 0, rejected);
        }

        for (var entry : sellCounts.entrySet()) {
            String key = entry.getKey();
            int count = entry.getValue();
            var stock = quoteStock(key);
            // 動態定價依「每筆交易」計數（同一批出售該品項只推進 1 次）
            pricing.recordSell(key, stock);

            if (plugin.getReportService() != null) {
                double earned = keyEarned.getOrDefault(key, 0.0);
                plugin.getReportService().recordTransaction("SELL_SYSTEM", player.getUniqueId().toString(), player.getName(), key, count, earned);
            }
        }
        if (soldCount > 0) {
            markDirty();
            
            List<String> itemsList = new ArrayList<>();
            StringBuilder rawItems = new StringBuilder();
            for (var entry : sellCounts.entrySet()) {
                String catKey = entry.getKey();
                itemsList.add("**" + getChineseItemName(catKey) + "** x " + entry.getValue());
                rawItems.append(catKey).append(": ").append(entry.getValue()).append(", ");
            }
            
            sendDiscordEmbed(
                "🛍️ 收購箱大量販售",
                player.getName(), null, economy.format(total), null,
                itemsList,
                "Action: SellBox\nPlayer: " + player.getName() + "\nTotalEarned: " + total + "\nTotalItems: " + soldCount + "\nItems: {" + rawItems.toString() + "}",
                65280 // Green
            );
        }

        return new SellBatchResult(total, soldCount, rejected);
    }

    public static final org.bukkit.NamespacedKey SELL_PREVIEW_KEY =
            new org.bukkit.NamespacedKey("ashop", "sell_preview");
    public static final org.bukkit.NamespacedKey SELL_ORIGINAL_LORE_SIZE_KEY =
            new org.bukkit.NamespacedKey("ashop", "sell_orig_lore_size");

    /** 檢測物品是否含有收購箱 GUI 的預覽標籤（PDC 或 Lore 關鍵字） */
    public static boolean hasSellGuiLore(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        var meta = item.getItemMeta();
        if (meta == null) return false;
        if (meta.getPersistentDataContainer().has(SELL_PREVIEW_KEY, org.bukkit.persistence.PersistentDataType.BYTE)) {
            return true;
        }
        var lore = meta.lore();
        if (lore == null || lore.isEmpty()) return false;
        for (var line : lore) {
            var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                    .plainText().serialize(line);
            if (isSellGuiMarker(plain)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSellGuiMarker(String plain) {
        return plain.contains("單價：") || plain.contains("小計：") || plain.contains("系統不收購")
                || plain.contains("Unit:") || plain.contains("Subtotal:") || plain.contains("Not Accepted")
                || plain.contains("原買價：") || plain.contains("商店售價：")
                || plain.contains("Shop Buy Price:") || plain.contains("Shop Price:")
                || plain.contains("副手切換鍵") || plain.contains("Swap Offhand");
    }

    /** 剝除收購箱預覽標籤，完整還原物品原始 Lore 與 PDC */
    public static ItemStack stripSellGuiLore(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return item;
        var meta = item.getItemMeta();
        if (meta == null) return item;

        boolean modified = false;
        var pdc = meta.getPersistentDataContainer();
        boolean hasPdc = pdc.has(SELL_PREVIEW_KEY, org.bukkit.persistence.PersistentDataType.BYTE);
        Integer origSize = pdc.get(SELL_ORIGINAL_LORE_SIZE_KEY, org.bukkit.persistence.PersistentDataType.INTEGER);

        if (hasPdc) {
            pdc.remove(SELL_PREVIEW_KEY);
            modified = true;
        }
        if (origSize != null) {
            pdc.remove(SELL_ORIGINAL_LORE_SIZE_KEY);
            modified = true;
        }

        var lore = meta.lore();
        if (lore != null && !lore.isEmpty()) {
            if (hasPdc && origSize != null && origSize >= 0 && origSize <= lore.size()) {
                if (origSize == 0) {
                    meta.lore(null);
                } else {
                    meta.lore(new ArrayList<>(lore.subList(0, origSize)));
                }
                modified = true;
            } else {
                // 備援機制：針對無 PDC 的舊版殘留物品或異常狀況進行安全過濾
                int cutIndex = -1;
                for (int i = 0; i < lore.size(); i++) {
                    var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                            .plainText().serialize(lore.get(i));
                    if (isSellGuiMarker(plain)) {
                        cutIndex = i;
                        if (cutIndex > 0) {
                            var prevPlain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                                    .plainText().serialize(lore.get(cutIndex - 1));
                            if (prevPlain.contains("───") || prevPlain.contains("─────────")) {
                                cutIndex--;
                            }
                        }
                        break;
                    } else if (plain.contains("───") || plain.contains("─────────")) {
                        if (i + 1 < lore.size()) {
                            var nextPlain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                                    .plainText().serialize(lore.get(i + 1));
                            if (isSellGuiMarker(nextPlain)) {
                                cutIndex = i;
                                break;
                            }
                        }
                    }
                }

                if (cutIndex >= 0) {
                    if (cutIndex == 0) {
                        meta.lore(null);
                    } else {
                        meta.lore(new ArrayList<>(lore.subList(0, cutIndex)));
                    }
                    modified = true;
                }
            }
        }

        if (modified) {
            item.setItemMeta(meta);
        }
        return item;
    }

    private static List<ItemStack> collectDepositItems(org.bukkit.inventory.Inventory inv,
                                                       int startSlot, int endSlot) {
        var items = new ArrayList<ItemStack>();
        for (int slot = startSlot; slot <= endSlot; slot++) {
            var stack = inv.getItem(slot);
            if (stack == null || stack.getType().isAir()) continue;
            items.add(stripSellGuiLore(stack.clone()));
            inv.setItem(slot, null);
        }
        return items;
    }

    public enum SellToSystemResult {
        SUCCESS, NO_ITEM, NO_ECONOMY, NO_PERMISSION, NOT_ACCEPTED, ECONOMY_DISABLED, DISABLED
    }

    public SellToSystemResult sellToSystem(Player player) {
        if (!isSellToSystemEnabled()) return SellToSystemResult.DISABLED;
        if (!player.hasPermission("shop.sell")) return SellToSystemResult.NO_PERMISSION;
        if (!economy.isEnabled()) return SellToSystemResult.ECONOMY_DISABLED;

        var hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) return SellToSystemResult.NO_ITEM;

        if (!canSellToSystem(hand)) {
            return SellToSystemResult.NOT_ACCEPTED;
        }

        var resolved = resolvePlayerItem(hand);
        var key = resolved.map(r -> r.entry().getKey())
                .orElseGet(() -> pricing.resolveKey(tradeItem(hand)));
        var sellPrice = getSellToSystemQuote(hand).price();
        var toSell = hand.clone();
        toSell.setAmount(1);

        hand.setAmount(hand.getAmount() - 1);
        if (hand.getAmount() <= 0) {
            player.getInventory().setItemInMainHand(null);
        }

        if (!economy.deposit(player, sellPrice)) {
            var leftover = player.getInventory().addItem(toSell);
            leftover.values().forEach(item ->
                    player.getWorld().dropItemNaturally(player.getLocation(), item));
            return SellToSystemResult.NO_ECONOMY;
        }

        pricing.recordSell(key, quoteStock(key));
        if (plugin.getReportService() != null) {
            plugin.getReportService().recordTransaction("SELL_SYSTEM", player.getUniqueId().toString(), player.getName(), key, 1, sellPrice);
        }
        markDirty();
        sendDiscordEmbed(
            "🛒 單件物品販售",
            player.getName(), null, economy.format(sellPrice), null,
            List.of("**" + getChineseItemName(key) + "** x 1"),
            "Action: SellSingle\nPlayer: " + player.getName() + "\nEarned: " + sellPrice + "\nItemKey: " + key,
            65280 // Green
        );
        return SellToSystemResult.SUCCESS;
    }

    public enum BuyResult {
        SUCCESS, NOT_FOUND, NO_ECONOMY, NO_MONEY, NO_SPACE, OWN_ITEM, ECONOMY_DISABLED
    }

    public BuyResult buyCatalogEntry(Player buyer, String catalogKey) {
        return buyCatalogEntry(buyer, catalogKey, 1);
    }

    public BuyResult buyCatalogEntry(Player buyer, String catalogKey, int amount) {
        if (amount < 1) return BuyResult.NOT_FOUND;

        var entry = catalog.getByKey(catalogKey);
        if (entry == null) return BuyResult.NOT_FOUND;
        if (!shopConfig.isItemPurchasable(entry)) return BuyResult.NOT_FOUND;
        if (!economy.isEnabled()) return BuyResult.ECONOMY_DISABLED;

        int maxBuy = plugin.getConfig().getInt("gui.max-buy-amount", 2304);
        amount = Math.min(amount, maxBuy);

        var batchQuote = getCatalogBatchBuyQuote(catalogKey, amount);
        double totalPrice = batchQuote.totalPrice();

        var deliveries = buildDeliveryStacks(entry.getTemplate(), amount);
        if (deliveries.isEmpty()) return BuyResult.NOT_FOUND;

        if (!economy.has(buyer, totalPrice)) return BuyResult.NO_MONEY;
        if (!com.avery.shop.util.InventorySpaceUtil.canFitStorage(buyer, deliveries)) {
            return BuyResult.NO_SPACE;
        }
        if (!economy.withdraw(buyer, totalPrice)) return BuyResult.NO_MONEY;

        for (var stack : deliveries) {
            buyer.getInventory().addItem(stack);
        }

        var stock = quoteStock(catalogKey);
        // 動態定價依「每筆交易」計數（單筆購買不論數量皆只推進 1 次）
        pricing.recordBuy(catalogKey, stock);
        if (plugin.getReportService() != null) {
            plugin.getReportService().recordTransaction("BUY_SYSTEM", buyer.getUniqueId().toString(), buyer.getName(), catalogKey, amount, totalPrice);
        }
        markDirty();
        sendDiscordEmbed(
            "🛍️ 系統商店購買",
            buyer.getName(), null, null, economy.format(totalPrice),
            List.of("**" + getChineseItemName(catalogKey) + "** x " + amount),
            "Action: BuySystem\nPlayer: " + buyer.getName() + "\nCost: " + totalPrice + "\nAmount: " + amount + "\nItemKey: " + catalogKey,
            16753920 // Orange
        );
        return BuyResult.SUCCESS;
    }

    public static List<ItemStack> buildDeliveryStacks(ItemStack template, int amount) {
        var stacks = new ArrayList<ItemStack>();
        if (template == null || template.getType().isAir() || amount < 1) {
            return stacks;
        }

        int maxStack = template.getMaxStackSize();
        int remaining = amount;
        while (remaining > 0) {
            int size = Math.min(maxStack, remaining);
            var stack = template.clone();
            stack.setAmount(size);
            stacks.add(stack);
            remaining -= size;
        }
        return stacks;
    }

    public int getMaxBuyAmount() {
        return plugin.getConfig().getInt("gui.max-buy-amount", 2304);
    }

    public BuyResult buyListing(Player buyer, UUID listingId) {
        synchronized (listingLock) {
            var opt = getListing(listingId);
            if (opt.isEmpty()) return BuyResult.NOT_FOUND;
            var listing = opt.get();

            if (listing.getSellerId().equals(buyer.getUniqueId())) return BuyResult.OWN_ITEM;
            if (!economy.isEnabled()) return BuyResult.ECONOMY_DISABLED;

            double price = getEffectivePrice(listing);
            if (!economy.has(buyer, price)) return BuyResult.NO_MONEY;
            if (!economy.withdraw(buyer, price)) return BuyResult.NO_MONEY;

            var item = listing.getItem();
            var leftover = buyer.getInventory().addItem(item.clone());
            if (!leftover.isEmpty()) {
                economy.deposit(buyer, price);
                return BuyResult.NO_SPACE;
            }

            var catalogKey = index.getKey(listing.getId());
            if (catalogKey == null) catalogKey = pricing.resolveKey(listing.getItem());

            listings.remove(listing);
            index.unregister(listing, catalog);
            markDirty();
            var stock = index.getStock(catalogKey);
            pricing.recordBuy(catalogKey, stock);
            if (plugin.getReportService() != null) {
                plugin.getReportService().recordTransaction("BUY_PLAYER", buyer.getUniqueId().toString(), buyer.getName(), catalogKey, listing.getItem().getAmount(), price);
            }

            sendDiscordEmbed(
                "🏪 玩家商店購買",
                buyer.getName(), listing.getSellerName(), null, economy.format(price),
                List.of("**" + getChineseItemName(catalogKey) + "** x " + listing.getItem().getAmount()),
                "Action: BuyPlayerListing\nBuyer: " + buyer.getName() + "\nSeller: " + listing.getSellerName() + "\nCost: " + price + "\nItemKey: " + catalogKey + "\nAmount: " + listing.getItem().getAmount(),
                255 // Blue
            );

            if (!listing.getSellerId().equals(SYSTEM_SELLER_ID)) {
                economy.deposit(listing.getSellerId(), price);
                var seller = plugin.getServer().getPlayer(listing.getSellerId());
                if (seller != null && seller.isOnline()) {
                    var loc = plugin.getLocaleService();
                    seller.sendMessage("§a" + loc.msg(seller, "msg.buy.seller-notify",
                            buyer.getName(), economy.format(price)));
                }
            }
            return BuyResult.SUCCESS;
        }
    }

    public boolean removeListing(Player player, UUID listingId) {
        ShopListing listing;
        synchronized (listingLock) {
            var opt = getListing(listingId);
            if (opt.isEmpty()) return false;
            listing = opt.get();
            if (!listing.getSellerId().equals(player.getUniqueId()) && !player.hasPermission("shop.admin")) {
                return false;
            }
            listings.remove(listing);
            index.unregister(listing, catalog);
        }

        var leftover = player.getInventory().addItem(listing.getItem().clone());
        leftover.values().forEach(item ->
                player.getWorld().dropItemNaturally(player.getLocation(), item));

        markDirty();
        return true;
    }

    public ItemCatalog getCatalog() {
        return catalog;
    }

    public EconomyService getEconomy() {
        return economy;
    }

    public DynamicPricingService getPricing() {
        return pricing;
    }

    public ShopPlugin getPlugin() {
        return plugin;
    }

    public ShopConfigService getShopConfig() {
        return shopConfig;
    }

    public ShopAdminService getAdminService() {
        return plugin.getShopAdminService();
    }

    public boolean isCategoryVisible(String categoryId) {
        return shopConfig.isCategoryVisible(categoryId);
    }
    
    private String getChineseItemName(String catalogKey) {
        var entry = catalog.getByKey(catalogKey);
        String locale = "zh_tw";
        if (entry != null) {
            return plugin.getLocaleService().getFullDisplayName(locale, entry);
        }
        return plugin.getLocaleService().getDisplayName(locale, catalogKey);
    }

    private boolean appendDiscordField(StringBuilder sb, String name, String value, boolean inline, boolean first) {
        if (!first) sb.append(",");
        sb.append("{\"name\": \"").append(plugin.getDiscordWebhookService().escapeJson(name))
          .append("\", \"value\": \"").append(plugin.getDiscordWebhookService().escapeJson(value))
          .append("\", \"inline\": ").append(inline).append("}");
        return false;
    }

    private void sendDiscordEmbed(String title, String player, String seller, String earned, String cost, List<String> items, String rawJson, int color) {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"embeds\": [{");
        sb.append("\"title\": \"").append(plugin.getDiscordWebhookService().escapeJson(title)).append("\",");
        sb.append("\"color\": ").append(color).append(",");
        sb.append("\"fields\": [");
        
        boolean first = true;
        if (player != null) {
            first = appendDiscordField(sb, "👤 玩家", "`" + player + "`", true, first);
        }
        if (seller != null) {
            first = appendDiscordField(sb, "🏪 賣家", "`" + seller + "`", true, first);
        }
        if (earned != null) {
            first = appendDiscordField(sb, "💰 獲得", "`" + earned + "`", true, first);
        }
        if (cost != null) {
            first = appendDiscordField(sb, "💸 花費", "`" + cost + "`", true, first);
        }
        
        if (items != null && !items.isEmpty()) {
            StringBuilder currentChunk = new StringBuilder();
            int part = 1;
            for (String item : items) {
                String line = "• " + item + "\n";
                if (currentChunk.length() + line.length() > 950) {
                    first = appendDiscordField(sb, "📋 物品明細" + (part > 1 ? " (" + part + ")" : ""), currentChunk.toString(), false, first);
                    currentChunk.setLength(0);
                    part++;
                }
                currentChunk.append(line);
            }
            if (currentChunk.length() > 0) {
                first = appendDiscordField(sb, "📋 物品明細" + (part > 1 ? " (" + part + ")" : ""), currentChunk.toString(), false, first);
            }
        }
        
        if (rawJson != null) {
            String truncatedRawJson = rawJson;
            if (rawJson.length() > 900) {
                truncatedRawJson = rawJson.substring(0, 900) + "\n... (過長已截斷，完整請見附檔)";
            }
            appendDiscordField(sb, "原始資訊", "```yaml\n" + truncatedRawJson + "\n```", false, first);
        }
        
        sb.append("]");
        sb.append("}]");
        sb.append("}");

        if (rawJson != null && rawJson.length() > 900) {
            plugin.getDiscordWebhookService().sendPayloadWithFile(sb.toString(), "raw_data.txt", rawJson);
        } else {
            plugin.getDiscordWebhookService().sendPayload(sb.toString());
        }
    }
}
