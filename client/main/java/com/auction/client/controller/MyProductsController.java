package com.auction.client.controller;

import com.auction.client.model.MyProductStore;
import com.auction.client.util.SceneNavigator;
import com.auction.common.model.item.Art;
import com.auction.common.model.item.Electronics;
import com.auction.common.model.item.Item;
import com.auction.common.model.item.Vehicle;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.UUID;

public class MyProductsController {
    private static final String TYPE_ELECTRONICS = "Điện tử";
    private static final String TYPE_ART = "Nghệ thuật";
    private static final String TYPE_VEHICLE = "Xe cộ";

    @FXML private ComboBox<String> itemTypeCombo;
    @FXML private TextField itemTitleField;
    @FXML private TextField itemPriceField;
    @FXML private TextArea itemDescriptionField;
    @FXML private VBox electronicsFields;
    @FXML private TextField brandField;
    @FXML private TextField electronicsModelField;
    @FXML private TextField warrantyField;
    @FXML private VBox artFields;
    @FXML private TextField artistField;
    @FXML private TextField yearCreatedField;
    @FXML private TextField mediumField;
    @FXML private VBox vehicleFields;
    @FXML private TextField makeField;
    @FXML private TextField vehicleModelField;
    @FXML private TextField manufacturingYearField;
    @FXML private TextField mileageField;
    @FXML private Label createItemMessage;
    @FXML private VBox myProductsList;
    @FXML private Button homeNav;
    @FXML private Button myProductsNav;

    @FXML
    private void initialize() {
        itemTypeCombo.getItems().addAll(TYPE_ELECTRONICS, TYPE_ART, TYPE_VEHICLE);
        itemTypeCombo.valueProperty().addListener((obs, oldVal, newVal) -> updateTypeFields(newVal));
        updateTypeFields(null);
        renderMyProducts();
    }

    @FXML
    private void handleHome() throws IOException {
        SceneNavigator.goHome(homeNav);
    }

    @FXML
    private void handleMyProducts() {
        // đang ở màn này
    }

    @FXML
    private void handleJoining() throws IOException {
        SceneNavigator.goHome(homeNav);
    }

    @FXML
    private void handleHistory() throws IOException {
        SceneNavigator.goHome(homeNav);
    }

    @FXML
    private void handleWallet() throws IOException {
        SceneNavigator.goHome(homeNav);
    }

    @FXML
    private void handleProfile() throws IOException {
        SceneNavigator.goHome(homeNav);
    }

    @FXML
    private void handleLogout() throws IOException {
        SceneNavigator.switchRoot(homeNav, "/com/auction/client/fxml/Login.fxml", "Auction System — Đăng nhập");
    }

    @FXML
    private void handleCreateItem() {
        String type = itemTypeCombo.getValue();
        String title = text(itemTitleField);
        String description = itemDescriptionField.getText() == null ? "" : itemDescriptionField.getText().trim();
        String priceText = text(itemPriceField);

        if (type == null || type.isBlank()) {
            showCreateMessage("Vui lòng chọn loại sản phẩm.", false);
            return;
        }
        if (title.isEmpty() || priceText.isEmpty()) {
            showCreateMessage("Vui lòng nhập tên sản phẩm và giá khởi điểm.", false);
            return;
        }

        double price;
        try {
            price = Double.parseDouble(priceText.replace(".", "").replace(",", ""));
        } catch (NumberFormatException e) {
            showCreateMessage("Giá khởi điểm không hợp lệ.", false);
            return;
        }
        if (price <= 0) {
            showCreateMessage("Giá khởi điểm phải lớn hơn 0.", false);
            return;
        }

        try {
            MyProductStore.add(buildItem(type, title, description, price));
        } catch (IllegalArgumentException e) {
            showCreateMessage(e.getMessage(), false);
            return;
        }

        clearCreateForm();
        showCreateMessage("Đã tạo sản phẩm \"" + title + "\".", true);
        renderMyProducts();
    }

    private void updateTypeFields(String type) {
        setVisible(electronicsFields, TYPE_ELECTRONICS.equals(type));
        setVisible(artFields, TYPE_ART.equals(type));
        setVisible(vehicleFields, TYPE_VEHICLE.equals(type));
        hideCreateMessage();
    }

