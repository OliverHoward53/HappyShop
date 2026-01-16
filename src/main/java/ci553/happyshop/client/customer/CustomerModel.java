package ci553.happyshop.client.customer;

import ci553.happyshop.catalogue.Order;
import ci553.happyshop.catalogue.Product;
import ci553.happyshop.storageAccess.DatabaseRW;
import ci553.happyshop.orderManagement.OrderHub;
import ci553.happyshop.utility.StorageLocation;
import ci553.happyshop.utility.ProductListFormatter;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class CustomerModel {
    public CustomerView cusView;
    public DatabaseRW databaseRW; // Interface type, not specific implementation

    private final RemoveProductNotifier removeProductNotifier = new RemoveProductNotifier();

    private Product theProduct = null; // product found from search

    // CHANGE #1: trolley is now a Map: productId -> Product
    private Map<String, Product> trolley = new HashMap<>();

    // Four UI elements to be passed to CustomerView for display updates.
    private String imageName = "imageHolder.jpg";                        // Image to show in product preview (Search Page)
    private String displayLaSearchResult = "No Product was searched yet"; // Label showing search result message (Search Page)
    private String displayTaTrolley = "";                                 // Text area content showing current trolley items (Trolley Page)
    private String displayTaReceipt = "";                                 // Text area content showing receipt after checkout (Receipt Page)

    // SELECT productID, description, image, unitPrice, inStock quantity
    void search() throws SQLException { // Entry point when user clicks "Search".

        String productIdInput = cusView.tfId.getText().trim();
        String productNameInput = cusView.tfName.getText().trim();

        String keyword = !productIdInput.isEmpty() ? productIdInput : productNameInput;

        if (keyword.isEmpty()) {
            theProduct = null;
            displayLaSearchResult = "Please type a Product ID or Name";
            updateView();
            return;
        }

        ArrayList<Product> results = databaseRW.searchProduct(keyword);

        if (results.isEmpty()) {
            theProduct = null;
            displayLaSearchResult = "No product found for: " + keyword;
            updateView();
            return;
        }

        theProduct = null;

        for (Product p : results) {
            if (p.getStockQuantity() > 0) {
                theProduct = p;
                break;
            }
        }

        if (theProduct == null) {
            theProduct = results.get(0);
        }

        double unitPrice = theProduct.getUnitPrice();
        String description = theProduct.getProductDescription();
        int stock = theProduct.getStockQuantity();

        String baseInfo = String.format(
                "Product_Id: %s\n%s,\nPrice: £%.2f",
                theProduct.getProductId(),
                description,
                unitPrice
        );

        String quantityInfo = stock < 100
                ? String.format("\n%d units left.", stock)
                : "";

        String multiMatchInfo = "";

        if (results.size() > 1) {
            multiMatchInfo = "\n\n(" + results.size()
                    + " matches found. Showing one result — refine by ID for an exact match.)";
        }

        displayLaSearchResult = baseInfo + quantityInfo + multiMatchInfo;
        updateView();
    }

    void addToTrolley() {
        if (theProduct == null) {
            displayLaSearchResult = "No product selected.";
            updateView();
            return;
        }

        if (theProduct.getOrderedQuantity() <= 0) {
            theProduct.setOrderedQuantity(1);
        }

        // CHANGE #2: map-based add (merges quantities by productId)
        addToTrolley(theProduct);

        displayLaSearchResult = "Item added to trolley.";
        theProduct = null;

        // CHANGE #4: centralised trolley refresh (also calls updateView)
        updateTrolleyDisplay();
    }

    // CHANGE #2: replaces addToTrolleyMerged (Map-based, one entry per productId)
    private void addToTrolley(Product incoming) {

        String id = incoming.getProductId();

        if (trolley.containsKey(id)) {
            Product existing = trolley.get(id);
            existing.setOrderedQuantity(
                    existing.getOrderedQuantity() + incoming.getOrderedQuantity()
            );
        } else {
            trolley.put(id, incoming);
        }
    }

    // CHANGE #3: item-level control methods
    void increaseItemQuantity(String productId) {

        Product p = trolley.get(productId);

        if (p != null) {
            p.setOrderedQuantity(p.getOrderedQuantity() + 1);
            updateTrolleyDisplay();
        }
    }

    void decreaseItemQuantity(String productId) {

        Product p = trolley.get(productId);

        if (p != null) {
            int newQty = p.getOrderedQuantity() - 1;

            if (newQty <= 0) {
                trolley.remove(productId);
            } else {
                p.setOrderedQuantity(newQty);
            }
            updateTrolleyDisplay();
        }
    }

    void removeItem(String productId) {
        trolley.remove(productId);
        updateTrolleyDisplay();
    }

    // CHANGE #4: centralised trolley UI refresh
    private void updateTrolleyDisplay() {

        if (trolley.isEmpty()) {
            displayTaTrolley = "Your trolley is empty.";
        } else {
            displayTaTrolley = ProductListFormatter.buildString(
                    new ArrayList<>(trolley.values())
            );
        }

        updateView();
    }

    void checkOut() throws IOException, SQLException {
        if (!trolley.isEmpty()) {

            // CHANGE #5: trolley already grouped by productId
            ArrayList<Product> groupedTrolley = new ArrayList<>(trolley.values());

            ArrayList<Product> insufficientProducts = databaseRW.purchaseStocks(groupedTrolley);

            if (insufficientProducts.isEmpty()) {

                OrderHub orderHub = OrderHub.getOrderHub();

                // trolley is now a map, so pass a list of values
                Order theOrder = orderHub.newOrder(new ArrayList<>(trolley.values()));

                // clear trolley after successful checkout
                trolley.clear();

                // refresh trolley UI after clearing (also calls updateView)
                updateTrolleyDisplay();

                displayTaReceipt = String.format(
                        "Order_ID: %s\nOrdered_Date_Time: %s\n%s",
                        theOrder.getOrderId(),
                        theOrder.getOrderedDateTime(),
                        ProductListFormatter.buildString(theOrder.getProductList())
                );
                System.out.println(displayTaReceipt);
            } else {
                StringBuilder errorMsg = new StringBuilder();
                for (Product p : insufficientProducts) {
                    errorMsg.append("\u2022 ").append(p.getProductId()).append(", ")
                            .append(p.getProductDescription()).append(" (Only ")
                            .append(p.getStockQuantity()).append(" available, ")
                            .append(p.getOrderedQuantity()).append(" requested)\n");
                }
                theProduct = null;

                // CHANGE #5: remove insufficient items by productId from the map
                for (Product insufficient : insufficientProducts) {
                    trolley.remove(insufficient.getProductId());
                }

                removeProductNotifier.cusView = cusView;
                removeProductNotifier.showRemovalMsg(errorMsg.toString());

                displayLaSearchResult = "Checkout failed: some items were removed due to insufficient stock.";

                // refresh trolley display after removals
                updateTrolleyDisplay();

                System.out.println("stock is not enough");
            }
        } else {
            displayTaTrolley = "Your trolley is empty";
            System.out.println("Your trolley is empty");
            updateView();
        }

        // Note: updateTrolleyDisplay() already calls updateView()
        // The else branch above calls updateView() manually, so we don't call it again here.
    }

    void cancel() {
        trolley.clear();
        removeProductNotifier.closeNotifierWindow();

        // CHANGE: use central refresh (also calls updateView)
        updateTrolleyDisplay();
    }

    void closeReceipt() {
        displayTaReceipt = "";
    }

    void updateView() {
        if (theProduct != null) {
            imageName = theProduct.getProductImageName();
            String relativeImageUrl = StorageLocation.imageFolder + imageName;
            Path imageFullPath = Paths.get(relativeImageUrl).toAbsolutePath();
            imageName = imageFullPath.toUri().toString();
            System.out.println("Image absolute path: " + imageFullPath);
        } else {
            imageName = "imageHolder.jpg";
        }
        cusView.update(imageName, displayLaSearchResult, displayTaTrolley, displayTaReceipt);
    }

    // for test only (now returns list view of map values)
    public ArrayList<Product> getTrolley() {
        return new ArrayList<>(trolley.values());
    }
}