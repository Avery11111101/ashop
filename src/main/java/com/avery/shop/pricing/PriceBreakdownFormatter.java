package com.avery.shop.pricing;

import com.avery.shop.locale.LocaleService;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;

/**
 * 統一格式化「定價 → 影響因子 → 實際價」文案，供 GUI、指令、Discord 與 Debug 工具共用。
 */
public final class PriceBreakdownFormatter {

    private PriceBreakdownFormatter() {}

    public static List<String> formatLines(LocaleService locale,
                                           Player player,
                                           PriceQuote quote,
                                           DoubleFunction<String> moneyFormatter,
                                           boolean isSell) {
        var lines = new ArrayList<String>();
        String fixedStr = moneyFormatter.apply(quote.fixedPrice());
        String actualStr = moneyFormatter.apply(quote.price());

        lines.add(msg(locale, player, "msg.price.breakdown.fixed", "定價：{0}", fixedStr));

        if (quote.hasFactors()) {
            String factorsText = joinFactors(locale, player, quote.factors());
            lines.add(msg(locale, player, "msg.price.breakdown.factors", "影響：{0}", factorsText));
        } else {
            lines.add(msg(locale, player, "msg.price.breakdown.no-factors", "影響：無額外影響"));
        }

        if (isSell) {
            lines.add(msg(locale, player, "msg.price.breakdown.actual-sell", "實際收購價：{0}", actualStr));
        } else {
            lines.add(msg(locale, player, "msg.price.breakdown.actual-buy", "實際價：{0}", actualStr));
        }
        return lines;
    }

    public static String formatFactorsInline(LocaleService locale, Player player, PriceQuote quote) {
        if (!quote.hasFactors()) {
            return msg(locale, player, "msg.price.breakdown.factor.none", "無額外影響");
        }
        return joinFactors(locale, player, quote.factors());
    }

    public static String formatFactorsInlineDefault(PriceQuote quote) {
        return formatFactorsInline(null, null, quote);
    }

    public static String formatFactor(LocaleService locale, Player player, PriceQuote.PriceFactor factor) {
        return switch (factor.type()) {
            case DYNAMIC -> msg(locale, player, "msg.price.breakdown.factor.dynamic", "動態 {0}", factor.value());
            case SCARCITY -> msg(locale, player, "msg.price.breakdown.factor.scarcity", "稀缺 {0}", factor.value());
            case SELL_RATIO -> msg(locale, player, "msg.price.breakdown.factor.sell-ratio", "收購比例 {0}", factor.value());
            case DURABILITY -> msg(locale, player, "msg.price.breakdown.factor.durability", "耐久 {0}", factor.value());
            case MULT_CAP_MAX -> msg(locale, player, "msg.price.breakdown.factor.mult-cap-max", "達倍率上限");
            case MULT_CAP_MIN -> msg(locale, player, "msg.price.breakdown.factor.mult-cap-min", "達倍率下限");
            case PRICE_CAP_MAX -> msg(locale, player, "msg.price.breakdown.factor.price-cap-max", "達金額上限");
            case PRICE_CAP_MIN -> msg(locale, player, "msg.price.breakdown.factor.price-cap-min", "達金額下限");
            case ARBITRAGE_LOCK -> msg(locale, player, "msg.price.breakdown.factor.arbitrage-lock", "套利防護鎖");
        };
    }

    private static String joinFactors(LocaleService locale, Player player, List<PriceQuote.PriceFactor> factors) {
        var parts = new ArrayList<String>(factors.size());
        for (var factor : factors) {
            parts.add(formatFactor(locale, player, factor));
        }
        return String.join(" · ", parts);
    }

    private static String msg(LocaleService locale, Player player, String key, String fallback, Object... args) {
        if (locale != null && player != null) {
            return locale.msg(player, key, args);
        }
        String text = fallback;
        for (int i = 0; i < args.length; i++) {
            text = text.replace("{" + i + "}", String.valueOf(args[i]));
        }
        return text;
    }
}
