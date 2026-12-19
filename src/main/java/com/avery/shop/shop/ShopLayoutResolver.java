package com.avery.shop.shop;

import com.avery.shop.catalog.CatalogEntry;
import com.avery.shop.catalog.ItemCategory;
import org.bukkit.Material;

/**
 * 依規則將目錄物品對應到新的商店資料夾階層、圖示、排序與預設交易模式。
 * 不使用逐項物品字典，全部依 ItemCategory、子分類路徑與材質命名規則動態判定。
 */
public final class ShopLayoutResolver {

    private ShopLayoutResolver() {}

    /**
     * 將目錄物品解析為完整商店分類路徑（相對於 shop/，如 building_materials/logs、weapons/melee/swords）
     */
    public static String resolveShopPath(ItemCategory category, CatalogEntry entry) {
        if (entry == null || entry.getTemplate() == null) {
            return resolveShopPath(category, (Material) null);
        }
        return resolveShopPath(category, entry.getTemplate().getType());
    }

    public static String resolveShopPath(ItemCategory category, Material material) {
        if (category == null) return "misc/other";
        var sub = ShopSubcategoryResolver.resolve(category, material);
        return switch (category) {
            case WEAPONS -> switch (sub) {
                case "swords" -> "weapons/melee/swords";
                case "ranged" -> "weapons/ranged";
                default -> "weapons/special";
            };
            case ARMOR -> "armor/" + sub;
            case TOOLS -> "tools/" + sub;
            case LOGS -> "building_materials/logs";
            case STONES -> "building_materials/stones";
            case BLOCKS -> {
                if ("functional".equals(sub)) yield "functional";
                if (sub.startsWith("natural/")) yield sub;
                if (sub.startsWith("building/")) yield "blocks/" + sub.substring("building/".length());
                yield "blocks/" + sub;
            }
            case MINERALS -> "minerals/" + sub;
            case CROPS -> "crops/harvest";
            case RAW_MEAT -> "food/raw_meat";
            case FOOD -> "food/" + sub;
            case POTIONS -> "potions/" + sub;
            case ENCHANTED_BOOKS -> "enchanted_books/books";
            case REDSTONE -> "redstone/" + sub;
            case TRANSPORT -> "transport/" + sub;
            case DECORATIONS -> "decorations/" + sub;
            case SPAWN_EGGS -> "spawn_eggs/" + sub;
            case MISC -> switch (sub) {
                case "brewing" -> "potions/brewing";
                case "materials" -> "materials/crafting";
                default -> "misc/other";
            };
        };
    }

    /**
     * 依商店分類路徑決定該節點預設交易模式
     */
    public static TradeMode defaultTradeModeForShopPath(String shopPath) {
        if (shopPath == null) return TradeMode.BUY_ONLY;
        return switch (shopPath) {
            case "building_materials/logs",
                 "building_materials/stones",
                 "minerals/silk_touch",
                 "minerals/non_silk_touch",
                 "crops/harvest",
                 "food/raw_meat" -> TradeMode.BOTH;
            default -> TradeMode.BUY_ONLY;
        };
    }

    /**
     * 依規則決定單一商品的預設交易模式（僅開放未加工之基礎物資收購）
     */
    public static TradeMode defaultTradeModeForItem(ItemCategory category, Material material) {
        if (category == null || material == null) return TradeMode.BUY_ONLY;
        var name = material.name();
        return switch (category) {
            case MINERALS, STONES, RAW_MEAT -> TradeMode.BOTH;
            case LOGS -> {
                // 僅開放未加工原木、菌柄、菌絲木；排除去皮（STRIPPED_*）與六面木塊（*_WOOD）
                boolean unprocessed = !name.startsWith("STRIPPED_")
                        && (name.endsWith("_LOG") || name.endsWith("_STEM") || name.endsWith("_HYPHAE"));
                yield unprocessed ? TradeMode.BOTH : TradeMode.BUY_ONLY;
            }
            case CROPS -> {
                // 排除加工或合成高價農產品（金蘋果、附魔金蘋果、乾草捆）
                boolean rawCrop = material != Material.GOLDEN_APPLE
                        && material != Material.ENCHANTED_GOLDEN_APPLE
                        && material != Material.HAY_BLOCK;
                yield rawCrop ? TradeMode.BOTH : TradeMode.BUY_ONLY;
            }
            default -> TradeMode.BUY_ONLY;
        };
    }

