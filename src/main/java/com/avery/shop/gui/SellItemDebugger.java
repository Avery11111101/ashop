package com.avery.shop.gui;

import com.avery.shop.catalog.DataComponentFilter;
import com.avery.shop.catalog.ItemMatcher;
import com.avery.shop.catalog.ItemStackUtil;
import com.avery.shop.shop.ResolvedShopItem;
import com.avery.shop.shop.ShopConfigService;
import com.avery.shop.shop.ShopManager;
import io.papermc.paper.datacomponent.DataComponentType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 收購箱 Debug 比對診斷工具。
 * 玩家在收購箱投放區對任意物品按下副手切換鍵 (F) 時，
 * 輸出該物品與系統範本在商店設定、Data Components、指紋與序列化上的完整差異。
 */
public final class SellItemDebugger {

    private static final int MAX_VALUE_LENGTH = 64;
    private static final int MAX_CANDIDATES_SHOWN = 5;

    private SellItemDebugger() {}

    public enum ComponentDiffStatus {
        IGNORED,
        SAME,
        DIFFERENT,
        PLAYER_ONLY,
        SYSTEM_ONLY
    }

    /**
     * 執行完整診斷並輸出彩色報告至玩家聊天室（可選同步寫入 Console）。
     */
    public static void diagnose(ShopManager manager, Player player, ItemStack rawItem) {
        if (rawItem == null || rawItem.getType().isAir()) {
            return;
        }

        ItemStack playerItem = ShopManager.stripSellGuiLore(rawItem.clone());
        Material material = playerItem.getType();
        var shopConfig = manager.getShopConfig();
        var catalog = manager.getCatalog();

        var resolvedOpt = manager.resolvePlayerItem(playerItem);
        var candidates = shopConfig.findMaterialCandidates(material, catalog);
        boolean canSell = manager.canSellToSystem(playerItem);
        var sellQuote = canSell ? manager.getSellToSystemQuote(playerItem) : null;

        ItemStack systemTemplate = selectSystemTemplate(resolvedOpt.orElse(null), candidates, material);
        boolean usingFallbackTemplate = resolvedOpt.isEmpty() && candidates.isEmpty();

        var lines = new ArrayList<Component>();
        lines.add(Component.text("═══ [ashop 收購箱 Debug 診斷] ═══")
                .color(NamedTextColor.AQUA).decoration(TextDecoration.BOLD, true));

        // 1. 基本資訊與最終判定
        lines.add(lineLabel("物品材質：", NamedTextColor.GRAY)
                .append(Component.text(material.getKey().toString() + " (x" + playerItem.getAmount() + ")")
                        .color(NamedTextColor.WHITE)));

        if (canSell && sellQuote != null && sellQuote.available()) {
            lines.add(lineLabel("最終判定：", NamedTextColor.GRAY)
                    .append(Component.text("可收購", NamedTextColor.GREEN).decoration(TextDecoration.BOLD, true))
                    .append(Component.text(" (實際單價 " + manager.getEconomy().format(sellQuote.price()) + ")",
                            NamedTextColor.YELLOW)));
            lines.add(lineLabel("價格明細：", NamedTextColor.GRAY)
                    .append(Component.text("定價 " + manager.getEconomy().format(sellQuote.fixedPrice())
                            + " | 影響：" + com.avery.shop.pricing.PriceBreakdownFormatter.formatFactorsInlineDefault(sellQuote)
                            + " → 實際 " + manager.getEconomy().format(sellQuote.price()),
                            NamedTextColor.AQUA)));
        } else {
            String reason = resolveRejectReason(resolvedOpt.orElse(null), candidates, canSell, sellQuote != null && sellQuote.available());
            lines.add(lineLabel("最終判定：", NamedTextColor.GRAY)
                    .append(Component.text("不可收購", NamedTextColor.RED).decoration(TextDecoration.BOLD, true))
                    .append(Component.text(" — " + reason, NamedTextColor.LIGHT_PURPLE)));
        }

        // 2. 商店設定狀態
        appendShopStatus(lines, resolvedOpt.orElse(null), candidates, shopConfig);

        // 3. 已忽略 Data Components 清單
        var configuredIgnored = DataComponentFilter.getConfiguredKeys();
        var ignoredTypes = DataComponentFilter.getIgnoredTypes();
        lines.add(Component.text("── Data Components 比對 ──").color(NamedTextColor.GOLD));
        lines.add(lineLabel("config 忽略清單 (" + configuredIgnored.size() + ")：", NamedTextColor.GRAY)
                .append(Component.text(configuredIgnored.isEmpty() ? "(無)" : String.join(", ", configuredIgnored),
                        configuredIgnored.isEmpty() ? NamedTextColor.DARK_GRAY : NamedTextColor.AQUA)));
        if (usingFallbackTemplate) {
            lines.add(Component.text("  (商店無此材質設定，以下改與純原版 " + material.getKey() + " 比對)")
                    .color(NamedTextColor.DARK_GRAY));
        }

        appendDataComponentDiffs(lines, playerItem, systemTemplate, ignoredTypes);

        // 4. normalizeBase / hasExtraOverriddenData / fingerprint / bytes
        appendSerializationChecks(lines, playerItem, systemTemplate, ignoredTypes);

        lines.add(Component.text("═══════════════════════════════").color(NamedTextColor.AQUA));

        boolean logConsole = manager.getPlugin().getConfig().getBoolean("item-matching.debug-log-console", false);
        var plainSerializer = PlainTextComponentSerializer.plainText();
        for (var line : lines) {
            player.sendMessage(line);
            if (logConsole) {
                manager.getPlugin().getLogger().info("[SellDebug:" + player.getName() + "] "
                        + plainSerializer.serialize(line));
            }
        }
    }

