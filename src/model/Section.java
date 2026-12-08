package model;

import java.util.List;

public enum Section {
    A(
            "Dairy",
            "Refrigerated",
            "milk.svg",
            "#e8f2fb",
            "Fresh Milk 1L",
            "Yogurt",
            "Cheese",
            "Cream",
            "Butter"),
    B(
            "Meat & Poultry",
            "Refrigerated",
            "beef.svg",
            "#fcebea",
            "Pork",
            "Beef",
            "Chicken",
            "Ground Pork",
            "Ground Beef"),
    C("Seafood", "Chilled", "fish.svg", "#e5f5fa", "Tilapia", "Tuna", "Shrimp", "Squid", "Milkfish"),
    D(
            "Fruits",
            "Produce",
            "apple.svg",
            "#fff2d9",
            "Banana",
            "Mango",
            "Papaya",
            "Watermelon",
            "Pineapple"),
    E(
            "Vegetables",
            "Produce",
            "carrot.svg",
            "#e9f4e6",
            "Lettuce",
            "Cabbage",
            "Carrots",
            "Tomatoes",
            "Cucumber"),
    F(
            "Bakery",
            "Bakery",
            "croissant.svg",
            "#f6ecdf",
            "Sliced Bread",
            "Pandesal",
            "Croissants",
            "Muffins",
            "Fresh Buns");
    private final String label, storage, iconFile, color;
    private final List<String> products;

    Section(String label, String storage, String iconFile, String color, String... products) {
        this.label = label;
        this.storage = storage;
        this.iconFile = iconFile;
        this.color = color;
        this.products = List.of(products);
    }

    public static Section of(String product) {
        for (Section s : values())
            if (s.products.contains(product))
                return s;
        throw new IllegalArgumentException("Choose a product from the catalog.");
    }
    public String label() { return label; }
    public String storage() { return storage; }
    public String iconFile() { return iconFile; }
    public String color() { return color; }
    public List<String> products() { return products; }
}
