package app.sayab.ui.common;

/** The smallest window in which everything fits, and the size to open with (D-039). */
public record WindowFit(boolean fits, double width, double height) {

    public static final double MIN_WIDTH = 1200;
    public static final double MIN_HEIGHT = 640;
    private static final double DESIGN_WIDTH = 1280;
    private static final double DESIGN_HEIGHT = 832;

    /** From the usable area of the screen, the task bar left out. */
    public static WindowFit of(double usableWidth, double usableHeight) {
        return new WindowFit(usableWidth >= MIN_WIDTH && usableHeight >= MIN_HEIGHT,
                Math.min(DESIGN_WIDTH, usableWidth), Math.min(DESIGN_HEIGHT, usableHeight));
    }
}