    private static ItemStack selectSystemTemplate(ResolvedShopItem resolved,
                                                  List<ShopConfigService.MaterialCandidate> candidates,
                                                  Material material) {
        if (resolved != null && resolved.entry() != null && resolved.entry().getTemplate() != null) {
            return resolved.entry().getTemplate();
        }
        for (var candidate : candidates) {
            if (candidate.entry() != null && candidate.entry().getTemplate() != null) {
                return candidate.entry().getTemplate();
            }
        }
        return new ItemStack(material, 1);
    }

    private static String resolveRejectReason(ResolvedShopItem resolved,
                                              List<ShopConfigService.MaterialCandidate> candidates,
                                              boolean canSell,
                                              boolean quoteAvailable) {
        if (resolved != null) {
            if (!canSell) {
                return "TradeMode 不允許收購";
            }
            if (!quoteAvailable) {
                return "無有效收購報價 (quote 不可用)";
            }
            return "未知原因";
        }
        if (candidates.isEmpty()) {
            return "未在任何商店分類中找到此材質";
        }
        boolean anyVisible = false;
        boolean anyItemEnabled = false;
        for (var c : candidates) {
            if (c.categoryEnabled() && c.categoryVisible()) {
                anyVisible = true;
            }
            if (c.setting().isEnabled()) {
                anyItemEnabled = true;
            }
        }
        if (!anyVisible) {
            return "同材質所在分類未啟用或不可見";
        }
        if (!anyItemEnabled) {
            return "同材質商品在 items.yml 中為 disabled";
        }
        return "與商店範本比對不一致 (NBT / Data Components 不符)";
    }

    private static void appendShopStatus(List<Component> lines,
                                         ResolvedShopItem resolved,
                                         List<ShopConfigService.MaterialCandidate> candidates,
                                         ShopConfigService shopConfig) {
        lines.add(Component.text("── 商店設定狀態 ──").color(NamedTextColor.GOLD));
        if (resolved != null) {
            var key = resolved.entry().getKey();
            var mode = shopConfig.getItemTradeMode(key);
            lines.add(lineLabel("命中商店鍵：", NamedTextColor.GRAY)
                    .append(Component.text(key, NamedTextColor.WHITE)));
            lines.add(lineLabel("所屬分類：", NamedTextColor.GRAY)
                    .append(Component.text(resolved.categoryId(), NamedTextColor.WHITE))
                    .append(Component.text(" | 啟用: " + resolved.setting().isEnabled(), NamedTextColor.GREEN))
                    .append(Component.text(" | TradeMode: " + mode.name(),
                            mode.allowsSell() ? NamedTextColor.GREEN : NamedTextColor.RED)));
            return;
        }

        lines.add(lineLabel("同材質候選數：", NamedTextColor.GRAY)
                .append(Component.text(String.valueOf(candidates.size()),
                        candidates.isEmpty() ? NamedTextColor.RED : NamedTextColor.YELLOW)));
        int limit = Math.min(candidates.size(), MAX_CANDIDATES_SHOWN);
        for (int i = 0; i < limit; i++) {
            var c = candidates.get(i);
            String state = "分類=" + c.categoryId()
                    + "(可見:" + c.categoryVisible() + ")"
                    + " 商品啟用:" + c.setting().isEnabled()
                    + " Mode:" + c.effectiveTradeMode().name();
            lines.add(Component.text("  • " + state, NamedTextColor.YELLOW));
            lines.add(Component.text("    key=" + c.setting().getCatalogKey(), NamedTextColor.DARK_GRAY));
        }
        if (candidates.size() > limit) {
            lines.add(Component.text("  ... 其餘 " + (candidates.size() - limit) + " 項已省略",
                    NamedTextColor.DARK_GRAY));
        }
    }

