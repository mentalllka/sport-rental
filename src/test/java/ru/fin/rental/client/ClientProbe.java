package ru.fin.rental.client;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javax.imageio.ImageIO;

public class ClientProbe {
  static void screenshot(RentalApp app, String name) throws Exception {
    app.root.applyCss();
    app.root.layout();
    WritableImage snap = app.root.snapshot(null, null);
    int w = (int) snap.getWidth(), h = (int) snap.getHeight();
    int[] pixels = new int[w * h];
    snap.getPixelReader().getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), pixels, 0, w);
    var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    image.setRGB(0, 0, w, h, pixels, 0, w);
    Path dir = Path.of("target", "screens");
    Files.createDirectories(dir);
    ImageIO.write(image, "png", dir.resolve(name + ".png").toFile());
  }

  // Вложенный цикл JavaFX обрабатывает действия, пока открыто модальное окно.
  static void submitDialog(Runnable open, java.util.function.Consumer<VBox> fill) {
    var result = new CompletableFuture<Void>();
    Platform.runLater(() -> {
      DialogPane pane = (DialogPane) javafx.stage.Window.getWindows().stream()
          .filter(w -> w.isShowing() && w.getScene().getRoot() instanceof DialogPane)
          .findFirst().orElseThrow().getScene().getRoot();
      try {
        fill.accept((VBox) pane.getContent());
        ((Button) pane.lookupButton(ButtonType.OK)).fire();
        result.complete(null);
      } catch (Throwable e) {
        ((Button) pane.lookupButton(ButtonType.CANCEL)).fire();
        result.completeExceptionally(e);
      }
    });
    open.run();
    result.join();
  }

  static void checkOperatorForms(RentalApp app) {
    app.open("customer");
    submitDialog(() -> app.edit("customer", null), form -> {
      ((TextField) form.getChildren().get(1)).setText("Клиент проверки");
      ((TextField) form.getChildren().get(3)).setText("70000000009");
    });
    assertTrue(app.table.getItems().stream().anyMatch(r -> r.path("phone").asText().equals("70000000009")));
    app.open("inventory");
    app.table.getSelectionModel().selectFirst();
    var original = app.selected();
    submitDialog(() -> app.edit("inventory", original), form -> {
      assertEquals(original.path("code").asText(), ((TextField) form.getChildren().get(1)).getText());
      ((TextField) form.getChildren().get(1)).setText("Л-ИСП");
    });
    assertTrue(app.table.getItems().stream().anyMatch(r -> r.path("code").asText().equals("Л-ИСП")));
    app.open("loans");
    submitDialog(app::issue, form -> {
      ((ComboBox<?>) form.getChildren().get(1)).getSelectionModel().selectFirst();
      ListView<?> items=(ListView<?>)form.getChildren().get(3);
      assertEquals(1,items.getItems().size());
      items.getSelectionModel().selectFirst();
    });
    assertEquals(3, app.table.getItems().size());
    assertEquals("ACTIVE", app.table.getItems().getFirst().path("status").asText());
  }

  public static void run(String root) throws Exception {
    System.setProperty("glass.platform", "Monocle");
    System.setProperty("monocle.platform", "Headless");
    System.setProperty("prism.order", "sw");
    Platform.startup(() -> Platform.setImplicitExit(false));
    var done = new CompletableFuture<Void>();
    Platform.runLater(
        () -> {
          Stage stage = new Stage();
          try {
            RentalApp app = new RentalApp(new Api(root));
            app.start(stage);
            screenshot(app, "login");
            var form = (VBox) app.root.getCenter();
            ((TextField) form.getChildren().get(2)).setText("admin");
            ((PasswordField) form.getChildren().get(3)).setText("example-test-password");
            ((Button) ((javafx.scene.layout.HBox) form.getChildren().get(4)).getChildren().get(0))
                .fire();
            assertEquals(2, app.table.getItems().size());
            screenshot(app, "catalog");
            TextField search = (TextField) ((VBox) app.root.getCenter()).getChildren().get(1);
            search.setText("Л-02");
            assertEquals(1, app.table.getItems().size());
            search.setText("несуществующий");
            assertTrue(app.table.getItems().isEmpty());
            app.open("loans");
            assertEquals(2, app.table.getItems().size());
            screenshot(app, "loans");
            app.statistics();
            screenshot(app, "statistics");
            app.author();
            screenshot(app, "author");
            checkOperatorForms(app);
            done.complete(null);
          } catch (Throwable e) {
            done.completeExceptionally(e);
          } finally {
            stage.close();
          }
        });
    try {
      done.get(45, TimeUnit.SECONDS);
    } finally {
      Platform.exit();
    }
  }
}