    private Item buildItem(String type, String title, String description, double price) {
        String id = UUID.randomUUID().toString();
        String sellerId = "me";
        return switch (type) {
            case TYPE_ELECTRONICS -> new Electronics(
                    id, title, description, price, sellerId,
                    required(brandField, "thương hiệu"),
                    required(electronicsModelField, "model"),
                    parseInt(warrantyField, "số tháng bảo hành"));
            case TYPE_ART -> new Art(
                    id, title, description, price, sellerId,
                    required(artistField, "nghệ sĩ"),
                    parseInt(yearCreatedField, "năm sáng tác"),
                    required(mediumField, "chất liệu"));
            case TYPE_VEHICLE -> new Vehicle(
                    id, title, description, price, sellerId,
                    required(makeField, "hãng xe"),
                    required(vehicleModelField, "dòng xe"),
                    parseInt(manufacturingYearField, "năm sản xuất"),
                    parseDouble(mileageField, "số km"));
            default -> throw new IllegalArgumentException("Loại sản phẩm không hỗ trợ.");
        };
    }

    private void renderMyProducts() {
        myProductsList.getChildren().clear();
        if (MyProductStore.items().isEmpty()) {
            Label empty = new Label("Chưa có sản phẩm nào. Tạo sản phẩm ở form phía trên.");
            empty.getStyleClass().add("product-row-meta");
            myProductsList.getChildren().add(empty);
            return;
        }
        for (Item item : MyProductStore.items()) {
            VBox row = new VBox(4);
            row.getStyleClass().add("product-row");
            Label name = new Label(item.getTitle());
            name.getStyleClass().add("product-row-title");
            Label meta = new Label(categoryLabel(item) + "  ·  " + formatVnd(item.getStartingPrice())
                    + "  ·  " + extraSummary(item));
            meta.getStyleClass().add("product-row-meta");
            meta.setWrapText(true);
            row.getChildren().addAll(name, meta);
            myProductsList.getChildren().add(row);
        }
    }

    private static String categoryLabel(Item item) {
        return switch (item.getCategory()) {
            case "ELECTRONICS" -> TYPE_ELECTRONICS;
            case "ART" -> TYPE_ART;
            case "VEHICLE" -> TYPE_VEHICLE;
            default -> item.getCategory();
        };
    }

    private static String extraSummary(Item item) {
        if (item instanceof Electronics electronics) {
            return electronics.getBrand() + " " + electronics.getModel()
                    + " · BH " + electronics.getWarrantyMonths() + " tháng";
        }
        if (item instanceof Art art) {
            return art.getArtist() + " · " + art.getYearCreated() + " · " + art.getMedium();
        }
        if (item instanceof Vehicle vehicle) {
            return vehicle.getMake() + " " + vehicle.getModelName()
                    + " · " + vehicle.getManufacturingYear()
                    + " · " + vehicle.getMileage() + " km";
        }
        return "";
    }

    private void clearCreateForm() {
        itemTitleField.clear();
        itemPriceField.clear();
        itemDescriptionField.clear();
        brandField.clear();
        electronicsModelField.clear();
        warrantyField.clear();
        artistField.clear();
        yearCreatedField.clear();
        mediumField.clear();
        makeField.clear();
        vehicleModelField.clear();
        manufacturingYearField.clear();
        mileageField.clear();
    }

    private void showCreateMessage(String text, boolean success) {
        createItemMessage.setText(text);
        createItemMessage.getStyleClass().remove("success");
        if (success) {
            createItemMessage.getStyleClass().add("success");
        }
        setVisible(createItemMessage, true);
    }

    private void hideCreateMessage() {
        createItemMessage.setText("");
        setVisible(createItemMessage, false);
    }

    private static void setVisible(javafx.scene.Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private static String text(TextField field) {
        return field.getText() == null ? "" : field.getText().trim();
    }

    private static String required(TextField field, String name) {
        String value = text(field);
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng nhập " + name + ".");
        }
        return value;
    }

    private static int parseInt(TextField field, String name) {
        try {
            return Integer.parseInt(required(field, name));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(capitalize(name) + " không hợp lệ.");
        }
    }

    private static double parseDouble(TextField field, String name) {
        try {
            return Double.parseDouble(required(field, name).replace(",", "."));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(capitalize(name) + " không hợp lệ.");
        }
    }

    private static String capitalize(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private static String formatVnd(double amount) {
        return NumberFormat.getInstance(Locale.of("vi", "VN")).format(amount) + " ₫";
    }
}