    private static void appendDataComponentDiffs(List<Component> lines,
                                                 ItemStack playerItem,
                                                 ItemStack systemTemplate,
                                                 Set<DataComponentType> ignoredTypes) {
        Map<DataComponentType, String> playerOverridden = collectOverriddenComponents(playerItem);
        Map<DataComponentType, String> systemOverridden = collectOverriddenComponents(systemTemplate);

        Set<DataComponentType> allTypes = new LinkedHashSet<>();
        allTypes.addAll(playerOverridden.keySet());
        allTypes.addAll(systemOverridden.keySet());

        if (allTypes.isEmpty()) {
            lines.add(Component.text("  (兩邊皆無任何覆寫的 Data Components)", NamedTextColor.GREEN));
            return;
        }

        for (DataComponentType type : allTypes) {
            String keyName = formatComponentKey(type);
            boolean pHas = playerOverridden.containsKey(type);
            boolean sHas = systemOverridden.containsKey(type);
            String pVal = playerOverridden.get(type);
            String sVal = systemOverridden.get(type);
            boolean isIgnored = ignoredTypes.contains(type);

            ComponentDiffStatus status = classifyDiff(isIgnored, pHas, sHas, pVal, sVal);
            switch (status) {
                case IGNORED -> lines.add(Component.text("  [已忽略] ", NamedTextColor.AQUA)
                        .append(Component.text(keyName, NamedTextColor.WHITE))
                        .append(Component.text(" (玩家=" + (pHas ? pVal : "預設") + ", 系統=" + (sHas ? sVal : "預設") + ")",
                                NamedTextColor.DARK_GRAY)));
                case SAME -> lines.add(Component.text("  [相同] ", NamedTextColor.GREEN)
                        .append(Component.text(keyName, NamedTextColor.WHITE))
                        .append(Component.text(" = " + pVal, NamedTextColor.GRAY)));
                case DIFFERENT -> lines.add(Component.text("  [不同] ", NamedTextColor.RED)
                        .append(Component.text(keyName, NamedTextColor.WHITE))
                        .append(Component.text(" 玩家=" + pVal + " | 系統=" + sVal, NamedTextColor.YELLOW)));
                case PLAYER_ONLY -> lines.add(Component.text("  [僅玩家有] ", NamedTextColor.GOLD)
                        .append(Component.text(keyName, NamedTextColor.WHITE))
                        .append(Component.text(" = " + pVal, NamedTextColor.YELLOW)));
                case SYSTEM_ONLY -> lines.add(Component.text("  [僅系統有] ", NamedTextColor.LIGHT_PURPLE)
                        .append(Component.text(keyName, NamedTextColor.WHITE))
                        .append(Component.text(" = " + sVal, NamedTextColor.YELLOW)));
            }
        }
    }

