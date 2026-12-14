package com.avery.shop.shop;

import com.avery.shop.ShopPlugin;
import com.avery.shop.util.AtomicFileUtil;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 玩家個人商店偏好設定服務（購買前確認三態偏好）。
 */
public final class PlayerSettingsService {

    public enum ConfirmPreference {
        FOLLOW_GLOBAL,
        ENABLED,
        DISABLED
    }

    public record EffectiveConfirm(boolean enabled, ConfirmPreference preference, boolean globalDefault) {}

    private static final String SECTION_PLAYERS = "players";
    private static final String KEY_CONFIRM = "confirm-before-buy";

    private final File settingsFile;
    private final BooleanSupplier globalDefaultSupplier;
    private final Logger logger;
    private final Map<UUID, ConfirmPreference> confirmPreferences = new ConcurrentHashMap<>();

    public PlayerSettingsService(ShopPlugin plugin) {
        this(
                new File(plugin.getDataFolder(), "player-settings.yml"),
                () -> plugin.getConfig().getBoolean("gui.confirm-before-buy", true),
                plugin.getLogger()
        );
    }

    public PlayerSettingsService(File settingsFile, BooleanSupplier globalDefaultSupplier, Logger logger) {
        this.settingsFile = settingsFile;
        this.globalDefaultSupplier = globalDefaultSupplier;
        this.logger = logger;
    }

    public void load() {
        confirmPreferences.clear();
        if (!settingsFile.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(settingsFile);
        var section = yaml.getConfigurationSection(SECTION_PLAYERS);
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                String raw = section.getString(key + "." + KEY_CONFIRM);
                ConfirmPreference pref = parsePreference(raw);
                if (pref != ConfirmPreference.FOLLOW_GLOBAL) {
                    confirmPreferences.put(uuid, pref);
                }
            } catch (IllegalArgumentException ignored) {
                // 忽略格式不正確的 UUID 鍵值
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (var entry : confirmPreferences.entrySet()) {
            if (entry.getValue() != ConfirmPreference.FOLLOW_GLOBAL) {
                yaml.set(SECTION_PLAYERS + "." + entry.getKey() + "." + KEY_CONFIRM, entry.getValue().name());
            }
        }
        try {
            AtomicFileUtil.saveYaml(yaml, settingsFile);
        } catch (IOException e) {
            if (logger != null) {
                logger.log(Level.WARNING, "[ashop] 無法儲存 player-settings.yml: " + e.getMessage(), e);
            }
        }
    }

    public ConfirmPreference getConfirmPreference(UUID uuid) {
        if (uuid == null) {
            return ConfirmPreference.FOLLOW_GLOBAL;
        }
        return confirmPreferences.getOrDefault(uuid, ConfirmPreference.FOLLOW_GLOBAL);
    }

    public void setConfirmPreference(UUID uuid, ConfirmPreference preference) {
        if (uuid == null) {
            return;
        }
        ConfirmPreference normalized = preference != null ? preference : ConfirmPreference.FOLLOW_GLOBAL;
        if (normalized == ConfirmPreference.FOLLOW_GLOBAL) {
            confirmPreferences.remove(uuid);
        } else {
            confirmPreferences.put(uuid, normalized);
        }
        save();
    }

    /**
     * 循環切換三態偏好：FOLLOW_GLOBAL -> ENABLED -> DISABLED -> FOLLOW_GLOBAL
     */
    public ConfirmPreference cycleConfirmPreference(UUID uuid) {
        ConfirmPreference next = switch (getConfirmPreference(uuid)) {
            case FOLLOW_GLOBAL -> ConfirmPreference.ENABLED;
            case ENABLED -> ConfirmPreference.DISABLED;
            case DISABLED -> ConfirmPreference.FOLLOW_GLOBAL;
        };
        setConfirmPreference(uuid, next);
        return next;
    }

    public EffectiveConfirm resolveEffectiveConfirm(UUID uuid) {
        ConfirmPreference pref = getConfirmPreference(uuid);
        boolean globalDefault = globalDefaultSupplier.getAsBoolean();
        boolean enabled = switch (pref) {
            case ENABLED -> true;
            case DISABLED -> false;
            case FOLLOW_GLOBAL -> globalDefault;
        };
        return new EffectiveConfirm(enabled, pref, globalDefault);
    }

    public static ConfirmPreference parsePreference(String raw) {
        if (raw == null || raw.isBlank()) {
            return ConfirmPreference.FOLLOW_GLOBAL;
        }
        try {
            return ConfirmPreference.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return ConfirmPreference.FOLLOW_GLOBAL;
        }
    }
}
