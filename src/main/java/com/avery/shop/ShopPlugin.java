package com.avery.shop;

import com.avery.shop.catalog.ItemCatalog;
import com.avery.shop.command.LangCommand;
import com.avery.shop.command.ShopCommand;
import com.avery.shop.discord.DiscordReportScheduler;
import com.avery.shop.discord.DiscordService;
import com.avery.shop.economy.EconomyService;
import com.avery.shop.gui.GuiListener;
import com.avery.shop.integration.ACheckInBridge;
import com.avery.shop.locale.LocaleService;
import com.avery.shop.pricing.DynamicPricingService;
import com.avery.shop.report.ReportService;
import com.avery.shop.shop.AsyncSaveService;
import com.avery.shop.shop.PlayerSettingsService;
import com.avery.shop.shop.ShopAdminService;
import com.avery.shop.shop.ShopConfigService;
import com.avery.shop.shop.ShopManager;
import com.avery.shop.config.ConfigMigrationService;
import com.avery.shop.update.UpdateListener;
import com.avery.shop.update.UpdateService;
import com.avery.shop.util.DiscordWebhookService;
import org.bukkit.plugin.java.JavaPlugin;

public final class ShopPlugin extends JavaPlugin {

    private LocaleService localeService;
    private ItemCatalog itemCatalog;
    private ShopManager shopManager;
    private ShopConfigService shopConfigService;
    private ShopAdminService shopAdminService;
    private EconomyService economyService;
    private DynamicPricingService pricingService;
    private DiscordWebhookService discordWebhookService;
    private DiscordService discordService;
    private ReportService reportService;
    private DiscordReportScheduler reportScheduler;
    private ConfigMigrationService configMigrationService;
    private UpdateService updateService;
    private ACheckInBridge aCheckInBridge;
    private PlayerSettingsService playerSettingsService;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        configMigrationService = new ConfigMigrationService(this);
        configMigrationService.migrateIfNeeded();
        reloadConfig();
        com.avery.shop.catalog.DataComponentFilter.reload(
                getConfig().getStringList("item-matching.ignored-data-components"), getLogger());

        localeService = new LocaleService(this);
        localeService.load();

        reportService = new ReportService(this);
        reportService.load();

        itemCatalog = new ItemCatalog(this, localeService);
        itemCatalog.build();

        economyService = new EconomyService(this);
        economyService.setup();

        pricingService = new DynamicPricingService(this, itemCatalog);
        pricingService.load();

        shopConfigService = new ShopConfigService(this);
        shopConfigService.load(itemCatalog);
        var seedResult = shopConfigService.seedDefaultsIfEmpty(itemCatalog);
        if (seedResult != null) {
            getLogger().info("首次啟動已建立預設商店：" + seedResult.categories() + " 個節點、"
                    + seedResult.items() + " 項物品");
        }
        shopAdminService = new ShopAdminService(this, shopConfigService);
        playerSettingsService = new PlayerSettingsService(this);
        playerSettingsService.load();
        aCheckInBridge = new ACheckInBridge(this);

        discordWebhookService = new DiscordWebhookService(this);
        try {
            discordService = new DiscordService(this);
            discordService.start();
        } catch (Throwable t) {
            getLogger().warning("Discord 線上商店服務啟動跳過或異常: " + t.getMessage());
        }

        if (discordService != null && discordService.getReportBuilder() != null) {
            reportScheduler = new DiscordReportScheduler(this, reportService, discordService.getReportBuilder());
            reportScheduler.start();
        }

        shopManager = new ShopManager(this, itemCatalog, economyService, pricingService, shopConfigService);
        var asyncSave = new AsyncSaveService(this, shopManager);
        shopManager.bindAsyncSave(asyncSave);
        shopManager.load();

        var guiListener = new GuiListener(shopManager);
        shopManager.bindGuiListener(guiListener);
        getServer().getPluginManager().registerEvents(guiListener, this);

        var command = new ShopCommand(this, shopManager, itemCatalog);
        command.setGuiListener(guiListener);
        getCommand("shop").setExecutor(command);
        getCommand("shop").setTabCompleter(command);

        var langCommand = new LangCommand(this, localeService);
        getCommand("lang").setExecutor(langCommand);
        getCommand("lang").setTabCompleter(langCommand);

        updateService = new UpdateService(this);
        getServer().getPluginManager().registerEvents(new UpdateListener(this, updateService), this);
        updateService.handleStartupCheck();

        if (!aCheckInBridge.isAvailable()
                && getConfig().getBoolean("integration.acheckin.notify-missing", true)) {
            getLogger().info("[整合引導] 未偵測到 acheckin 插件。安裝後可解鎖「主面板禮包商店連動」與「每日簽到／隨機禮包」功能："
                    + ACheckInBridge.RELEASES_URL);
        }

        getLogger().info("ashop 已啟用，目錄共 " + itemCatalog.size() + " 種物品，營運報表系統已就緒");
    }

    @Override
    public void onDisable() {
        if (reportScheduler != null) {
            reportScheduler.stop();
        }
        if (reportService != null) {
            reportService.flushSave();
        }
        if (pricingService != null) {
            pricingService.stopReversionTask();
        }
        if (discordService != null) {
            try {
                discordService.stop();
            } catch (Throwable ignored) {}
        }
        if (shopManager != null) {
            shopManager.save();
        }
        if (localeService != null) {
            localeService.savePlayerLocales();
        }
        if (playerSettingsService != null) {
            playerSettingsService.save();
        }
    }

    public LocaleService getLocaleService() {
        return localeService;
    }

    public ItemCatalog getItemCatalog() {
        return itemCatalog;
    }

    public ShopManager getShopManager() {
        return shopManager;
    }

    public EconomyService getEconomyService() {
        return economyService;
    }

    public DynamicPricingService getPricingService() {
        return pricingService;
    }

    public ShopConfigService getShopConfigService() {
        return shopConfigService;
    }

    public ShopAdminService getShopAdminService() {
        return shopAdminService;
    }

    public DiscordWebhookService getDiscordWebhookService() {
        return discordWebhookService;
    }

    public com.avery.shop.discord.DiscordService getDiscordService() {
        return discordService;
    }

    public ReportService getReportService() {
        return reportService;
    }

    public DiscordReportScheduler getReportScheduler() {
        return reportScheduler;
    }

    public java.io.File getPluginFile() {
        return getFile();
    }

    public ConfigMigrationService getConfigMigrationService() {
        return configMigrationService;
    }

    public UpdateService getUpdateService() {
        return updateService;
    }

    public ACheckInBridge getACheckInBridge() {
        return aCheckInBridge;
    }

    public PlayerSettingsService getPlayerSettingsService() {
        return playerSettingsService;
    }
}
