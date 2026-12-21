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
                return Ok(ToResponse(product.Barcode, product.Name, product.Brand, product.ImageUrl));
        }

        return NotFound();
    }

    // Hilfsmethode: Erzeugt das generierte ProductResponse DTO inkl. sicherem Uri-Parsing
    private static ProductResponse ToResponse(string barcode, string name, string? brand, string? imageUrl) =>
        new()
        {
            Barcode = barcode,
            Name = name,
            Brand = brand,
            ImageUrl = !string.IsNullOrWhiteSpace(imageUrl) && Uri.TryCreate(imageUrl, UriKind.Absolute, out var uri) 
                ? uri 
                : null
        };
}