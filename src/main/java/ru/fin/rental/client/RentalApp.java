package ru.fin.rental.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import javafx.application.Application;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.*;
import javafx.collections.transformation.*;
import javafx.geometry.Insets;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

public class RentalApp extends Application {
  final Api api;

  public RentalApp() {
    this(new Api());
  }

  RentalApp(Api api) {
    this.api = api;
  }

  final BorderPane root = new BorderPane();
  Stage stage;
  boolean admin;
  String path;
  TableView<JsonNode> table;
  static final Map<String, String> titles =
      Map.of(
          "inventory",
          "Инвентарь",
          "customer",
          "Клиенты",
          "loans",
          "Выдачи и возвраты",
          "category",
          "Категории",
          "tariff",
          "Тарифы",
          "model",
          "Модели",
          "users",
          "Пользователи");
  static final Map<String, String> fields =
      Map.of(
          "category",
          "name",
          "customer",
          "name phone",
          "tariff",
          "name rate deposit",
          "model",
          "name category_id tariff_id",
          "inventory",
          "code model_id condition");
  static final Map<String, String> columns =
      Map.of(
          "category",
          "id name",
          "customer",
          "id name phone",
          "tariff",
          "id name rate deposit",
          "model",
          "id name category tariff",
          "inventory",
          "id code model category rate deposit condition status",
          "loans",
          "id rental customer code model login issued_at due_at returned_at rate deposit cost"
              + " status",
          "users",
          "id login role");

  public static void main(String[] args) {
    launch(args);
  }

  @Override
  public void start(Stage s) {
    stage = s;
    stage.setTitle("Пункт проката спортивного инвентаря");
    Scene scene = new Scene(root, 1100, 660);
    scene
        .getStylesheets()
        .add(Objects.requireNonNull(getClass().getResource("/client.css")).toExternalForm());
    stage.setScene(scene);
    login();
    stage.show();
  }

  void alert(String title, String text) {
    Alert a = new Alert(Alert.AlertType.INFORMATION, text, ButtonType.OK);
    a.initOwner(stage);
    a.setHeaderText(title);
    a.showAndWait();
  }

  void safe(Runnable action) {
    try {
      action.run();
    } catch (RuntimeException e) {
      alert("Операция не выполнена", Objects.toString(e.getMessage(), "Обновите данные."));
    }
  }

  Button button(String title, Runnable action) {
    Button b = new Button(title);
    b.setOnAction(e -> safe(action));
    return b;
  }

  VBox panel(String title, Node... nodes) {
    Label heading = new Label(title);
    heading.getStyleClass().add("heading");
    VBox box = new VBox(12, heading);
    box.getChildren().addAll(nodes);
    box.setPadding(new Insets(22));
    return box;
  }

  void login() {
    api.logout();
    root.setTop(null);
    TextField name = new TextField();
    name.setPromptText("Логин");
    name.setMaxWidth(340);
    PasswordField pass = new PasswordField();
    pass.setPromptText("Пароль");
    pass.setMaxWidth(340);
    Button enter =
        button(
            "Войти",
            () -> {
              api.login(name.getText().trim(), pass.getText());
              JsonNode me = api.get("/me");
              String role = me.path("role").asText();
              if (role.equals("PENDING")) {
                api.logout();
                alert("Заявка зарегистрирована", "Дождитесь назначения роли администратором.");
                return;
              }
              admin = role.equals("ADMIN");
              menu(me.path("login").asText());
              open("inventory");
            });
    enter.setDefaultButton(true);
    Button register =
        button(
            "Зарегистрироваться",
            () -> {
              api.logout();
              api.call(
                  "POST",
                  "/register",
                  Map.of("login", name.getText().trim(), "password", pass.getText()));
              alert("Регистрация завершена", "Администратор должен назначить вам роль.");
              pass.clear();
            });
    root.setCenter(
        panel(
            "Пункт проката",
            new Label("Вход для сотрудников"),
            name,
            pass,
            new HBox(8, enter, register)));
  }

  void menu(String login) {
    Menu sections = new Menu("Рабочее место");
    for (String key : List.of("inventory", "customer", "loans", "category", "tariff", "model"))
      sections.getItems().add(item(titles.get(key), () -> open(key)));
    if (admin) sections.getItems().add(item(titles.get("users"), () -> open("users")));
    sections.getItems().add(item("Статистика", this::statistics));
    Menu info = new Menu("Справка");
    info.getItems().add(item("Об авторе", this::author));
    Menu account = new Menu(login);
    account.getItems().add(item("Выйти", this::login));
    root.setTop(new MenuBar(sections, info, account));
  }

  MenuItem item(String title, Runnable action) {
    MenuItem i = new MenuItem(title);
    i.setOnAction(e -> safe(action));
    return i;
  }

