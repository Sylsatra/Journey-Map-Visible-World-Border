package com.sylsatra.jmvworldborder.journeymap;

import com.sylsatra.jmvworldborder.JmvWorldBorderMod;
import com.sylsatra.jmvworldborder.network.Audience;
import journeymap.client.api.option.BooleanOption;
import journeymap.client.api.option.CustomTextOption;
import journeymap.client.api.option.EnumOption;
import journeymap.client.api.option.FloatOption;
import journeymap.client.api.option.IntegerOption;
import journeymap.client.api.option.OptionCategory;
import java.util.Locale;
import java.util.regex.Pattern;

import com.sylsatra.jmvworldborder.journeymap.DirectionLineMode;

public final class JmvWbOptions {
    private static boolean initialized;
    private static final Pattern HEX_COLOR = Pattern.compile("^#?[0-9a-fA-F]{6}$");

    private static final OptionCategory CATEGORY = new OptionCategory(
            JmvWorldBorderMod.MOD_ID,
            "JMV World Border",
            "Worldborder overlays and shared waypoints."
    );

    public static BooleanOption enabled;
    public static BooleanOption shadeOutsideCurrent;
    public static BooleanOption shadeOutsideFinal;
    public static FloatOption outsideOpacity;
    public static FloatOption finalOpacity;

    public static BooleanOption currentBorderLineEnabled;
    public static FloatOption currentBorderLineOpacity;
    public static IntegerOption currentBorderLineWidth;

    public static BooleanOption finalBorderLineEnabled;
    public static FloatOption finalBorderLineOpacity;
    public static IntegerOption finalBorderLineWidth;

    public static BooleanOption clickToPlaceEnabled;
    public static EnumOption<Audience> clickToPlaceAudience;
    public static CustomTextOption clickToPlaceColorHex;
    public static IntegerOption clickToPlaceTtlSeconds;
    public static IntegerOption clickToPlaceShiftTtlSeconds;
    public static IntegerOption clickToPlaceCtrlTtlSeconds;

    public static BooleanOption directionLineEnabled;
    public static EnumOption<DirectionLineMode> directionLineMode;
    public static IntegerOption directionLineWidthBlocks;
    public static CustomTextOption directionLineColorHex;
    public static FloatOption directionLineOpacity;

    private JmvWbOptions() {
    }

    public static void initOnce() {
        if (initialized) {
            return;
        }
        initialized = true;

        enabled = new BooleanOption(CATEGORY, "enabled", "Enabled", true, true);
        shadeOutsideCurrent = new BooleanOption(CATEGORY, "shadeOutsideCurrent", "Shade outside current border", true);
        shadeOutsideFinal = new BooleanOption(CATEGORY, "shadeOutsideFinal", "Shade inside final border", true);

        outsideOpacity = new FloatOption(CATEGORY, "outsideOpacity", "Outside border opacity", 0.30f, 0.0f, 1.0f, 0.05f, 2);
        finalOpacity = new FloatOption(CATEGORY, "finalOpacity", "Final border opacity", 0.20f, 0.0f, 1.0f, 0.05f, 2);

        currentBorderLineEnabled = new BooleanOption(CATEGORY, "currentBorderLineEnabled", "Current border line", true);
        currentBorderLineOpacity = new FloatOption(CATEGORY, "currentBorderLineOpacity", "Current border line opacity", 0.45f, 0.0f, 1.0f, 0.05f, 2);
        currentBorderLineWidth = new IntegerOption(CATEGORY, "currentBorderLineWidth", "Current border line width", 2, 1, 10);

        finalBorderLineEnabled = new BooleanOption(CATEGORY, "finalBorderLineEnabled", "Final border line", true);
        finalBorderLineOpacity = new FloatOption(CATEGORY, "finalBorderLineOpacity", "Final border line opacity", 0.70f, 0.0f, 1.0f, 0.05f, 2);
        finalBorderLineWidth = new IntegerOption(CATEGORY, "finalBorderLineWidth", "Final border line width", 2, 1, 10);

        clickToPlaceEnabled = new BooleanOption(CATEGORY, "clickToPlaceEnabled", "Fullscreen click-to-place waypoint", true);
        clickToPlaceAudience = new EnumOption<>(CATEGORY, "clickToPlaceAudience", "Click-to-place audience", Audience.ALL);
        clickToPlaceColorHex = new CustomTextOption(CATEGORY, "clickToPlaceColorHex", "Click-to-place color (#RRGGBB)", "#00FF00");

        clickToPlaceTtlSeconds = new IntegerOption(CATEGORY, "clickToPlaceTtlSeconds", "Click-to-place expires after (seconds)", 120, 0, 3600);
        clickToPlaceShiftTtlSeconds = new IntegerOption(CATEGORY, "clickToPlaceShiftTtlSeconds", "Shift + click expires after (seconds)", 30, 0, 3600);
        clickToPlaceCtrlTtlSeconds = new IntegerOption(CATEGORY, "clickToPlaceCtrlTtlSeconds", "Ctrl + click expires after (seconds)", 300, 0, 86400);

        directionLineEnabled = new BooleanOption(CATEGORY, "directionLineEnabled", "Direction line to final border", true);
        directionLineMode = new EnumOption<>(CATEGORY, "directionLineMode", "Direction line mode", DirectionLineMode.EDGE);
        directionLineWidthBlocks = new IntegerOption(CATEGORY, "directionLineWidthBlocks", "Direction line width (blocks)", 3, 1, 32);
        directionLineColorHex = new CustomTextOption(CATEGORY, "directionLineColorHex", "Direction line color (#RRGGBB)", "#00FF00");
        directionLineOpacity = new FloatOption(CATEGORY, "directionLineOpacity", "Direction line opacity", 0.85f, 0.0f, 1.0f, 0.05f, 2);
    }

    public static int getClickToPlaceColor() {
        return parseHexColor(clickToPlaceColorHex.get(), clickToPlaceColorHex.getDefaultValue());
    }

    public static int getDirectionLineColor() {
        return parseHexColor(directionLineColorHex.get(), directionLineColorHex.getDefaultValue());
    }

    private static int parseHexColor(String raw, String fallback) {
        String candidate = normalizeHex(raw);
        if (candidate == null || !HEX_COLOR.matcher(candidate).matches()) {
            candidate = normalizeHex(fallback);
        }
        if (candidate == null || !HEX_COLOR.matcher(candidate).matches()) {
            candidate = "00FF00";
        }
        candidate = candidate.replace("#", "").trim();
        return (int)Long.parseLong(candidate, 16);
    }

    private static String normalizeHex(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1);
        }
        return trimmed.toUpperCase(Locale.ROOT);
    }
}
