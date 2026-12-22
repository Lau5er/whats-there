using System.Text.Json;

namespace WhatsThere.Api.Services.Products;

// Key nutrients per 100 g, from Open Food Facts' API v3.6 "nutrition.aggregated_set".
public sealed record ProductNutrition(
    double? EnergyKcal, double? Fat, double? SaturatedFat, double? Carbohydrates,
    double? Sugars, double? Fiber, double? Proteins, double? Salt)
{
    public static string? FromOpenFoodFacts(JsonElement? nutrition)
    {
        if (nutrition is not { ValueKind: JsonValueKind.Object } root
            || !root.TryGetProperty("aggregated_set", out var set)
            || !set.TryGetProperty("nutrients", out var nutrients)
            || (set.TryGetProperty("per", out var per) && per.GetString() != "100g"))
            return null;

        double? Get(string key) =>
            nutrients.TryGetProperty(key, out var n) && n.TryGetProperty("value", out var v) && v.ValueKind == JsonValueKind.Number
                ? v.GetDouble()
                : null;

        var result = new ProductNutrition(Get("energy-kcal"), Get("fat"), Get("saturated-fat"), Get("carbohydrates"),
            Get("sugars"), Get("fiber"), Get("proteins"), Get("salt"));
        return result.EnergyKcal is null && result.Fat is null && result.Proteins is null ? null : JsonSerializer.Serialize(result);
    }

    public static ProductNutrition? Parse(string? json) => json is null ? null : JsonSerializer.Deserialize<ProductNutrition>(json);
}
