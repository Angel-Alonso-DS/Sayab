package app.sayab.ui.agenda;

import javafx.collections.ListChangeListener;
import javafx.event.EventHandler;
import javafx.geometry.HPos;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * A field with its results in a list that floats under it: nothing below moves. It is a node of
 * the page and not a window of its own, so it never stays in sight over the lock screen.
 */
final class SearchBox extends Region {

    private static final double GAP = 4;
    private static final double TALLEST = 320;

    private final TextField field;
    private final ScrollPane list;
    private boolean closed;
    private boolean justClosed;

    SearchBox(TextField field, VBox results) {
        this.field = field;
        this.list = new ScrollPane(results);
        list.setFitToWidth(true);
        list.getStyleClass().add("resultados");
        list.setManaged(false);
        getChildren().addAll(field, list);
        // Over what comes after it in the page.
        setViewOrder(-1);
        results.getChildren().addListener(
                (ListChangeListener<Node>) change -> show());
        field.textProperty().addListener((observed, old, now) -> reopen());
        field.setOnMousePressed(event -> reopen());
        show();
    }

    private void reopen() {
        closed = false;
        show();
    }

    private void show() {
        list.setVisible(!closed && !((VBox) list.getContent()).getChildren().isEmpty());
        requestLayout();
    }

    /** Esc and a click anywhere else close the list while {@code page} is shown. */
    void closeFrom(Node page) {
        // On the whole window: the focus, and the click, may be outside the page.
        EventHandler<KeyEvent> escape = event -> {
            if (event.getCode() == KeyCode.ESCAPE && list.isVisible()) {
                close();
                event.consume();
            }
        };
        EventHandler<MouseEvent> outside = event -> {
            justClosed = false;
            if (list.isVisible() && !holds(event.getTarget())) {
                justClosed = true;
                close();
            }
        };
        page.sceneProperty().addListener((observed, old, now) -> {
            if (old != null) {
                old.removeEventFilter(KeyEvent.KEY_PRESSED, escape);
                old.removeEventFilter(MouseEvent.MOUSE_PRESSED, outside);
            }
            if (now != null) {
                now.addEventFilter(KeyEvent.KEY_PRESSED, escape);
                now.addEventFilter(MouseEvent.MOUSE_PRESSED, outside);
            }
        });
    }

    /** Whether the press of the click now under way closed the list. */
    boolean justClosed() {
        return justClosed;
    }

    private void close() {
        closed = true;
        show();
    }

    private boolean holds(Object target) {
        for (Node node = target instanceof Node n ? n : null; node != null;
                node = node.getParent()) {
            if (node == this) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected double computePrefWidth(double height) {
        return field.prefWidth(height);
    }

    @Override
    protected double computePrefHeight(double width) {
        return field.prefHeight(width);
    }

    @Override
    protected double computeMinHeight(double width) {
        return computePrefHeight(width);
    }

    @Override
    protected double computeMaxHeight(double width) {
        return computePrefHeight(width);
    }

    @Override
    protected void layoutChildren() {
        double height = field.prefHeight(getWidth());
        layoutInArea(field, 0, 0, getWidth(), height, 0, HPos.LEFT,
                VPos.TOP);
        list.resizeRelocate(0, height + GAP, getWidth(),
                Math.min(TALLEST, list.prefHeight(getWidth())));
    }
}
