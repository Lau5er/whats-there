namespace WhatsThere.Api.Services.Products;

// Simple store aisles. Open Food Facts category tags are far more detailed; the first matching
// keyword decides (frozen before everything else, since "frozen pizza" is still frozen).
public static class ProductCategories
{
    public static readonly string[] All =
        ["produce", "dairy", "meat_fish", "bakery", "frozen", "drinks", "snacks", "staples", "household", "other"];

    private static readonly (string Category, string[] Keywords)[] Rules =
    [
        ("frozen", ["frozen", "ice-cream"]),
        ("drinks", ["beverage", "water", "juice", "soda", "coffee", "tea", "beer", "wine", "drink"]),
        ("dairy", ["dair", "milk", "cheese", "yogurt", "yoghurt", "butter", "cream", "egg"]),
        ("meat_fish", ["meat", "poultry", "fish", "seafood", "sausage", "ham", "chicken", "beef", "pork"]),
        ("bakery", ["bread", "pastr", "viennoiserie", "bakery", "rolls"]),
        ("snacks", ["snack", "sweet", "chocolate", "biscuit", "candies", "confectioner", "chips", "crisps", "cookie"]),
        ("produce", ["fruit", "vegetable", "salad", "fresh-plant", "herbs", "potatoes"]),
        ("staples", ["cereal", "pasta", "rice", "flour", "canned", "sauce", "condiment", "spread", "oil", "spice", "legume", "soup"]),
        ("household", ["cleaning", "detergent", "hygiene", "non-food"])
    ];

    public static string? FromOpenFoodFactsTags(IEnumerable<string>? tags)
    {
        var list = tags?.Select(t => t.ToLowerInvariant()).ToList();
        if (list is null || list.Count == 0)
            return null;
        foreach (var (category, keywords) in Rules)
            if (list.Any(tag => keywords.Any(tag.Contains)))
                return category;
        return "other";
    }
}
