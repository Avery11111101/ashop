package com.avery.shop.update;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 依據伺服器 Minecraft 版本，從 GitHub Release 多版本 JAR 資產中挑選最適合的檔案。
 * 優先順序：EXACT > MINOR > COMPATIBLE_OLDER > GENERIC > FALLBACK
 */
public final class ReleaseAssetSelector {

    private static final Pattern ASSET_MC_VERSION_PATTERN =
            Pattern.compile("-mc(\\d+(?:\\.\\d+)*)\\.jar$", Pattern.CASE_INSENSITIVE);
    private static final Pattern MC_IN_PARENS_PATTERN =
            Pattern.compile("\\(MC:\\s*(\\d+(?:\\.\\d+)*)\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADING_VERSION_PATTERN =
            Pattern.compile("(\\d+(?:\\.\\d+)*)");

    public enum MatchType {
        /** 完全符合指定 Minecraft 版本 */
        EXACT("精確匹配"),
        /** 同主次版本（例如 26.4.2 對應 26.4.1 / 26.4） */
        MINOR("同系列相容"),
        /** 不高於伺服器版本的最高相容版本 */
        COMPATIBLE_OLDER("向下相容"),
        /** 舊版單一通用 JAR（無 -mc 版本後綴） */
        GENERIC("通用版本"),
        /** 無理想匹配時的備援選擇 */
        FALLBACK("備援版本");

        private final String displayName;

        MatchType(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    public record ReleaseAsset(
            String name,
            String downloadUrl,
            long size,
            String mcVersion
    ) {
        public boolean hasMcVersion() {
            return mcVersion != null && !mcVersion.isBlank();
        }
    }

    public record SelectionResult(
            ReleaseAsset asset,
            MatchType matchType,
            String requestedVersion
    ) {}

    private ReleaseAssetSelector() {}

    /**
     * 從 JAR 檔名中擷取目標 Minecraft 版本（例如 ashop-1.12.1-mc26.3.jar -> 26.3）。
     */
    public static String extractMcVersion(String assetName) {
        if (assetName == null || assetName.isBlank()) {
            return null;
        }
        Matcher matcher = ASSET_MC_VERSION_PATTERN.matcher(assetName.trim());
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    /**
     * 將 Bukkit/Paper 回傳的版本字串正規化為純數字版本（例如 "git-Paper-12 (MC: 26.3)" -> "26.3"）。
     */
    public static String normalizeServerMcVersion(String rawVersion) {
        if (rawVersion == null || rawVersion.isBlank()) {
            return "";
        }
        String trimmed = rawVersion.trim();
        Matcher parenMatcher = MC_IN_PARENS_PATTERN.matcher(trimmed);
        if (parenMatcher.find()) {
            return parenMatcher.group(1);
        }
        Matcher leadingMatcher = LEADING_VERSION_PATTERN.matcher(trimmed);
        if (leadingMatcher.find()) {
            return leadingMatcher.group(1);
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    /**
     * 從指定的 JAR 資產清單中，為伺服器版本選出最佳的更新檔案。
     */
    public static SelectionResult selectBestAsset(List<ReleaseAsset> jarAssets, String serverMcVersion) {
        if (jarAssets == null || jarAssets.isEmpty()) {
            return null;
        }

        String normalizedTarget = normalizeServerMcVersion(serverMcVersion);

        // 若無法取得伺服器版本，優先選用通用 JAR，否則挑選版本號較新的檔案
        if (normalizedTarget.isBlank()) {
            ReleaseAsset generic = jarAssets.stream()
                    .filter(a -> !a.hasMcVersion())
                    .findFirst()
                    .orElse(null);
            if (generic != null) {
                return new SelectionResult(generic, MatchType.GENERIC, "");
            }
            ReleaseAsset newest = jarAssets.stream()
                    .max((a, b) -> compareMcVersions(a.mcVersion(), b.mcVersion()))
                    .orElse(jarAssets.get(0));
            return new SelectionResult(newest, MatchType.FALLBACK, "");
        }

        // 1. 精確匹配（例如 26.3 -> *-mc26.3.jar）
        for (ReleaseAsset asset : jarAssets) {
            if (asset.hasMcVersion() && compareMcVersions(asset.mcVersion(), normalizedTarget) == 0) {
                return new SelectionResult(asset, MatchType.EXACT, normalizedTarget);
            }
        }

        // 2. 同主次版本系列（例如 26.4.2 優先配對同為 26.4.* 的最高相容版本）
        String targetMajorMinor = majorMinorOf(normalizedTarget);
        if (!targetMajorMinor.isBlank()) {
            ReleaseAsset minorBest = jarAssets.stream()
                    .filter(a -> a.hasMcVersion() && targetMajorMinor.equals(majorMinorOf(a.mcVersion())))
                    .filter(a -> compareMcVersions(a.mcVersion(), normalizedTarget) <= 0)
                    .max((a, b) -> compareMcVersions(a.mcVersion(), b.mcVersion()))
                    .orElse(null);
            if (minorBest != null) {
                return new SelectionResult(minorBest, MatchType.MINOR, normalizedTarget);
            }

            // 同主次版本但無 <= 目標版本時（例如目標 26.4，僅有 26.4.1），選同系列最接近的最低版本
            ReleaseAsset minorClosestHigher = jarAssets.stream()
                    .filter(a -> a.hasMcVersion() && targetMajorMinor.equals(majorMinorOf(a.mcVersion())))
                    .min((a, b) -> compareMcVersions(a.mcVersion(), b.mcVersion()))
                    .orElse(null);
            if (minorClosestHigher != null) {
                return new SelectionResult(minorClosestHigher, MatchType.MINOR, normalizedTarget);
            }
        }

        // 3. 向下相容：不高於伺服器版本的最高版本
        ReleaseAsset highestOlder = jarAssets.stream()
                .filter(a -> a.hasMcVersion() && compareMcVersions(a.mcVersion(), normalizedTarget) < 0)
                .max((a, b) -> compareMcVersions(a.mcVersion(), b.mcVersion()))
                .orElse(null);
        if (highestOlder != null) {
            return new SelectionResult(highestOlder, MatchType.COMPATIBLE_OLDER, normalizedTarget);
        }

        // 4. 舊版單一通用 JAR（無 -mc 版本後綴）
        ReleaseAsset generic = jarAssets.stream()
                .filter(a -> !a.hasMcVersion())
                .findFirst()
                .orElse(null);
        if (generic != null) {
            return new SelectionResult(generic, MatchType.GENERIC, normalizedTarget);
        }

        // 5. 備援：僅剩高於伺服器版本的資產時，挑最接近（最低）的那一個
        ReleaseAsset closestHigher = jarAssets.stream()
                .filter(ReleaseAsset::hasMcVersion)
                .min((a, b) -> compareMcVersions(a.mcVersion(), b.mcVersion()))
                .orElse(jarAssets.get(0));
        return new SelectionResult(closestHigher, MatchType.FALLBACK, normalizedTarget);
    }

    /**
     * 列出某個 Release 中所有有標記 MC 版本的清單（已排序）。
     */
    public static List<String> listAvailableMcVersions(List<ReleaseAsset> jarAssets) {
        if (jarAssets == null || jarAssets.isEmpty()) {
            return List.of();
        }
        return jarAssets.stream()
                .filter(ReleaseAsset::hasMcVersion)
                .map(ReleaseAsset::mcVersion)
                .distinct()
                .sorted(Comparator.comparing(v -> v, ReleaseAssetSelector::compareMcVersions))
                .toList();
    }

    /**
     * 逐段數值比較兩個 MC 版本號（例如 26.2 < 26.3 < 26.4 < 26.4.1）。
     */
    public static int compareMcVersions(String v1, String v2) {
        if (v1 == null && v2 == null) return 0;
        if (v1 == null) return -1;
        if (v2 == null) return 1;

        String[] p1 = v1.trim().split("\\.");
        String[] p2 = v2.trim().split("\\.");
        int len = Math.max(p1.length, p2.length);

        for (int i = 0; i < len; i++) {
            int n1 = parseSegment(i < p1.length ? p1[i] : "0");
            int n2 = parseSegment(i < p2.length ? p2[i] : "0");
            if (n1 != n2) {
                return Integer.compare(n1, n2);
            }
        }
        return 0;
    }

    private static String majorMinorOf(String version) {
        if (version == null || version.isBlank()) {
            return "";
        }
        String[] parts = version.trim().split("\\.");
        if (parts.length >= 2) {
            return parseSegment(parts[0]) + "." + parseSegment(parts[1]);
        }
        return "";
    }

    private static int parseSegment(String segment) {
        try {
            return Integer.parseInt(segment.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
