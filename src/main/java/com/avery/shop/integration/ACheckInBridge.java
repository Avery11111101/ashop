package com.avery.shop.integration;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * acheckin 跨插件軟依賴橋接器。
 * 全程透過反射呼叫，避免未安裝 acheckin 時發生 NoClassDefFoundError。
 */
public final class ACheckInBridge {

    public static final String TARGET_PLUGIN_NAME = "acheckin";
    public static final String RELEASES_URL = "https://github.com/Avery11111101/acheckin/releases";

    private final Supplier<Plugin> pluginLookup;
    private final Logger logger;

    public ACheckInBridge(Plugin ownerPlugin) {
        this(() -> Bukkit.getPluginManager().getPlugin(TARGET_PLUGIN_NAME), ownerPlugin.getLogger());
    }

    public ACheckInBridge(Supplier<Plugin> pluginLookup, Logger logger) {
        this.pluginLookup = pluginLookup;
        this.logger = logger;
    }

    /**
     * 檢查 acheckin 是否已安裝且啟用。
     */
    public boolean isAvailable() {
        try {
            Plugin target = pluginLookup.get();
            return target != null && target.isEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 開啟 acheckin 禮包商店介面。
     *
     * @param player         目標玩家
     * @param returnCallback 點擊返回商店時的回呼（可為 null）
     * @return true 代表成功委派開啟；false 代表插件不可用或反射呼叫失敗
     */
    public boolean openPackShop(Player player, Runnable returnCallback) {
        if (player == null || !isAvailable()) {
            return false;
        }
        Plugin target = pluginLookup.get();
        return invokeOpenPackShop(target, player, returnCallback, logger);
    }

    /**
     * 透過反射呼叫目標物件的 openPackShop(Player, Runnable) 方法。
     */
    public static boolean invokeOpenPackShop(Object targetPlugin, Player player, Runnable returnCallback, Logger logger) {
        if (targetPlugin == null || player == null) {
            return false;
        }
        try {
            Method method = targetPlugin.getClass().getMethod("openPackShop", Player.class, Runnable.class);
            method.invoke(targetPlugin, player, returnCallback);
            return true;
        } catch (Throwable t) {
            if (logger != null) {
                logger.log(Level.WARNING, "[ashop] 無法透過反射開啟 acheckin 禮包商店: " + t.getMessage(), t);
            }
            return false;
        }
    }
}
