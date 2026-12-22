using System.Text.Json;
using WhatsThere.Api.Services.Products;

namespace WhatsThere.Api.Tests.Controllers;

public sealed class ProductDetailsTest
{
    [Theory]
    [InlineData("en:frozen-foods,en:pizzas", "frozen")]
    [InlineData("en:breakfasts,en:spreads,en:sweet-spreads,en:chocolate-spreads", "snacks")]
    [InlineData("en:dairies,en:milks", "dairy")]
    [InlineData("en:plant-based-foods,en:pastas", "staples")]
    [InlineData("en:something-unusual", "other")]
    public void MapsOpenFoodFactsCategoriesToStoreAisles(string tags, string expected) =>
        Assert.Equal(expected, ProductCategories.FromOpenFoodFactsTags(tags.Split(',')));

    [Fact]
    public void ReadsNutritionPer100GramsFromApiV36()
    {
        var json = JsonDocument.Parse("""
            {"aggregated_set": {"per": "100g", "nutrients": {
              "energy-kcal": {"value": 539, "unit": "kcal"}, "fat": {"value": 30.9}, "proteins": {"value": 6.3},
              "salt": {"value": 0.107}}}}
            """).RootElement;

        var nutrition = ProductNutrition.Parse(ProductNutrition.FromOpenFoodFacts(json));

        Assert.Equal(539, nutrition!.EnergyKcal);
        Assert.Equal(30.9, nutrition.Fat);
        Assert.Null(nutrition.Sugars);
    }

    [Fact]
    public void IgnoresNutritionNotPer100Grams() =>
        Assert.Null(ProductNutrition.FromOpenFoodFacts(JsonDocument.Parse("""
            {"aggregated_set": {"per": "serving", "nutrients": {"fat": {"value": 3}}}}
            """).RootElement));
}
