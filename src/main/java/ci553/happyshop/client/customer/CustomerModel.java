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
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

public class CustomerModel {
    public CustomerView cusView;
    public DatabaseRW databaseRW; //Interface type, not specific implementation
                                  //Benefits: Flexibility: Easily change the database implementation.

    private final RemoveProductNotifier removeProductNotifier = new RemoveProductNotifier();

    private Product theProduct =null; // product found from search
    private ArrayList<Product> trolley =  new ArrayList<>(); // a list of products in trolley

    // Four UI elements to be passed to CustomerView for display updates.
    private String imageName = "imageHolder.jpg";                // Image to show in product preview (Search Page)
    private String displayLaSearchResult = "No Product was searched yet"; // Label showing search result message (Search Page)
    private String displayTaTrolley = "";                                // Text area content showing current trolley items (Trolley Page)
    private String displayTaReceipt = "";                                // Text area content showing receipt after checkout (Receipt Page)

    // SELECT productID, description, image, unitPrice, inStock quantity
    void search() throws SQLException { // Entry point when user clicks "Search".

        String productIdInput = cusView.tfId.getText().trim(); // reads product ID field and removes leading/trailing spaces
        String productNameInput = cusView.tfName.getText().trim(); // does same for product name

        String keyword = !productIdInput.isEmpty() ? productIdInput : productNameInput; // prefers ID if provided; otherwise uses name

        if (keyword.isEmpty()) { // if user entered neither ID nor name
            theProduct = null; // clears any previously selected product so that nothing valid is selected
            displayLaSearchResult = "Please type a Product ID or Name";
            updateView(); // show updated message and image
            return; // ends as not possible to search without input
        }

        ArrayList<Product> results = databaseRW.searchProduct(keyword); // Search DB for ID first, then name

        if (results.isEmpty()) { // if nothing matched the input
            theProduct = null; // ensures no product stays selected from a previous search
            displayLaSearchResult = "No product found for: " + keyword;
            updateView(); // refreshes the UI to show the not found message
            return; // ends as nothing to preview or add to trolley
        }

        theProduct = null; // resets current selection before choosing which result to preview

        for (Product p : results) { // loops through all matched products
            if (p.getStockQuantity() > 0) { // prefers a product that is actually in stock
                theProduct = p; // selects the first in-stock product as the previewed product
                break; // ends once preview candidate is found
            }
        }

        if (theProduct == null) {
            theProduct = results.get(0);
            // if all matched products are out of stock, fall back to first match
        }

        double unitPrice = theProduct.getUnitPrice();
        String description = theProduct.getProductDescription();
        int stock = theProduct.getStockQuantity();
        // get unit price, description and stock quantity for display

        String baseInfo = String.format( // builds the main product info string
                "Product_Id: %s\n%s,\nPrice: £%.2f",
                theProduct.getProductId(), // shows the actual ID of the selected product
                description, // shows its description and name
                unitPrice // shows its price
        );

        String quantityInfo = stock < 100 // performs check to see if stock is “low enough” to warn the user
                ? String.format("\n%d units left.", stock) // adds a low-stock message if under 100.
                : ""; // otherwise adds no message

        String multiMatchInfo = ""; // create optional extra info for when there are multiple matches

        if (results.size() > 1) { // if searching by name returned multiple results
            multiMatchInfo = "\n\n(" + results.size() // starts message and include match count
                    + " matches found. Showing one result — refine by ID for an exact match.)";
            // tells user how to narrow down the search
        }

        displayLaSearchResult = baseInfo + quantityInfo + multiMatchInfo; // combines all text into one label message
        updateView(); // refreshes the UI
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

        addToTrolleyMerged(theProduct);

        displayTaTrolley = ProductListFormatter.buildString(trolley);
        displayLaSearchResult = "Item added to trolley.";

        theProduct = null;
        updateView();
    }

    private void addToTrolleyMerged(Product incoming) {
        for (Product existing : trolley) {
            if (existing.getProductId().equals(incoming.getProductId())) {
                existing.setOrderedQuantity(
                        existing.getOrderedQuantity() + incoming.getOrderedQuantity()
                );
                sortTrolley();
                return;
            }
        }
        trolley.add(incoming);
        sortTrolley();
    }

    private void sortTrolley() {
        trolley.sort(
                Comparator.comparing(Product::getProductId, String.CASE_INSENSITIVE_ORDER)
        );
    }

