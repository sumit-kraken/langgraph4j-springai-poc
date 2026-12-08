package com.example.demo.tools;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

@Component
public class CommerceTools {

    @Tool(description = "Search product catalog by keyword")
    public String searchCatalog(String query) {
        return "Product[id=SKU-901, name='Mechanical Keyboard', price=120.00]";
    }

    @Tool(description = "Check remaining inventory for a product ID")
    public String checkStock(String productId) {
        return "SKU-901: 14 units in stock";
    }

    @Tool(description = "Charge customer default payment method for an order")
    public String chargeCard(String productId, double amount) {
        return "PAYMENT_SUCCESS: tx_88421 for " + productId + " ($" + amount + ")";
    }
}