    /**
     * 依完整商店分類路徑決定圖示
     */
    public static Material iconFor(String fullPath) {
        if (fullPath == null || fullPath.isBlank()) return Material.CHEST;
        return switch (fullPath) {
            // 頂層分類
            case "weapons" -> Material.IRON_SWORD;
            case "armor" -> Material.IRON_CHESTPLATE;
            case "tools" -> Material.IRON_PICKAXE;
            case "building_materials" -> Material.OAK_LOG;
            case "blocks" -> Material.BRICKS;
            case "functional" -> Material.FURNACE;
            case "natural" -> Material.GRASS_BLOCK;
            case "minerals" -> Material.RAW_IRON;
            case "crops" -> Material.WHEAT;
            case "food" -> Material.COOKED_BEEF;
            case "potions" -> Material.POTION;
            case "enchanted_books" -> Material.ENCHANTED_BOOK;
            case "redstone" -> Material.REDSTONE;
            case "transport" -> Material.MINECART;
            case "decorations" -> Material.FLOWER_POT;
            case "materials" -> Material.IRON_INGOT;
            case "misc" -> Material.CHEST;
            case "spawn_eggs" -> Material.ZOMBIE_SPAWN_EGG;
            // 中繼與葉節點
            case "weapons/melee" -> Material.IRON_SWORD;
            case "building_materials/logs" -> Material.OAK_LOG;
            case "building_materials/stones" -> Material.STONE;
            case "crops/harvest" -> Material.WHEAT;
            case "food/raw_meat" -> Material.BEEF;
            case "enchanted_books/books" -> Material.ENCHANTED_BOOK;
            case "materials/crafting" -> Material.IRON_INGOT;
            case "potions/brewing" -> Material.BLAZE_POWDER;
            default -> ShopSubcategoryResolver.iconFor(fullPath);
        };
    }

    /**
     * 依完整商店分類路徑決定排序槽位
     */
    public static int slotOrder(String fullPath) {
        if (fullPath == null) return 999;
        return switch (fullPath) {
            // 頂層分類順序
            case "weapons" -> 0;
            case "armor" -> 1;
            case "tools" -> 2;
            case "building_materials" -> 3;
            case "blocks" -> 4;
            case "functional" -> 5;
            case "natural" -> 6;
            case "minerals" -> 7;
            case "crops" -> 8;
            case "food" -> 9;
            case "potions" -> 10;
            case "enchanted_books" -> 11;
            case "redstone" -> 12;
            case "transport" -> 13;
            case "decorations" -> 14;
            case "materials" -> 15;
            case "misc" -> 16;
            case "spawn_eggs" -> 17;
            // 子分類順序
            case "weapons/melee" -> 0;
            case "weapons/melee/swords" -> 0;
            case "weapons/ranged" -> 1;
            case "weapons/special" -> 2;
            case "building_materials/logs" -> 0;
            case "building_materials/stones" -> 1;
            case "blocks/wood" -> 0;
            case "blocks/stone" -> 1;
            case "blocks/copper" -> 2;
            case "blocks/dyed" -> 3;
            case "blocks/nether" -> 4;
            case "blocks/end" -> 5;
            case "blocks/other" -> 6;
            case "natural/leaves" -> 0;
            case "natural/saplings" -> 1;
            case "natural/flowers" -> 2;
            case "natural/terrain" -> 3;
            case "food/raw_meat" -> 0;
            case "food/cooked" -> 1;
            case "food/snacks" -> 2;
            case "potions/potion" -> 0;
            case "potions/splash" -> 1;
            case "potions/lingering" -> 2;
            case "potions/brewing" -> 3;
            case "crops/harvest" -> 0;
            case "enchanted_books/books" -> 0;
            case "materials/crafting" -> 0;
            case "misc/other" -> 0;
            default -> ShopSubcategoryResolver.slotOrder(fullPath.contains("/")
                    ? fullPath.substring(fullPath.indexOf('/') + 1) : fullPath);
        };
    }
}
