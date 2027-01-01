package app.sayab.ui.common;

import java.util.function.Consumer;
import java.util.function.Function;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** The tables of the design (§5): a row opens what it names. As tall as their rows. */
public final class Tables {

    private static final double ROW = 40;
    private static final double HEADER = 38;

    private Tables() {
    }

    public static <T> TableView<T> of(ObservableList<T> rows, Consumer<T> open, String empty) {
        TableView<T> table = new TableView<>(rows);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setFixedCellSize(ROW);
        table.setPlaceholder(Widgets.label(empty, "secundario"));
        // Room for the header, the rows, the border and one line when there are none.
        var height = Bindings.createDoubleBinding(
                () -> HEADER + ROW * Math.max(1, rows.size()) + 8, rows);
        table.prefHeightProperty().bind(height);
        table.minHeightProperty().bind(height);
        table.setRowFactory(view -> {
            TableRow<T> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                // A button inside the row does its own thing.
                for (Node node = (Node) event.getTarget(); node != null && node != row;
                        node = node.getParent()) {
                    if (node instanceof ButtonBase) {
                        return;
                    }
                }
                if (!row.isEmpty()) {
                    open.accept(row.getItem());
                }
            });
            return row;
        });
        table.setOnKeyPressed(event -> {
            T selected = table.getSelectionModel().getSelectedItem();
            if (event.getCode() == KeyCode.ENTER && selected != null) {
                open.accept(selected);
            }
        });
        return table;
    }

    /**
     * For a table that takes the height left to it and scrolls on its own, instead of being as
     * tall as its rows. It asks for no more than {@code rows} of them.
     */
    public static void fillHeight(TableView<?> table, int rows) {
        table.prefHeightProperty().unbind();
        table.minHeightProperty().unbind();
        double least = HEADER + ROW * rows + 8;
        table.setMinHeight(least);
        table.setPrefHeight(least);
        table.setMaxHeight(Double.MAX_VALUE);
        VBox.setVgrow(table, Priority.ALWAYS);
    }

    public static <T> void column(TableView<T> table, String title, double width,
            Function<T, String> value) {
        column(table, title, width, item -> (Node) null, value);
    }

    /** A column whose cells are drawn. */
    public static <T> void drawn(TableView<T> table, String title, double width,
            Function<T, Node> drawing) {
        column(table, title, width, drawing, item -> null);
    }

    private static <T> void column(TableView<T> table, String title, double width,
            Function<T, Node> drawing, Function<T, String> value) {
        TableColumn<T, T> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setSortable(false);
        column.setReorderable(false);
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        column.setCellFactory(view -> new TableCell<>() {
            @Override
            protected void updateItem(T item, boolean none) {
                super.updateItem(item, none);
                setText(none || item == null ? null : value.apply(item));
                setGraphic(none || item == null ? null : drawing.apply(item));
            }
        });
        table.getColumns().add(column);
    }
}
