package com.avery.shop.catalog;

import io.papermc.paper.datacomponent.DataComponentType;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.inventory.ItemStack;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Data Components (NBT) 動態解析與過濾器。
 * 依據 config.yml 的 item-matching.ignored-data-components 設定，
 * 在物品比對與指紋計算前還原被指定忽略的覆寫 Data Component。
 */
public final class DataComponentFilter {

    private static volatile Set<DataComponentType> ignoredTypes = Collections.emptySet();
    private static volatile Set<String> configuredKeys = Collections.emptySet();

    private DataComponentFilter() {}

    /**
     * 將設定檔字串正規化為標準 Data Component 鍵值（例如 "max_stack_size" -> "minecraft:max_stack_size"）。
     * 若字串空白或格式不合法則回傳 null。
     */
    public static String normalizeKeyString(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            return null;
        }
        String candidate = trimmed.contains(":") ? trimmed : "minecraft:" + trimmed;
        int colon = candidate.indexOf(':');
        if (colon <= 0 || colon >= candidate.length() - 1 || candidate.indexOf(':', colon + 1) >= 0) {
            return null;
        }
        String namespace = candidate.substring(0, colon);
        String key = candidate.substring(colon + 1);
        if (!isValidNamespace(namespace) || !isValidKey(key)) {
            return null;
        }
        return candidate;
    }

    /**
     * 批次正規化並去重鍵值字串清單（供單元測試與設定載入共用）。
     */
    public static Set<String> normalizeKeyList(Collection<String> rawKeys) {
        if (rawKeys == null || rawKeys.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String raw : rawKeys) {
            String normalized = normalizeKeyString(raw);
            if (normalized != null) {
                result.add(normalized);
            }
        }
        return Collections.unmodifiableSet(result);
    }

    /**
     * 從 config.yml 重新載入忽略的 Data Component 鍵值清單。
     */
    public static void reload(Collection<String> rawKeys, Logger logger) {
        if (rawKeys == null || rawKeys.isEmpty()) {
            ignoredTypes = Collections.emptySet();
            configuredKeys = Collections.emptySet();
            return;
        }

        Set<String> normalized = new LinkedHashSet<>();
        Set<DataComponentType> resolved = new LinkedHashSet<>();
        Registry<DataComponentType> registry = Registry.DATA_COMPONENT_TYPE;

        for (String raw : rawKeys) {
            String keyStr = normalizeKeyString(raw);
            if (keyStr == null) {
                if (logger != null) {
                    logger.warning("忽略無效的 Data Component 鍵值格式: " + raw);
                }
                continue;
            }
            normalized.add(keyStr);

            NamespacedKey key = NamespacedKey.fromString(keyStr);
            DataComponentType type = key != null ? registry.get(key) : null;
            if (type == null) {
                if (logger != null) {
                    logger.warning("找不到指定的 Data Component 鍵值，請確認拼寫是否正確: " + keyStr);
                }
                continue;
            }
            resolved.add(type);
        }

        configuredKeys = Collections.unmodifiableSet(normalized);
        ignoredTypes = resolved.isEmpty() ? Collections.emptySet() : Set.copyOf(resolved);

        if (logger != null && !resolved.isEmpty()) {
            logger.info("已載入 " + resolved.size() + " 項忽略的 Data Components: " + normalized);
        }
    }

    /**
     * 取得目前生效的忽略 Data Component 型別集合。
     */
    public static Set<DataComponentType> getIgnoredTypes() {
        return ignoredTypes;
    }

    /**
     * 取得目前設定檔解析後的標準鍵值字串集合。
     */
    public static Set<String> getConfiguredKeys() {
        return configuredKeys;
    }

    /**
     * 僅供單元測試使用：直接覆寫生效的忽略清單。
     */
    public static void setIgnoredTypesForTest(Set<DataComponentType> types) {
        ignoredTypes = (types == null || types.isEmpty()) ? Collections.emptySet() : Set.copyOf(types);
    }

    /**
     * 回傳已移除所有設定忽略 Data Components 的複本。
     * 若目前未設定任何忽略項目，直接回傳原物件以避免多餘複製。
     */
    public static ItemStack stripIgnored(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return stack;
        }
        Set<DataComponentType> ignored = ignoredTypes;
        if (ignored.isEmpty()) {
            return stack;
        }
        ItemStack copy = stack.clone();
        for (DataComponentType type : ignored) {
            if (copy.isDataOverridden(type)) {
                copy.resetData(type);
            }
        }
        return copy;
    }

    /**
     * 檢查物品是否含有超出指定允許範圍的覆寫 Data Components。
     * 用於判斷藥水/附魔書是否仍可沿用相容的簡短指紋鍵值。
     */
    public static boolean hasExtraOverriddenData(ItemStack stack, Set<DataComponentType> allowedTypes) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        for (DataComponentType type : stack.getDataTypes()) {
            if (allowedTypes.contains(type)) {
                continue;
            }
            if (stack.isDataOverridden(type)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 取得藥水類物品預設允許的基礎 Data Component 集合。
     */
    public static Set<DataComponentType> potionBaseComponents() {
        return Set.of(DataComponentTypes.POTION_CONTENTS);
    }

    /**
     * 取得附魔書預設允許的基礎 Data Component 集合。
     */
    public static Set<DataComponentType> enchantedBookBaseComponents() {
        return Set.of(DataComponentTypes.STORED_ENCHANTMENTS);
    }

    private static boolean isValidNamespace(String ns) {
        for (int i = 0; i < ns.length(); i++) {
            char c = ns.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidKey(String key) {
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.' || c == '/';
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