    private static void appendSerializationChecks(List<Component> lines,
                                                  ItemStack playerItem,
                                                  ItemStack systemTemplate,
                                                  Set<DataComponentType> ignoredTypes) {
        ItemStack onePlayer = playerItem.clone();
        onePlayer.setAmount(1);
        ItemStack stripped = DataComponentFilter.stripIgnored(onePlayer);
        boolean hasExtra = DataComponentFilter.hasExtraOverriddenData(stripped, ignoredTypes);

        ItemStack normPlayerBase = ItemMatcher.normalizeBase(playerItem);
        ItemStack normSystemBase = ItemMatcher.normalizeBase(systemTemplate);
        ItemStack normPlayerTrade = ItemMatcher.normalizeForTrade(playerItem);
        ItemStack normSystemTrade = ItemMatcher.normalizeForTrade(systemTemplate);

        String fpPlayer = ItemMatcher.fingerprint(playerItem);
        String fpSystem = ItemMatcher.fingerprint(systemTemplate);
        boolean fpMatch = fpPlayer.equals(fpSystem);
        boolean tradeMatch = ItemMatcher.matchesForTrade(playerItem, systemTemplate);

        int rawPlayerBytes = safeByteLength(onePlayer);
        int rawSystemBytes = safeByteLength(systemTemplate);
        int basePlayerBytes = safeByteLength(normPlayerBase);
        int baseSystemBytes = safeByteLength(normSystemBase);
        int tradePlayerBytes = safeByteLength(normPlayerTrade);
        int tradeSystemBytes = safeByteLength(normSystemTrade);

        boolean baseSerializedEq = ItemStackUtil.serialize(normPlayerBase).equals(ItemStackUtil.serialize(normSystemBase));
        boolean tradeSerializedEq = ItemStackUtil.serialize(normPlayerTrade).equals(ItemStackUtil.serialize(normSystemTrade));

        lines.add(Component.text("── 正規化與位元組檢查 ──").color(NamedTextColor.GOLD));
        lines.add(lineLabel("hasExtraOverriddenData：", NamedTextColor.GRAY)
                .append(Component.text(String.valueOf(hasExtra),
                        hasExtra ? NamedTextColor.RED : NamedTextColor.GREEN)));
        lines.add(lineLabel("matchesForTrade：", NamedTextColor.GRAY)
                .append(Component.text(String.valueOf(tradeMatch),
                        tradeMatch ? NamedTextColor.GREEN : NamedTextColor.RED)));
        lines.add(lineLabel("fingerprint 一致：", NamedTextColor.GRAY)
                .append(Component.text(String.valueOf(fpMatch),
                        fpMatch ? NamedTextColor.GREEN : NamedTextColor.RED)));
        if (!fpMatch) {
            lines.add(Component.text("  玩家 fp: " + truncate(fpPlayer, MAX_VALUE_LENGTH), NamedTextColor.DARK_GRAY));
            lines.add(Component.text("  系統 fp: " + truncate(fpSystem, MAX_VALUE_LENGTH), NamedTextColor.DARK_GRAY));
        }
        lines.add(lineLabel("bytes (原始 x1)：", NamedTextColor.GRAY)
                .append(Component.text("玩家 " + rawPlayerBytes + "B vs 系統 " + rawSystemBytes + "B",
                        rawPlayerBytes == rawSystemBytes ? NamedTextColor.GREEN : NamedTextColor.YELLOW)));
        lines.add(lineLabel("bytes (normalizeBase)：", NamedTextColor.GRAY)
                .append(Component.text("玩家 " + basePlayerBytes + "B vs 系統 " + baseSystemBytes + "B (" + (baseSerializedEq ? "一致" : "不一致") + ")",
                        baseSerializedEq ? NamedTextColor.GREEN : NamedTextColor.RED)));
        lines.add(lineLabel("bytes (normalizeForTrade)：", NamedTextColor.GRAY)
                .append(Component.text("玩家 " + tradePlayerBytes + "B vs 系統 " + tradeSystemBytes + "B (" + (tradeSerializedEq ? "一致" : "不一致") + ")",
                        tradeSerializedEq ? NamedTextColor.GREEN : NamedTextColor.RED)));
    }

    public static ComponentDiffStatus classifyDiff(boolean isIgnored,
                                                   boolean playerHas,
                                                   boolean systemHas,
                                                   String playerVal,
                                                   String systemVal) {
        if (isIgnored) {
            return ComponentDiffStatus.IGNORED;
        }
        if (playerHas && systemHas) {
            return Objects.equals(playerVal, systemVal)
                    ? ComponentDiffStatus.SAME
                    : ComponentDiffStatus.DIFFERENT;
        }
        if (playerHas) {
            return ComponentDiffStatus.PLAYER_ONLY;
        }
        return ComponentDiffStatus.SYSTEM_ONLY;
    }

    public static String truncate(String value, int maxLen) {
        if (value == null) return "null";
        if (maxLen <= 0 || value.length() <= maxLen) return value;
        return value.substring(0, maxLen) + "...";
    }

    private static Map<DataComponentType, String> collectOverriddenComponents(ItemStack item) {
        Map<DataComponentType, String> result = new LinkedHashMap<>();
        if (item == null || item.getType().isAir()) {
            return result;
        }
        for (DataComponentType type : item.getDataTypes()) {
            if (!item.isDataOverridden(type)) {
                continue;
            }
            result.put(type, readComponentValue(item, type));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static String readComponentValue(ItemStack item, DataComponentType type) {
        try {
            if (type instanceof DataComponentType.Valued<?> valued) {
                Object val = item.getData((DataComponentType.Valued<Object>) valued);
                return truncate(String.valueOf(val), MAX_VALUE_LENGTH);
            }
            return "(flag)";
        } catch (Throwable t) {
            return "(讀取失敗: " + t.getClass().getSimpleName() + ")";
        }
    }

    private static String formatComponentKey(DataComponentType type) {
        var key = Registry.DATA_COMPONENT_TYPE.getKey(type);
        return key != null ? key.toString() : String.valueOf(type);
    }

    private static int safeByteLength(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return 0;
        }
        try {
            return item.serializeAsBytes().length;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static Component lineLabel(String text, NamedTextColor color) {
        return Component.text(text).color(color).decoration(TextDecoration.ITALIC, false);
    }
}
