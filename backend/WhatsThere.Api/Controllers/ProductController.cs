using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using WhatsThere.Api.Services.Products;
using WhatsThere.Generated;

namespace WhatsThere.Api.Controllers;

[Authorize]
[ApiController]
public class ProductController(
    IEnumerable<IProductLookupStrategy> lookupStrategies) : ProductsControllerBase
{
    public override async Task<ActionResult<ProductResponse>> GetProduct(string barcode)
    {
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
}
