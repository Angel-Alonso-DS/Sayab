package app.sayab.ui.common;

/**
 * How the window opens: maximized. The position and size are those it goes back to when restored,
 * the design size centred in the usable area, or the whole area when the design does not fit in it.
 * The smallest size in which everything fits is the minimum, or the usable area when that is
 * smaller (D-039).
 */
public record WindowFit(boolean fits, double x, double y, double width, double height,
        double minWidth, double minHeight) {

    public static final double MIN_WIDTH = 1200;
    public static final double MIN_HEIGHT = 640;
    private static final double DESIGN_WIDTH = 1280;
    private static final double DESIGN_HEIGHT = 832;

    /** From the usable area of the screen (its visual bounds), the task bar left out. */
    public static WindowFit of(double usableX, double usableY, double usableWidth,
            double usableHeight) {
        boolean design = usableWidth >= DESIGN_WIDTH && usableHeight >= DESIGN_HEIGHT;
        double width = design ? DESIGN_WIDTH : usableWidth;
        double height = design ? DESIGN_HEIGHT : usableHeight;
        return new WindowFit(usableWidth >= MIN_WIDTH && usableHeight >= MIN_HEIGHT,
                usableX + Math.floor((usableWidth - width) / 2),
                usableY + Math.floor((usableHeight - height) / 2), width, height,
                Math.min(MIN_WIDTH, usableWidth), Math.min(MIN_HEIGHT, usableHeight));
    }
}
