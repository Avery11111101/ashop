package com.avery.shop.update;

import java.util.List;

public class UpdateServiceTest {
    public static void main(String[] args) {
        System.out.println("Running UpdateServiceTest...");

        // 1. 同一核心版本：正式版比預發布版新
        assertTrue(UpdateService.isNewerVersion("1.8.0-beta.2", "1.8.0"));
        assertTrue(UpdateService.isNewerVersion("1.8.0-rc.1", "1.8.0"));
        assertFalse(UpdateService.isNewerVersion("1.8.0", "1.8.0-beta.2"));

        // 2. 預發布版序號比較 (包含自然數值 2 vs 10 測試)
        assertTrue(UpdateService.isNewerVersion("1.8.0-beta.1", "1.8.0-beta.2"));
        assertFalse(UpdateService.isNewerVersion("1.8.0-beta.2", "1.8.0-beta.1"));
        assertTrue(UpdateService.isNewerVersion("1.8.0-beta.2", "1.8.0-beta.10"));
        assertFalse(UpdateService.isNewerVersion("1.8.0-beta.10", "1.8.0-beta.2"));

        // 3. 正常小版本遞增
        assertTrue(UpdateService.isNewerVersion("1.8.0", "1.8.1"));
        assertFalse(UpdateService.isNewerVersion("1.8.1", "1.8.0"));

        // 4. 次版本與大版本遞增
        assertTrue(UpdateService.isNewerVersion("1.8.0", "1.9.0"));
        assertTrue(UpdateService.isNewerVersion("1.8.0", "2.0.0"));
        assertFalse(UpdateService.isNewerVersion("2.0.0", "1.8.0"));

        // 5. v 前綴支援與相同版本
        assertFalse(UpdateService.isNewerVersion("1.8.0", "1.8.0"));
        assertFalse(UpdateService.isNewerVersion("v1.8.0", "1.8.0"));
        assertFalse(UpdateService.isNewerVersion("1.8.0", "v1.8.0"));
        assertTrue(UpdateService.isNewerVersion("1.8.0", "v1.8.1"));

        // 6. Markdown 轉 Minecraft 彩色排版測試
        String sampleMd = """
                ## 新增功能
                - **主選單快捷**：新增全部商品瀏覽
                ### 修復問題
                - 修復自訂物品顯示
                """;
        var lines = UpdateService.formatMarkdown(sampleMd, 5);
        assertTrue(!lines.isEmpty());
        assertTrue(lines.get(0).contains("新增功能"));
        assertTrue(lines.get(1).contains("主選單快捷"));

        // 7. 多版本 JAR 資產版本擷取與伺服器版本正規化
        assertEquals("26.3", ReleaseAssetSelector.extractMcVersion("ashop-1.12.1-mc26.3.jar"));
        assertEquals("26.4.1", ReleaseAssetSelector.extractMcVersion("ashop-1.12.1-mc26.4.1.jar"));
        assertEquals(null, ReleaseAssetSelector.extractMcVersion("ashop-1.11.1.jar"));
        assertEquals("26.3", ReleaseAssetSelector.normalizeServerMcVersion("26.3"));
        assertEquals("26.3", ReleaseAssetSelector.normalizeServerMcVersion("git-Paper-123 (MC: 26.3)"));
        assertEquals("1.21.4", ReleaseAssetSelector.normalizeServerMcVersion("1.21.4-R0.1-SNAPSHOT"));

        // 8. 多版本 Release 資產精準挑選（重現 Avery 回報：26.3 不可裝成 26.1）
        List<ReleaseAssetSelector.ReleaseAsset> multiVersionAssets = List.of(
                asset("ashop-1.12.1-mc26.1.jar", "26.1"),
                asset("ashop-1.12.1-mc26.2.jar", "26.2"),
                asset("ashop-1.12.1-mc26.3.jar", "26.3"),
                asset("ashop-1.12.1-mc26.4.jar", "26.4"),
                asset("ashop-1.12.1-mc26.4.1.jar", "26.4.1")
        );

        var r263 = ReleaseAssetSelector.selectBestAsset(multiVersionAssets, "26.3");
        assertEquals("ashop-1.12.1-mc26.3.jar", r263.asset().name());
        assertEquals(ReleaseAssetSelector.MatchType.EXACT, r263.matchType());

        var r2641 = ReleaseAssetSelector.selectBestAsset(multiVersionAssets, "git-Paper-42 (MC: 26.4.1)");
        assertEquals("ashop-1.12.1-mc26.4.1.jar", r2641.asset().name());
        assertEquals(ReleaseAssetSelector.MatchType.EXACT, r2641.matchType());

        // 同系列相容：26.4.2 -> 26.4.1
        var r2642 = ReleaseAssetSelector.selectBestAsset(multiVersionAssets, "26.4.2");
        assertEquals("ashop-1.12.1-mc26.4.1.jar", r2642.asset().name());
        assertEquals(ReleaseAssetSelector.MatchType.MINOR, r2642.matchType());

        // 向下相容：26.5 -> 26.4.1（不高於伺服器版本的最高版本）
        var r265 = ReleaseAssetSelector.selectBestAsset(multiVersionAssets, "26.5");
        assertEquals("ashop-1.12.1-mc26.4.1.jar", r265.asset().name());
        assertEquals(ReleaseAssetSelector.MatchType.COMPATIBLE_OLDER, r265.matchType());

        // 備援版本：26.0 -> 26.1（最接近的最低版本）
        var r260 = ReleaseAssetSelector.selectBestAsset(multiVersionAssets, "26.0");
        assertEquals("ashop-1.12.1-mc26.1.jar", r260.asset().name());
        assertEquals(ReleaseAssetSelector.MatchType.FALLBACK, r260.matchType());

        // 舊版單一通用 JAR
        var legacyOnly = List.of(asset("ashop-1.11.1.jar", null));
        var rLegacy = ReleaseAssetSelector.selectBestAsset(legacyOnly, "26.3");
        assertEquals("ashop-1.11.1.jar", rLegacy.asset().name());
        assertEquals(ReleaseAssetSelector.MatchType.GENERIC, rLegacy.matchType());

        // 版本清單排序
        assertEquals(List.of("26.1", "26.2", "26.3", "26.4", "26.4.1"),
                ReleaseAssetSelector.listAvailableMcVersions(multiVersionAssets));

        System.out.println("UpdateServiceTest passed 100%!");
    }

    private static ReleaseAssetSelector.ReleaseAsset asset(String name, String mcVersion) {
        return new ReleaseAssetSelector.ReleaseAsset(name, "https://example.com/" + name, 1024L, mcVersion);
    }

    private static void assertEquals(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("Assertion failed: expected <" + expected + ">, got <" + actual + ">");
        }
    }

    private static void assertTrue(boolean condition) {
        if (!condition) {
            throw new AssertionError("Assertion failed: expected true, got false");
        }
    }

    private static void assertFalse(boolean condition) {
        if (condition) {
            throw new AssertionError("Assertion failed: expected false, got true");
        }
    }
}
