using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Options;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Options;

namespace WhatsThere.Api.Services.Products;

public sealed class OpenFoodFactsProductLookupStrategy(
    AppDbContext db,
    IHttpClientFactory httpClientFactory,
    ILogger<OpenFoodFactsProductLookupStrategy> logger,
    IOptions<OpenFoodFactsOptions> openFoodFactsOptions) : IProductLookupStrategy
{
    private const string ProductFields = "code,product_name,brands,image_url";
    private readonly OpenFoodFactsOptions _openFoodFacts = openFoodFactsOptions.Value;

    public async Task<Product?> FindAsync(string barcode, CancellationToken cancellationToken)
    {
        var url = $"{_openFoodFacts.BaseUrl.TrimEnd('/')}/api/v3.6/product/{Uri.EscapeDataString(barcode)}.json?fields={ProductFields}";
        using var httpClient = httpClientFactory.CreateClient();
        httpClient.DefaultRequestHeaders.UserAgent.ParseAdd(_openFoodFacts.UserAgent);
        if (!string.IsNullOrWhiteSpace(_openFoodFacts.Username) ||
            !string.IsNullOrWhiteSpace(_openFoodFacts.Password))
        {
            var credentials = Convert.ToBase64String(
                Encoding.UTF8.GetBytes($"{_openFoodFacts.Username}:{_openFoodFacts.Password}"));
            httpClient.DefaultRequestHeaders.Authorization =
                new AuthenticationHeaderValue("Basic", credentials);
        }

        using var response = await httpClient.GetAsync(url, cancellationToken);
        if (!response.IsSuccessStatusCode)
        {
            logger.LogWarning(
                "Open Food Facts returned status {StatusCode} for barcode {Barcode}",
                response.StatusCode,
                barcode);
            return null;
        }

        var responseBody = await response.Content.ReadAsStringAsync(cancellationToken);
        var product = JsonSerializer.Deserialize<OpenFoodFactsResponse>(responseBody)?.Product;
        if (product is null || string.IsNullOrWhiteSpace(product.ProductName))
            return null;

        var productBarcode = product.Code ?? barcode;
        var existingProduct = await db.Products.AsNoTracking()
            .FirstOrDefaultAsync(existing => existing.Barcode == productBarcode, cancellationToken);
        if (existingProduct is not null)
            return existingProduct;

        var entity = new Product
        {
            Barcode = productBarcode,
            Name = product.ProductName,
            Brand = product.Brands,
            ImageUrl = product.ImageUrl
        };

        db.Products.Add(entity);
        try
        {
            await db.SaveChangesAsync(cancellationToken);
        }
        catch (DbUpdateException)
        {
            db.Entry(entity).State = EntityState.Detached;

            var concurrentlyCached = await db.Products.AsNoTracking()
                .FirstOrDefaultAsync(existing => existing.Barcode == productBarcode, cancellationToken);
            if (concurrentlyCached is null)
                throw;

            return concurrentlyCached;
        }

        return entity;
    }

    private sealed record OpenFoodFactsResponse(
        [property: JsonPropertyName("product")] OpenFoodFactsProduct? Product);

    private sealed record OpenFoodFactsProduct(
        [property: JsonPropertyName("code")] string? Code,
        [property: JsonPropertyName("product_name")] string? ProductName,
        [property: JsonPropertyName("brands")] string? Brands,
        [property: JsonPropertyName("image_url")] string? ImageUrl);
}
