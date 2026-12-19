package com.avery.shop.shop;

import com.avery.shop.catalog.ItemCategory;
import org.bukkit.Material;

public class ShopLayoutResolverTest {
    public static void main(String[] args) {
        // 路徑映射驗證
        assertEq("weapons/melee/swords", ShopLayoutResolver.resolveShopPath(ItemCategory.WEAPONS, Material.DIAMOND_SWORD), "diamond sword");
        assertEq("weapons/ranged", ShopLayoutResolver.resolveShopPath(ItemCategory.WEAPONS, Material.BOW), "bow");
        assertEq("weapons/special", ShopLayoutResolver.resolveShopPath(ItemCategory.WEAPONS, Material.TRIDENT), "trident");

        assertEq("building_materials/logs", ShopLayoutResolver.resolveShopPath(ItemCategory.LOGS, Material.OAK_LOG), "oak log");
        assertEq("building_materials/stones", ShopLayoutResolver.resolveShopPath(ItemCategory.STONES, Material.STONE), "stone");

        assertEq("functional", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.CRAFTING_TABLE), "crafting table");
        assertEq("natural/leaves", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.OAK_LEAVES), "oak leaves");
        assertEq("natural/saplings", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.OAK_SAPLING), "oak sapling");
        assertEq("natural/flowers", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.POPPY), "poppy");
        assertEq("natural/terrain", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.DIRT), "dirt");
        assertEq("blocks/wood", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.OAK_PLANKS), "oak planks");
        assertEq("blocks/stone", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.STONE_BRICKS), "stone bricks");
        assertEq("blocks/copper", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.COPPER_BLOCK), "copper block");
        assertEq("blocks/dyed/wool", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.WHITE_WOOL), "white wool");
        assertEq("blocks/nether", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.CRIMSON_NYLIUM), "crimson nylium");
        assertEq("blocks/end", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.DRAGON_EGG), "dragon egg");
        assertEq("blocks/other", ShopLayoutResolver.resolveShopPath(ItemCategory.BLOCKS, Material.CAKE), "cake");

        assertEq("crops/harvest", ShopLayoutResolver.resolveShopPath(ItemCategory.CROPS, Material.WHEAT), "wheat");
        assertEq("food/raw_meat", ShopLayoutResolver.resolveShopPath(ItemCategory.RAW_MEAT, Material.BEEF), "beef");
        assertEq("food/cooked", ShopLayoutResolver.resolveShopPath(ItemCategory.FOOD, Material.COOKED_BEEF), "cooked beef");
        assertEq("food/snacks", ShopLayoutResolver.resolveShopPath(ItemCategory.FOOD, Material.COOKIE), "cookie");

        assertEq("potions/brewing", ShopLayoutResolver.resolveShopPath(ItemCategory.MISC, Material.BLAZE_POWDER), "blaze powder");
        assertEq("materials/crafting", ShopLayoutResolver.resolveShopPath(ItemCategory.MISC, Material.IRON_INGOT), "iron ingot");
        assertEq("misc/other", ShopLayoutResolver.resolveShopPath(ItemCategory.MISC, Material.STICK), "stick");
        assertEq("enchanted_books/books", ShopLayoutResolver.resolveShopPath(ItemCategory.ENCHANTED_BOOKS, Material.ENCHANTED_BOOK), "enchanted book");

        // 交易模式規則驗證（僅未加工基礎物資開放收購）
        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.LOGS, Material.OAK_LOG), "oak log sellable");
        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.LOGS, Material.CRIMSON_STEM), "crimson stem sellable");
        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.LOGS, Material.WARPED_HYPHAE), "warped hyphae sellable");
        assertEq(TradeMode.BUY_ONLY, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.LOGS, Material.OAK_WOOD), "oak wood buy-only");
        assertEq(TradeMode.BUY_ONLY, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.LOGS, Material.STRIPPED_OAK_LOG), "stripped oak log buy-only");
        assertEq(TradeMode.BUY_ONLY, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.LOGS, Material.STRIPPED_CRIMSON_HYPHAE), "stripped crimson hyphae buy-only");

        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.CROPS, Material.WHEAT), "wheat sellable");
        assertEq(TradeMode.BUY_ONLY, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.CROPS, Material.GOLDEN_APPLE), "golden apple buy-only");
        assertEq(TradeMode.BUY_ONLY, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.CROPS, Material.ENCHANTED_GOLDEN_APPLE), "enchanted golden apple buy-only");
        assertEq(TradeMode.BUY_ONLY, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.CROPS, Material.HAY_BLOCK), "hay block buy-only");

        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.MINERALS, Material.RAW_IRON), "raw iron sellable");
        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.STONES, Material.STONE), "stone sellable");
        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.RAW_MEAT, Material.BEEF), "beef sellable");
        assertEq(TradeMode.BUY_ONLY, ShopLayoutResolver.defaultTradeModeForItem(ItemCategory.WEAPONS, Material.DIAMOND_SWORD), "sword buy-only");

        // 容器交易模式驗證
        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForShopPath("building_materials/logs"), "logs path");
        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForShopPath("building_materials/stones"), "stones path");
        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForShopPath("minerals/silk_touch"), "silk touch path");
        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForShopPath("minerals/non_silk_touch"), "non silk touch path");
        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForShopPath("crops/harvest"), "crops harvest path");
        assertEq(TradeMode.BOTH, ShopLayoutResolver.defaultTradeModeForShopPath("food/raw_meat"), "raw meat path");
        assertEq(TradeMode.BUY_ONLY, ShopLayoutResolver.defaultTradeModeForShopPath("food"), "food container");
        assertEq(TradeMode.BUY_ONLY, ShopLayoutResolver.defaultTradeModeForShopPath("building_materials"), "building_materials container");

        System.out.println("ALL ShopLayoutResolverTest PASSED!");
    }

    private static void assertEq(Object expected, Object actual, String label) {
        if (!expected.equals(actual)) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }
}
