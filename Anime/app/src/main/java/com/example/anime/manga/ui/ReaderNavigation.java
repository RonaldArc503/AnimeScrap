package com.example.anime.manga.ui;

/** Physical horizontal direction for chronological page/chapter navigation. */
public final class ReaderNavigation {
    private ReaderNavigation() {}

    public static int forwardDirection(boolean rightToLeft) {
        return rightToLeft ? -1 : 1;
    }

    public static int pageDeltaForTap(boolean rightToLeft, boolean leftSide) {
        return (leftSide ? -1 : 1) * forwardDirection(rightToLeft);
    }
}