  void author() {
    root.setCenter(
        panel(
            "Об авторе",
            new Label("Автор проекта · mentalllka"),
            new Label("Финансовый университет при Правительстве Российской Федерации"),
            new Label("github.com/mentalllka"),
            new Label(
                "Учебный опыт: разработка на Java, работа с PostgreSQL, модульное тестирование."),
            new Label(
                "Работа над проектом: план и ТЗ — 25.10.2026, сборка представленной версии —"
                    + " 29.11.2026.")));
  }

  void statistics() {
    var s = api.get("/stats");
    VBox box = panel("Статистика пункта проката");
    for (String k : List.of("users", "issued", "overdue", "avg_hours", "wait_hours", "revenue"))
      box.getChildren().add(new Label(Labels.names.get(k) + "   " + s.path(k).asText("—")));
    root.setCenter(box);
  }

  void open(String key) {
    String endpoint = fields.containsKey(key) ? "/data/" + key : "/" + key;
    JsonNode rows = api.get(endpoint);
    path = endpoint;
    table = new TableView<>();
    table.setPlaceholder(new Label("Записей по запросу нет"));
    for (String field : columns.get(key).split(" ")) {
      TableColumn<JsonNode, JsonNode> c = new TableColumn<>(Labels.names.get(field));
      c.setCellValueFactory(v -> new ReadOnlyObjectWrapper<>(v.getValue().path(field)));
      c.setCellFactory(
          col ->
              new TableCell<>() {
                @Override
                protected void updateItem(JsonNode v, boolean empty) {
                  super.updateItem(v, empty);
                  setText(empty || v == null ? null : Labels.display(field, v.asText("")));
                }
              });
      c.setComparator(
          (a, b) -> {
            if (a.isNull() || b.isNull()) return Boolean.compare(b.isNull(), a.isNull());
            if (a.isNumber() && b.isNumber()) return a.decimalValue().compareTo(b.decimalValue());
            if (field.endsWith("_at"))
              return Instant.parse(a.asText()).compareTo(Instant.parse(b.asText()));
            return Labels.display(field, a.asText())
                .compareToIgnoreCase(Labels.display(field, b.asText()));
          });
      c.setPrefWidth(field.endsWith("_at") ? 150 : field.equals("id") ? 52 : 120);
      table.getColumns().add(c);
    }
    ObservableList<JsonNode> data = FXCollections.observableArrayList();
    rows.forEach(data::add);
    FilteredList<JsonNode> filtered = new FilteredList<>(data);
    SortedList<JsonNode> sorted = new SortedList<>(filtered);
    sorted.comparatorProperty().bind(table.comparatorProperty());
    table.setItems(sorted);
    TextField search = new TextField();
    search.setPromptText("Поиск по таблице");
    search
        .textProperty()
        .addListener(
            (o, old, q) ->
                filtered.setPredicate(
                    row ->
                        Arrays.stream(columns.get(key).split(" "))
                            .anyMatch(
                                f ->
                                    Labels.display(f, row.path(f).asText(""))
                                        .toLowerCase(Locale.ROOT)
                                        .contains(q.trim().toLowerCase(Locale.ROOT)))));
    HBox actions = new HBox(8, button("Обновить", () -> open(key)));
    if (fields.containsKey(key) && (admin || key.equals("customer")))
      actions
          .getChildren()
          .addAll(
              button("Добавить", () -> edit(key, null)),
              button("Изменить", () -> edit(key, selected())),
              button(
                  "Удалить",
                  () -> {
                    var row = selected();
                    if (confirm("Удалить запись № " + row.path("id") + "?")) {
                      api.call("DELETE", path + "/" + row.path("id"), null);
                      open(key);
                    }
                  }));
    if (key.equals("loans"))
      actions
          .getChildren()
          .addAll(
              button("Оформить выдачу", this::issue), button("Принять экземпляр", this::receive));
    if (key.equals("users")) actions.getChildren().add(button("Назначить роль", this::role));
    VBox box = panel(titles.get(key), search, actions, table);
    VBox.setVgrow(table, Priority.ALWAYS);
    root.setCenter(box);
  }

  JsonNode selected() {
    var row = table.getSelectionModel().getSelectedItem();
    if (row == null) throw new IllegalArgumentException("Выберите строку в таблице.");
    return row;
  }

  boolean confirm(String s) {
    return new Alert(Alert.AlertType.CONFIRMATION, s, ButtonType.OK, ButtonType.CANCEL)
            .showAndWait()
            .orElse(ButtonType.CANCEL)
        == ButtonType.OK;
  }

  record Choice(String value, String label) {
    @Override
    public String toString() {
      return label;
    }
  }

