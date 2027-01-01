package app.sayab.ui.common;

/**
 * Where the window opens: over the whole usable area of the screen. The smallest size in which
 * everything fits is the minimum, or the usable area when that is smaller (D-039).
 */
public record WindowFit(boolean fits, double x, double y, double width, double height,
        double minWidth, double minHeight) {

    public static final double MIN_WIDTH = 1200;
    public static final double MIN_HEIGHT = 640;

    /** From the usable area of the screen (its visual bounds), the task bar left out. */
    public static WindowFit of(double usableX, double usableY, double usableWidth,
            double usableHeight) {
        return new WindowFit(usableWidth >= MIN_WIDTH && usableHeight >= MIN_HEIGHT,
                usableX, usableY, usableWidth, usableHeight,
                Math.min(MIN_WIDTH, usableWidth), Math.min(MIN_HEIGHT, usableHeight));
    }
}
