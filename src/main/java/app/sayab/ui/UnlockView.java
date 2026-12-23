package app.sayab.ui;

import java.util.function.Consumer;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Asks for the database password. Provisional until key management is designed (C4). */
final class UnlockView extends StackPane {

    private final PasswordField password = new PasswordField();
    private final Button open = new Button();
    private final ProgressIndicator progress = new ProgressIndicator();
    private final Label message = new Label();

    UnlockView(boolean newDatabase, Consumer<char[]> onSubmit) {
        getStyleClass().add("unlock");
        Label product = new Label("Sayab");
        product.getStyleClass().add("product-name");
        Label explanation = new Label(newDatabase
                ? "Elige una contraseña para crear la base de prueba con datos ficticios."
                : "Escribe la contraseña de la base.");
        explanation.setWrapText(true);
        password.setPromptText("Contraseña");
        open.setText(newDatabase ? "Crear base de prueba" : "Abrir");
        open.getStyleClass().add("primary-button");
        open.setDefaultButton(true);
        open.disableProperty().bind(password.textProperty().isEmpty()
                .or(progress.visibleProperty()));
        open.setOnAction(event -> {
            // getText() returns a String that cannot be wiped from memory.
            char[] value = password.getText().toCharArray();
            password.clear();
            onSubmit.accept(value);
        });
        progress.setVisible(false);
        message.getStyleClass().add("error-message");

        VBox card = new VBox(product, explanation, password, open, progress, message);
        card.getStyleClass().add("unlock-card");
        card.setAlignment(Pos.CENTER);
        card.setMaxSize(420, VBox.USE_PREF_SIZE);
        getChildren().add(card);
    }

    void setBusy(boolean busy) {
        progress.setVisible(busy);
        password.setDisable(busy);
        if (busy) {
            message.setText("");
        }
    }

    void showError(String text) {
        setBusy(false);
        message.setText(text);
        password.requestFocus();
    }
}