    void checkOut() throws IOException, SQLException {
        if(!trolley.isEmpty()){
            // Group the products in the trolley by productId to optimize stock checking
            // Check the database for sufficient stock for all products in the trolley.
            // If any products are insufficient, the update will be rolled back.
            // If all products are sufficient, the database will be updated, and insufficientProducts will be empty.
            // Note: If the trolley is already organized (merged and sorted), grouping is unnecessary.
            ArrayList<Product> groupedTrolley= groupProductsById(trolley);
            ArrayList<Product> insufficientProducts= databaseRW.purchaseStocks(groupedTrolley);

            if(insufficientProducts.isEmpty()){ // If stock is sufficient for all products
                //get OrderHub and tell it to make a new Order
                OrderHub orderHub =OrderHub.getOrderHub();
                Order theOrder = orderHub.newOrder(trolley);
                trolley.clear();
                displayTaTrolley ="";
                displayTaReceipt = String.format(
                        "Order_ID: %s\nOrdered_Date_Time: %s\n%s",
                        theOrder.getOrderId(),
                        theOrder.getOrderedDateTime(),
                        ProductListFormatter.buildString(theOrder.getProductList())
                );
                System.out.println(displayTaReceipt);
            }
            else { // Some products have insufficient stock — build an error message to inform the customer
                StringBuilder errorMsg = new StringBuilder();
                for (Product p : insufficientProducts) {
                    errorMsg.append("\u2022 ").append(p.getProductId()).append(", ")
                            .append(p.getProductDescription()).append(" (Only ")
                            .append(p.getStockQuantity()).append(" available, ")
                            .append(p.getOrderedQuantity()).append(" requested)\n");
                }
                theProduct = null;

                // 1) Remove products with insufficient stock from the trolley (remove all occurrences).
                for (Product insufficient : insufficientProducts) {
                    trolley.removeIf(p -> p.getProductId().equals(insufficient.getProductId()));
                }

                // 2) Notify the customer via a message window.
                removeProductNotifier.cusView = cusView;
                removeProductNotifier.showRemovalMsg(errorMsg.toString());

                // Keep the label short; details are in the notifier window.
                displayLaSearchResult = "Checkout failed: some items were removed due to insufficient stock.";

                // Refresh trolley display after removals.
                displayTaTrolley = trolley.isEmpty()
                        ? "Your trolley is now empty (insufficient items removed)."
                        : ProductListFormatter.buildString(trolley);

                System.out.println("stock is not enough");
            }
        }
        else{
            displayTaTrolley = "Your trolley is empty";
            System.out.println("Your trolley is empty");
        }
        updateView();
    }

    /**
     * Groups products by their productId to optimize database queries and updates.
     * By grouping products, we can check the stock for a given `productId` once, rather than repeatedly
     */
    private ArrayList<Product> groupProductsById(ArrayList<Product> proList) {
        Map<String, Product> grouped = new HashMap<>();
        for (Product p : proList) {
            String id = p.getProductId();
            if (grouped.containsKey(id)) {
                Product existing = grouped.get(id);
                existing.setOrderedQuantity(existing.getOrderedQuantity() + p.getOrderedQuantity());
            } else {
                // Make a shallow copy to avoid modifying the original
                grouped.put(id,new Product(p.getProductId(),p.getProductDescription(),
                        p.getProductImageName(),p.getUnitPrice(),p.getStockQuantity()));
            }
        }
        return new ArrayList<>(grouped.values());
    }

    void cancel(){
        trolley.clear();
        displayTaTrolley="";
        removeProductNotifier.closeNotifierWindow();
        updateView();
    }
    void closeReceipt(){
        displayTaReceipt="";
    }

    void updateView() {
        if(theProduct != null){
            imageName = theProduct.getProductImageName();
            String relativeImageUrl = StorageLocation.imageFolder +imageName; //relative file path, eg images/0001.jpg
            // Get the full absolute path to the image
            Path imageFullPath = Paths.get(relativeImageUrl).toAbsolutePath();
            imageName = imageFullPath.toUri().toString(); //get the image full Uri then convert to String
            System.out.println("Image absolute path: " + imageFullPath); // Debugging to ensure path is correct
        }
        else{
            imageName = "imageHolder.jpg";
        }
        cusView.update(imageName, displayLaSearchResult, displayTaTrolley,displayTaReceipt);
    }
     // extra notes:
     //Path.toUri(): Converts a Path object (a file or a directory path) to a URI object.
     //File.toURI(): Converts a File object (a file on the filesystem) to a URI object

    //for test only
    public ArrayList<Product> getTrolley() {
        return trolley;
    }
}
