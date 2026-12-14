package com.avery.shop.integration;

import com.avery.shop.shop.PlayerSettingsService;
import com.avery.shop.shop.PlayerSettingsService.ConfirmPreference;
import org.bukkit.entity.Player;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

public final class IntegrationAndSettingsTest {

    public static void main(String[] args) throws Exception {
        System.out.println("Running IntegrationAndSettingsTest...");
        testPlayerSettingsThreeStateAndPersistence();
        testACheckInBridgeSafetyAndReflection();
        System.out.println("IntegrationAndSettingsTest passed 100%!");
    }

    private static void testPlayerSettingsThreeStateAndPersistence() throws Exception {
        File tempDir = Files.createTempDirectory("ashop_player_settings_test").toFile();
        File settingsFile = new File(tempDir, "player-settings.yml");
        AtomicBoolean globalConfirm = new AtomicBoolean(true);

        var service = new PlayerSettingsService(settingsFile, globalConfirm::get, Logger.getLogger("Test"));
        service.load();

        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        assertEquals(ConfirmPreference.FOLLOW_GLOBAL, service.getConfirmPreference(p1), "Default preference should be FOLLOW_GLOBAL");
        assertTrue(service.resolveEffectiveConfirm(p1).enabled(), "Follow global true -> enabled");

        globalConfirm.set(false);
        assertFalse(service.resolveEffectiveConfirm(p1).enabled(), "Follow global false -> disabled");

        service.setConfirmPreference(p1, ConfirmPreference.ENABLED);
        assertTrue(service.resolveEffectiveConfirm(p1).enabled(), "Explicit ENABLED overrides global false");

        globalConfirm.set(true);
        service.setConfirmPreference(p2, ConfirmPreference.DISABLED);
        assertFalse(service.resolveEffectiveConfirm(p2).enabled(), "Explicit DISABLED overrides global true");

        // 驗證循環切換: FOLLOW_GLOBAL -> ENABLED -> DISABLED -> FOLLOW_GLOBAL
        UUID p3 = UUID.randomUUID();
        assertEquals(ConfirmPreference.ENABLED, service.cycleConfirmPreference(p3), "Cycle 1 -> ENABLED");
        assertEquals(ConfirmPreference.DISABLED, service.cycleConfirmPreference(p3), "Cycle 2 -> DISABLED");
        assertEquals(ConfirmPreference.FOLLOW_GLOBAL, service.cycleConfirmPreference(p3), "Cycle 3 -> FOLLOW_GLOBAL");

        // 驗證持久化與重新載入
        var reloaded = new PlayerSettingsService(settingsFile, globalConfirm::get, Logger.getLogger("Test"));
        reloaded.load();
        assertEquals(ConfirmPreference.ENABLED, reloaded.getConfirmPreference(p1), "Reloaded p1 should be ENABLED");
        assertEquals(ConfirmPreference.DISABLED, reloaded.getConfirmPreference(p2), "Reloaded p2 should be DISABLED");
        assertEquals(ConfirmPreference.FOLLOW_GLOBAL, reloaded.getConfirmPreference(p3), "Reloaded p3 should be FOLLOW_GLOBAL");

        // 驗證容錯解析
        assertEquals(ConfirmPreference.ENABLED, PlayerSettingsService.parsePreference(" enabled "), "Trim & case insensitive");
        assertEquals(ConfirmPreference.FOLLOW_GLOBAL, PlayerSettingsService.parsePreference("invalid_value"), "Invalid fallback");
    }

    private static void testACheckInBridgeSafetyAndReflection() {
        Logger logger = Logger.getLogger("Test");

        // 1. 插件不存在時應安全回傳 false
        var missingBridge = new ACheckInBridge(() -> null, logger);
        assertFalse(missingBridge.isAvailable(), "Missing plugin should not be available");

        Player mockPlayer = (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> null
        );
        assertFalse(missingBridge.openPackShop(mockPlayer, () -> {}), "Missing plugin openPackShop returns false safely");

        // 2. 目標物件缺少 openPackShop 方法時應安全回傳 false 不拋例外
        Object invalidTarget = new Object();
        assertFalse(ACheckInBridge.invokeOpenPackShop(invalidTarget, mockPlayer, () -> {}, logger),
                "Target without openPackShop should fail safely");

        // 3. 目標物件具備 openPackShop(Player, Runnable) 時應成功反射呼叫與觸發回呼
        AtomicBoolean opened = new AtomicBoolean(false);
        AtomicBoolean returned = new AtomicBoolean(false);
        Object validTarget = new Object() {
            @SuppressWarnings("unused")
            public void openPackShop(Player player, Runnable onReturn) {
                opened.set(player != null);
                if (onReturn != null) {
                    onReturn.run();
                }
            }
        };

        assertTrue(ACheckInBridge.invokeOpenPackShop(validTarget, mockPlayer, () -> returned.set(true), logger),
                "Valid target should invoke via reflection");
        assertTrue(opened.get(), "openPackShop should have been invoked with player");
        assertTrue(returned.get(), "Return callback should have been triggered");
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void assertFalse(boolean condition, String message) {
        if (condition) throw new AssertionError(message);
    }

    private static void assertEquals(Object expected, Object actual, String message) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError(message + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }
}
