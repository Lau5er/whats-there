using WhatsThere.Api.Services;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using WhatsThere.Api.Services.Products;
using WhatsThere.Generated;

namespace WhatsThere.Api.Controllers;

[Authorize]
[ApiController]
public partial class ProductController(
    IEnumerable<IProductLookupStrategy> lookupStrategies) : ProductsControllerBase
{
    public override async Task<ActionResult<ProductResponse>> GetProduct(string barcode)
    {
        // EAN/UPC only (as in openapi.yaml): anything else is not worth a request to Open Food Facts.
        if (!BarcodePattern().IsMatch(barcode))
            return BadRequest(ApiErrors.Of("barcode_invalid", "A barcode has 8 to 14 digits"));
        foreach (var strategy in lookupStrategies)
        {
            var product = await strategy.FindAsync(barcode, HttpContext.RequestAborted);
            if (product is not null)
                return Ok(ToResponse(product));
        }

        return NotFound();
    }

    private static ProductResponse ToResponse(Models.Product product) =>
        new()
        {
            Barcode = product.Barcode,
            Name = product.Name,
            Brand = product.Brand,
            ImageUrl = !string.IsNullOrWhiteSpace(product.ImageUrl) && Uri.TryCreate(product.ImageUrl, UriKind.Absolute, out var uri) ? uri : null,
            Quantity = product.Quantity,
            NutriScore = product.NutriScore,
            NovaGroup = product.NovaGroup,
            EnvironmentalScore = product.EnvironmentalScore,
            Ingredients = product.Ingredients,
            Allergens = product.Allergens?.Split(',', StringSplitOptions.RemoveEmptyEntries).ToList() ?? [],
            Category = product.Category,
            Nutrition = ProductNutrition.Parse(product.NutritionJson) is { } n
                ? new NutritionDto
                {
                    EnergyKcal = n.EnergyKcal, Fat = n.Fat, SaturatedFat = n.SaturatedFat, Carbohydrates = n.Carbohydrates,
                    Sugars = n.Sugars, Fiber = n.Fiber, Proteins = n.Proteins, Salt = n.Salt
                }
                : null
        };

    [System.Text.RegularExpressions.GeneratedRegex("^[0-9]{8,14}$")]
    private static partial System.Text.RegularExpressions.Regex BarcodePattern();
}
