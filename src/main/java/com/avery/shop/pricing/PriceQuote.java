package com.avery.shop.pricing;

import java.util.List;

/**
 * 報價結果（包含定價、影響因子與最終實際價格）
 */
public record PriceQuote(
        double price,
        double multiplier,
        double changePercent,
        PriceCap cap,
        double fixedPrice,
        List<PriceFactor> factors
) {

    public enum PriceCap {
        NONE, MAX, MIN
    }

    public enum FactorType {
        DYNAMIC,
        SCARCITY,
        SELL_RATIO,
        DURABILITY,
        MULT_CAP_MAX,
        MULT_CAP_MIN,
        PRICE_CAP_MAX,
        PRICE_CAP_MIN,
        ARBITRAGE_LOCK
    }

    public record PriceFactor(FactorType type, String value) {}

    private static final PriceQuote UNAVAILABLE = new PriceQuote(-1, 0, 0, PriceCap.NONE, -1, List.of());

    public PriceQuote(double price, double multiplier, double changePercent, PriceCap cap) {
        this(price, multiplier, changePercent, cap, price, List.of());
    }

    public PriceQuote(double price, double multiplier, double changePercent) {
        this(price, multiplier, changePercent, PriceCap.NONE, price, List.of());
    }

    public PriceQuote {
        factors = factors == null ? List.of() : List.copyOf(factors);
    }

    public static PriceQuote unavailable() {
        return UNAVAILABLE;
    }

    public boolean available() {
        return price >= 0;
    }

    public boolean hasFactors() {
        return !factors.isEmpty();
    }

    public PriceQuote withBreakdown(double newFixedPrice, List<PriceFactor> newFactors) {
        return new PriceQuote(price, multiplier, changePercent, cap, newFixedPrice, newFactors);
    }

    public PriceQuote withPriceAndFactors(double newPrice, double newFixedPrice, List<PriceFactor> newFactors) {
        return new PriceQuote(newPrice, multiplier, changePercent, cap, newFixedPrice, newFactors);
    }

    public String trendSymbol() {
        if (changePercent > 0.5) return "↑";
        if (changePercent < -0.5) return "↓";
        return "→";
    }

    public String formatTrend() {
        var trend = trendSymbol() + String.format("%+.0f", changePercent()) + "%";
        return switch (cap) {
            case MAX -> trend + " · 已達上限";
            case MIN -> trend + " · 已達下限";
            case NONE -> trend;
        };
    }

    /** 趨勢文字，例如 ↑+20% 或 ↑+400% · 已達上限 */
    public String formatTrend(com.avery.shop.locale.LocaleService locale,
                              org.bukkit.entity.Player player) {
        var trend = trendSymbol() + String.format("%+.0f", changePercent()) + "%";
        return switch (cap) {
            case MAX -> trend + " · " + locale.msg(player, "msg.price.cap-max");
            case MIN -> trend + " · " + locale.msg(player, "msg.price.cap-min");
            case NONE -> trend;
        };
    }
}
