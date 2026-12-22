namespace WhatsThere.Api.Models;

// Open Food Facts data cached per barcode (ODbL: show "Data from Open Food Facts" where it is displayed).
public class Product
{
    public string Barcode { get; set; } = string.Empty;
    public string Name { get; set; } = string.Empty;
    public string? Brand { get; set; }
    public string? ImageUrl { get; set; }
    public string? Quantity { get; set; }           // package size, e.g. "400 g"
    public string? NutriScore { get; set; }         // a-e
    public int? NovaGroup { get; set; }             // 1-4
    public string? EnvironmentalScore { get; set; } // a-f
    public string? Ingredients { get; set; }
    public string? Allergens { get; set; }          // comma-separated, e.g. "milk,nuts"
    public string? Category { get; set; }           // one of ProductCategories.All
    public string? NutritionJson { get; set; }      // per 100 g, see ProductNutrition
    public DateTime? DetailsFetchedAt { get; set; } // null = cached before details existed: fetch again
}