  ComboBox<Choice> options(List<Choice> list, String initial) {
    var c = new ComboBox<>(FXCollections.observableArrayList(list));
    list.stream().filter(x -> x.value().equals(initial)).findFirst().ifPresent(c::setValue);
    c.setMaxWidth(Double.MAX_VALUE);
    return c;
  }

  List<Choice> lookup(String key, String label) {
    var result = new ArrayList<Choice>();
    api.get("/data/" + key)
        .forEach(
            r ->
                result.add(
                    new Choice(
                        r.path("id").asText(), r.path(label).asText() + " · № " + r.path("id"))));
    return result;
  }

  String value(ComboBox<Choice> c) {
    if (c.getValue() == null) throw new IllegalArgumentException("Заполните выпадающие списки.");
    return c.getValue().value();
  }

  List<Choice> states(String... keys) {
    return Arrays.stream(keys).map(k -> new Choice(k, Labels.states.get(k))).toList();
  }

  void dialog(String title, VBox content, Runnable save) {
    Dialog<Void> d = new Dialog<>();
    d.initOwner(stage);
    d.setTitle(title);
    d.getDialogPane().setContent(content);
    d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    d.getDialogPane()
        .lookupButton(ButtonType.OK)
        .addEventFilter(
            javafx.event.ActionEvent.ACTION,
            e -> {
              try {
                save.run();
              } catch (RuntimeException err) {
                e.consume();
                alert("Проверьте данные", err.getMessage());
              }
            });
    d.showAndWait();
  }

  void edit(String key, JsonNode row) {
    VBox form = new VBox(7);
    var inputs = new LinkedHashMap<String, Supplier<String>>();
    for (String f : fields.get(key).split(" ")) {
      form.getChildren().add(new Label(Labels.names.get(f)));
      String initial = row == null ? "" : row.path(f).asText();
      if (f.endsWith("_id") || f.equals("condition")) {
        var list =
            f.equals("condition")
                ? states("READY", "REPAIR")
                : lookup(f.replace("_id", ""), "name");
        var c = options(list, initial);
        form.getChildren().add(c);
        inputs.put(f, () -> value(c));
      } else {
        var t = new TextField(initial);
        form.getChildren().add(t);
        inputs.put(f, t::getText);
      }
    }
    dialog(
        row == null ? "Новая запись" : "Изменение записи",
        form,
        () -> {
          Map<String, String> body = new LinkedHashMap<>();
          inputs.forEach((f, v) -> body.put(f, v.get()));
          api.call(
              row == null ? "POST" : "PUT", row == null ? path : path + "/" + row.path("id"), body);
          open(key);
        });
  }

  void issue() {
    var clients = options(lookup("customer", "name"), "");
    var list = new ListView<Choice>();
    list.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
    api.get("/data/inventory")
        .forEach(
            r -> {
              if (r.path("status").asText().equals("READY"))
                list.getItems()
                    .add(
                        new Choice(
                            r.path("id").asText(),
                            r.path("code").asText() + " · " + r.path("model").asText()));
            });
    list.setPrefHeight(180);
    var hours = new Spinner<Integer>(1, 8760, 2);
    dialog(
        "Выдача",
        new VBox(
            8,
            new Label("Клиент"),
            clients,
            new Label("Экземпляры (⌘ или Ctrl для выбора нескольких)"),
            list,
            new Label("Срок аренды в часах"),
            hours),
        () -> {
          var ids =
              list.getSelectionModel().getSelectedItems().stream()
                  .map(c -> Long.parseLong(c.value()))
                  .toList();
          api.call(
              "POST",
              "/loans",
              Map.of(
                  "customerId",
                  Long.parseLong(value(clients)),
                  "items",
                  ids,
                  "due",
                  Instant.now().plus(Duration.ofHours(hours.getValue())).toString()));
          open("loans");
        });
  }

  void receive() {
    var row = selected();
    var condition = options(states("READY", "REPAIR"), "READY");
    dialog(
        "Возврат " + row.path("code").asText(),
        new VBox(8, new Label("Состояние после осмотра"), condition),
        () -> {
          var r =
              api.call("POST", "/returns/" + row.path("id"), Map.of("condition", value(condition)));
          open("loans");
          alert(
              "Возврат оформлен", "Начислено: " + r.path("cost").decimalValue().setScale(2) + " ₽");
        });
  }

  void role() {
    var row = selected();
    var role = options(states("PENDING", "OPERATOR", "ADMIN"), row.path("role").asText());
    dialog(
        "Назначение роли",
        new VBox(8, new Label(row.path("login").asText()), role),
        () -> {
          api.call("PUT", "/users/" + row.path("id"), Map.of("role", value(role)));
          open("users");
        });
  }
}
