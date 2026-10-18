package com.ronaldcolocho.guerrerobarbershop.util;

import android.graphics.Color;

/**
 * Maps level names to their representative colors.
 * Used throughout the Game UI for badges, progress bars, etc.
 */
public final class LevelColor {

    // Bronze
    private static final int BRONZE = Color.rgb(205, 127, 50);
    // Silver
    private static final int SILVER = Color.rgb(192, 192, 192);
    // Gold
    private static final int GOLD = Color.rgb(212, 175, 55);
    // Diamond
    private static final int DIAMOND = Color.rgb(185, 242, 255);

    private LevelColor() {}

    /**
     * Returns the color integer for a given level name.
     * Defaults to Bronze if not recognized.
     */
    public static int getColorInt(String levelName) {
        if (levelName == null) return BRONZE;
        switch (levelName.toLowerCase()) {
            case "bronce":
                return BRONZE;
            case "plata":
                return SILVER;
            case "oro":
                return GOLD;
            case "diamante":
                return DIAMOND;
            default:
                return BRONZE;
        }
    }

    /**
     * Returns the hex color string for a given level name.
     */
    public static String getColorHex(String levelName) {
        return String.format("#%06X", 0xFFFFFF & getColorInt(levelName));
    }
}