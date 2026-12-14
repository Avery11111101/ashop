package com.avery.shop.update;

import com.avery.shop.ShopPlugin;
import com.avery.shop.integration.ACheckInBridge;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * 管理員進服更新提示與跨插件整合引導監聽器
 */
public final class UpdateListener implements Listener {

    private final ShopPlugin plugin;
    private final UpdateService updateService;

    public UpdateListener(ShopPlugin plugin, UpdateService updateService) {
        this.plugin = plugin;
        this.updateService = updateService;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        if (!player.hasPermission("shop.admin")) {
            return;
        }

        boolean shouldNotifyUpdate = plugin.getConfig().getBoolean("updater.notify-admin-on-join", true)
                && updateService.hasUpdate()
                && updateService.getCachedLatestRelease() != null;

        boolean shouldNotifyACheckIn = plugin.getConfig().getBoolean("integration.acheckin.notify-missing", true)
                && plugin.getACheckInBridge() != null
                && !plugin.getACheckInBridge().isAvailable();

        if (!shouldNotifyUpdate && !shouldNotifyACheckIn) {
            return;
        }

        // 稍微延遲 2 秒發送，避免玩家剛進服被其他訊息刷掉
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (shouldNotifyUpdate) {
                var release = updateService.getCachedLatestRelease();
                if (release != null) {
                    String typeTag = release.isPrerelease() ? "§b[測試版 🧪]" : "§a[正式版 🌟]";
                    player.sendMessage("§6[ashop] 商店插件發現新版本 " + typeTag + ": §f" + release.tagName()
                            + " §7(目前: v" + plugin.getDescription().getVersion() + ")");
                    player.sendMessage("§e請執行指令 §b/shop update §e查看詳細日誌或選擇下載更新。");
                }
            }
            if (shouldNotifyACheckIn) {
                var locale = plugin.getLocaleService();
                String header = locale.msg(player, "msg.integration.acheckin.missing.header");
                String body = locale.msg(player, "msg.integration.acheckin.missing.body");
                String linkText = locale.msg(player, "msg.integration.acheckin.missing.link");
                String hoverText = locale.msg(player, "msg.integration.acheckin.missing.hover");

                player.sendMessage(Component.text(header, NamedTextColor.GOLD));
                player.sendMessage(Component.text(body, NamedTextColor.YELLOW));
                player.sendMessage(
                        Component.text(linkText, NamedTextColor.AQUA, TextDecoration.UNDERLINED)
                                .clickEvent(ClickEvent.openUrl(ACheckInBridge.RELEASES_URL))
                                .hoverEvent(HoverEvent.showText(Component.text(hoverText, NamedTextColor.GRAY)))
                );
            }
        }, 40L);
    }
}
