package com.avery.shop.catalog;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.PotionMeta;

import java.util.Locale;

/**
 * 統一比對兩個 ItemStack 是否為同一商品（含 NBT / Data Components 過濾規則）。
 * 所有比對與指紋計算皆會先經由 DataComponentFilter 移除設定檔指定忽略的覆寫鍵值。
 */
public final class ItemMatcher {

    private ItemMatcher() {}

    /**
     * 統一比對：忽略數量與 config.yml 指定的 Data Components。
     */
    public static boolean matches(ItemStack a, ItemStack b) {
        if (a == null || b == null) return false;
        if (a.getType() != b.getType()) return false;

        var normalizedA = normalizeBase(a);
        var normalizedB = normalizeBase(b);
        return ItemStackUtil.serialize(normalizedA).equals(ItemStackUtil.serialize(normalizedB));
    }

    /**
     * 交易比對：忽略數量、耐久與 config.yml 指定的 Data Components，用於收購/查價與 shop 設定對照。
     */
    public static boolean matchesForTrade(ItemStack player, ItemStack template) {
        if (player == null || template == null) return false;
        if (player.getType() != template.getType()) return false;

        var normalizedPlayer = normalizeForTrade(player);
        var normalizedTemplate = normalizeForTrade(template);
        return matches(normalizedPlayer, normalizedTemplate);
    }

    /**
     * 基礎正規化：數量設為 1，並移除 config.yml 指定忽略的覆寫 Data Components。
     */
    public static ItemStack normalizeBase(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return stack;
        }
        var copy = stack.clone();
        if (copy.getAmount() != 1) {
            copy.setAmount(1);
        }
        copy = DataComponentFilter.stripIgnored(copy);
        var ignored = DataComponentFilter.getIgnoredTypes();
        if (!ignored.isEmpty() && !DataComponentFilter.hasExtraOverriddenData(copy, ignored)) {
            return new ItemStack(copy.getType(), 1);
        }
        return copy;
    }

    /**
     * 交易用正規化：在基礎正規化之外，額外將 Damageable 耐久歸零。
     */
    public static ItemStack normalizeForTrade(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return stack;
        }
        var copy = normalizeBase(stack);
        if (copy == stack) {
            copy = stack.clone();
        }
        var meta = copy.getItemMeta();
        if (meta instanceof Damageable damageable && damageable.getDamage() != 0) {
            damageable.setDamage(0);
            copy.setItemMeta(damageable);
        }
        return copy;
    }

    /**
     * 產生商品唯一指紋。
     * 先執行基礎正規化（移除忽略的 Data Components）；
     * 若藥水/附魔書僅含標準基礎組件（無額外未忽略的覆寫資料），沿用既有簡短鍵值以相容舊資料。
     */
    public static String fingerprint(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return "air";
        var normalized = normalizeBase(stack);
        var sb = new StringBuilder(normalized.getType().name());

        var meta = normalized.getItemMeta();
        if (meta instanceof PotionMeta pm
                && pm.getBasePotionType() != null
                && !pm.hasCustomEffects()
                && !DataComponentFilter.hasExtraOverriddenData(normalized, DataComponentFilter.potionBaseComponents())) {
            sb.append(":potion:").append(pm.getBasePotionType().name());
        } else if (meta instanceof EnchantmentStorageMeta esm
                && !esm.getStoredEnchants().isEmpty()
                && !DataComponentFilter.hasExtraOverriddenData(normalized, DataComponentFilter.enchantedBookBaseComponents())) {
            esm.getStoredEnchants().entrySet().stream()
                    .sorted((e1, e2) -> e1.getKey().getKey().compareTo(e2.getKey().getKey()))
                    .forEach(e -> sb.append(":ench:").append(e.getKey().getKey()).append(":").append(e.getValue()));
        } else {
            sb.append(":bytes:").append(ItemStackUtil.serialize(normalized));
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }
}
