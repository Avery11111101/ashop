package com.avery.shop.catalog;

import com.avery.shop.config.ConfigMigrationService;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

/**
 * 驗證 DataComponentFilter 鍵值正規化邏輯與 config.yml v4 -> v5 升級銜接。
 */
public class ItemMatchingTest {

    public static void main(String[] args) throws Exception {
        System.out.println("Running ItemMatchingTest...");

        testKeyNormalization();
        testKeyListDedup();
        testConfigMigrationV4ToV5();

        System.out.println("ItemMatchingTest passed 100%!");
    }

    private static void testKeyNormalization() {
        assertEquals("minecraft:max_stack_size", DataComponentFilter.normalizeKeyString("minecraft:max_stack_size"));
        assertEquals("minecraft:max_stack_size", DataComponentFilter.normalizeKeyString("max_stack_size"));
        assertEquals("minecraft:max_stack_size", DataComponentFilter.normalizeKeyString("  MAX_STACK_SIZE  "));
        assertEquals("custom:tag_key", DataComponentFilter.normalizeKeyString("Custom:Tag_Key"));
        assertEquals("minecraft:sub/key", DataComponentFilter.normalizeKeyString("sub/key"));

        assertNull(DataComponentFilter.normalizeKeyString(null));
        assertNull(DataComponentFilter.normalizeKeyString(""));
        assertNull(DataComponentFilter.normalizeKeyString("   "));
        assertNull(DataComponentFilter.normalizeKeyString("a:b:c"));
        assertNull(DataComponentFilter.normalizeKeyString(":missing_ns"));
        assertNull(DataComponentFilter.normalizeKeyString("missing_key:"));
        assertNull(DataComponentFilter.normalizeKeyString("invalid key!"));
    }

    private static void testKeyListDedup() {
        Set<String> result = DataComponentFilter.normalizeKeyList(List.of(
                "minecraft:max_stack_size",
                "max_stack_size",
                "  REPAIR_COST ",
                "invalid key!",
                ""
        ));
        if (!result.equals(Set.of("minecraft:max_stack_size", "minecraft:repair_cost"))) {
            throw new AssertionError("Unexpected normalized list: " + result);
        }
    }

    private static void testConfigMigrationV4ToV5() throws Exception {
        if (ConfigMigrationService.CURRENT_CONFIG_VERSION != 5) {
            throw new AssertionError("Expected CURRENT_CONFIG_VERSION == 5, got "
                    + ConfigMigrationService.CURRENT_CONFIG_VERSION);
        }

        File templateFile = new File("src/main/resources/config.yml");
        if (!templateFile.exists()) {
            throw new AssertionError("Missing src/main/resources/config.yml");
        }
        YamlConfiguration template = YamlConfiguration.loadConfiguration(
                new InputStreamReader(Files.newInputStream(templateFile.toPath()), StandardCharsets.UTF_8));

        if (template.getInt("config-version") != 5) {
            throw new AssertionError("Template config-version must be 5");
        }
        if (!template.contains("item-matching.ignored-data-components")) {
            throw new AssertionError("Template missing item-matching.ignored-data-components");
        }
        if (!template.getStringList("item-matching.ignored-data-components").isEmpty()) {
            throw new AssertionError("Template default ignored-data-components must be empty []");
        }

        // 模擬舊版 v4 設定檔升級
        File tempDir = Files.createTempDirectory("ashop_v5_test").toFile();
        File userFile = new File(tempDir, "config.yml");
        Files.writeString(userFile.toPath(), """
                config-version: 4
                languages:
                  default: en_us
                """, StandardCharsets.UTF_8);

        YamlConfiguration user = YamlConfiguration.loadConfiguration(userFile);
        for (String key : template.getKeys(true)) {
            if (!user.contains(key)) {
                user.set(key, template.get(key));
            }
        }
        user.set("config-version", template.getInt("config-version"));
        user.save(userFile);

        YamlConfiguration reloaded = YamlConfiguration.loadConfiguration(userFile);
        if (reloaded.getInt("config-version") != 5) {
            throw new AssertionError("Migrated config-version should be 5");
        }
        if (!"en_us".equals(reloaded.getString("languages.default"))) {
            throw new AssertionError("Existing user value languages.default was not preserved");
        }
        if (!reloaded.contains("item-matching.ignored-data-components")
                || !reloaded.getStringList("item-matching.ignored-data-components").isEmpty()) {
            throw new AssertionError("Migrated config missing empty item-matching.ignored-data-components");
        }
    }

    private static void assertEquals(String expected, String actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("Expected '" + expected + "' but got '" + actual + "'");
        }
    }

    private static void assertNull(Object actual) {
        if (actual != null) {
            throw new AssertionError("Expected null but got '" + actual + "'");
        }
    }
}
