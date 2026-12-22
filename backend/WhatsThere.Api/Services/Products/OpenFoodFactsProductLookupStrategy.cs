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
    private const string ProductFields =
        "code,product_name,brands,image_url,quantity,nutriscore_grade,nova_group,environmental_score_grade," +
        "ingredients_text,ingredients_text_de,ingredients_text_en,allergens_tags,categories_tags,nutrition";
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

        HttpResponseMessage response;
        try
        {
            response = await httpClient.GetAsync(url, cancellationToken);
        }
        catch (Exception e) when (e is HttpRequestException || (e is TaskCanceledException && !cancellationToken.IsCancellationRequested))
        {
            logger.LogWarning("Open Food Facts unreachable for barcode {Barcode}: {Error}", barcode, e.Message);
            return await CachedAnyAgeAsync(barcode, cancellationToken);
        }
        using var _ = response;
        if (!response.IsSuccessStatusCode)
        {
            logger.LogWarning(
                "Open Food Facts returned status {StatusCode} for barcode {Barcode}",
                response.StatusCode,
                barcode);
            return await CachedAnyAgeAsync(barcode, cancellationToken);
        }

        var responseBody = await response.Content.ReadAsStringAsync(cancellationToken);
        var product = JsonSerializer.Deserialize<OpenFoodFactsResponse>(responseBody)?.Product;
        if (product is null || string.IsNullOrWhiteSpace(product.ProductName))
            return await CachedAnyAgeAsync(barcode, cancellationToken);

        var productBarcode = product.Code ?? barcode;
        var entity = await db.Products.FirstOrDefaultAsync(existing => existing.Barcode == productBarcode, cancellationToken);
        if (entity is not null && CachedProductLookupStrategy.IsFresh(entity))
            return entity; // refreshed by a parallel request meanwhile
        var isNew = entity is null;
        entity ??= new Product { Barcode = productBarcode };
        entity.Name = product.ProductName;
        entity.Brand = product.Brands;
        entity.ImageUrl = product.ImageUrl;
        entity.Quantity = product.Quantity;
        entity.NutriScore = product.NutriScoreGrade is "a" or "b" or "c" or "d" or "e" ? product.NutriScoreGrade : null;
        entity.NovaGroup = product.NovaGroup is >= 1 and <= 4 ? product.NovaGroup : null;
        entity.EnvironmentalScore = product.EnvironmentalScoreGrade is "a" or "b" or "c" or "d" or "e" or "f" ? product.EnvironmentalScoreGrade : null;
        entity.Ingredients = new[] { product.IngredientsTextDe, product.IngredientsTextEn, product.IngredientsText }
            .FirstOrDefault(text => !string.IsNullOrWhiteSpace(text));
        entity.Allergens = product.AllergensTags is { Count: > 0 } allergens
            ? string.Join(",", allergens.Select(tag => tag[(tag.IndexOf(':') + 1)..]))
            : null;
        entity.Category = ProductCategories.FromOpenFoodFactsTags(product.CategoriesTags);
        entity.NutritionJson = ProductNutrition.FromOpenFoodFacts(product.Nutrition);
        entity.DetailsFetchedAt = DateTime.UtcNow;
        if (isNew)
            db.Products.Add(entity);

        try
        {
            await db.SaveChangesAsync(cancellationToken);
        }
        catch (DbUpdateException) when (isNew)
        {
            db.Entry(entity).State = EntityState.Detached;
            return await db.Products.AsNoTracking()
                .FirstOrDefaultAsync(existing => existing.Barcode == productBarcode, cancellationToken) ?? throw new InvalidOperationException("Product vanished");
        }

        return entity;
    }

    // Open Food Facts unavailable or product gone there: an older cache entry is better than nothing.
    private Task<Product?> CachedAnyAgeAsync(string barcode, CancellationToken ct) =>
        db.Products.AsNoTracking().FirstOrDefaultAsync(p => p.Barcode == barcode, ct);

    private sealed record OpenFoodFactsResponse(
        [property: JsonPropertyName("product")] OpenFoodFactsProduct? Product);

    private sealed record OpenFoodFactsProduct(
        [property: JsonPropertyName("code")] string? Code,
        [property: JsonPropertyName("product_name")] string? ProductName,
        [property: JsonPropertyName("brands")] string? Brands,
        [property: JsonPropertyName("image_url")] string? ImageUrl,
        [property: JsonPropertyName("quantity")] string? Quantity = null,
        [property: JsonPropertyName("nutriscore_grade")] string? NutriScoreGrade = null,
        [property: JsonPropertyName("nova_group")] int? NovaGroup = null,
        [property: JsonPropertyName("environmental_score_grade")] string? EnvironmentalScoreGrade = null,
        [property: JsonPropertyName("ingredients_text")] string? IngredientsText = null,
        [property: JsonPropertyName("ingredients_text_de")] string? IngredientsTextDe = null,
        [property: JsonPropertyName("ingredients_text_en")] string? IngredientsTextEn = null,
        [property: JsonPropertyName("allergens_tags")] List<string>? AllergensTags = null,
        [property: JsonPropertyName("categories_tags")] List<string>? CategoriesTags = null,
        [property: JsonPropertyName("nutrition")] JsonElement? Nutrition = null);
}
