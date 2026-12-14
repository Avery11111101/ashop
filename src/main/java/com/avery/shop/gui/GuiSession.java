package com.avery.shop.gui;

import com.avery.shop.shop.ShopManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * GUI 狀態管理
 */
public final class GuiSession {

    public enum ViewType {
        MAIN, CATEGORY, ALL_ITEMS, SEARCH, LISTINGS, SELL_TO_SYSTEM, SELLABLE_ITEMS, BUY_QUANTITY, BUY_CONFIRM,
        ADMIN_ITEM_EDIT, ADMIN_CATEGORY_EDIT, ADMIN_SETTINGS, ADMIN_ADD_ITEM
    }

    private final Player player;
    private ViewType viewType = ViewType.MAIN;
    private ShopInventoryHolder shopHolder;
    private boolean sellConfirming;
    private boolean pendingShopNavigation;
    private String pendingCatalogKey;
    private int pendingBuyAmount = 1;
    private ViewType returnViewType;
    private int packCategorySlot = -1;
    private String categoryId;
    private String searchQuery;
    private int page;
    private UUID pendingListingId;
    private boolean catalogBrowse;
    private final Map<Integer, UUID> slotListingMap = new HashMap<>();
    private final Map<Integer, String> slotCatalogMap = new HashMap<>();
    private final Map<Integer, String> slotSubcategoryMap = new HashMap<>();
    private final Map<Integer, String> slotAdminConfigMap = new HashMap<>();

    public GuiSession(Player player) {
        this.player = player;
    }

    public Player getPlayer() {
        return player;
    }

    public ViewType getViewType() {
        return viewType;
    }

    public void setViewType(ViewType viewType) {
        this.viewType = viewType;
    }

    public String getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(String categoryId) {
        this.categoryId = categoryId;
    }

    public String getSearchQuery() {
        return searchQuery;
    }

    public void setSearchQuery(String searchQuery) {
        this.searchQuery = searchQuery;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public UUID getPendingListingId() {
        return pendingListingId;
    }

    public void setPendingListingId(UUID pendingListingId) {
        this.pendingListingId = pendingListingId;
    }

    public Map<Integer, UUID> getSlotListingMap() {
        return slotListingMap;
    }

    public void clearSlotMap() {
        slotListingMap.clear();
        slotCatalogMap.clear();
        slotSubcategoryMap.clear();
        slotAdminConfigMap.clear();
        packCategorySlot = -1;
    }

    public boolean isCatalogBrowse() {
        return catalogBrowse;
    }

    public void setCatalogBrowse(boolean catalogBrowse) {
        this.catalogBrowse = catalogBrowse;
    }

    public Map<Integer, String> getSlotCatalogMap() {
        return slotCatalogMap;
    }

    public Map<Integer, String> getSlotSubcategoryMap() {
        return slotSubcategoryMap;
    }

    public Map<Integer, String> getSlotAdminConfigMap() {
        return slotAdminConfigMap;
    }

    public ShopInventoryHolder getShopHolder() {
        return shopHolder;
    }

    public void setShopHolder(ShopInventoryHolder shopHolder) {
        this.shopHolder = shopHolder;
    }

    public boolean isSellConfirming() {
        return sellConfirming;
    }

    public void setSellConfirming(boolean sellConfirming) {
        this.sellConfirming = sellConfirming;
    }

    public boolean isPendingShopNavigation() {
        return pendingShopNavigation;
    }

    public void setPendingShopNavigation(boolean pendingShopNavigation) {
        this.pendingShopNavigation = pendingShopNavigation;
    }

    public String getPendingCatalogKey() {
        return pendingCatalogKey;
    }

    public void setPendingCatalogKey(String pendingCatalogKey) {
        this.pendingCatalogKey = pendingCatalogKey;
    }

    public int getPendingBuyAmount() {
        return pendingBuyAmount;
    }

    public void setPendingBuyAmount(int pendingBuyAmount) {
        this.pendingBuyAmount = Math.max(1, pendingBuyAmount);
    }

    public int getPackCategorySlot() {
        return packCategorySlot;
    }

    public void setPackCategorySlot(int packCategorySlot) {
        this.packCategorySlot = packCategorySlot;
    }

    public ViewType getReturnViewType() {
        return returnViewType;
    }

    public void setReturnViewType(ViewType returnViewType) {
        this.returnViewType = returnViewType;
    }

    private double adminAddPrice = 10.0;
    private com.avery.shop.shop.TradeMode adminAddTradeMode = com.avery.shop.shop.TradeMode.BOTH;

    public double getAdminAddPrice() {
        return adminAddPrice;
    }

    public void setAdminAddPrice(double adminAddPrice) {
        this.adminAddPrice = Math.max(0.01, adminAddPrice);
    }

    public com.avery.shop.shop.TradeMode getAdminAddTradeMode() {
        return adminAddTradeMode;
    }

    public void setAdminAddTradeMode(com.avery.shop.shop.TradeMode adminAddTradeMode) {
        this.adminAddTradeMode = adminAddTradeMode != null ? adminAddTradeMode : com.avery.shop.shop.TradeMode.BOTH;
    }

    private ItemStack pendingCustomItem;

    public ItemStack getPendingCustomItem() {
        return pendingCustomItem;
    }

    public void setPendingCustomItem(ItemStack pendingCustomItem) {
        this.pendingCustomItem = pendingCustomItem;
    }

    public boolean isInShopGui() {
        return shopHolder != null
                && player.getOpenInventory().getTopInventory().getHolder() == shopHolder;
    }
}
