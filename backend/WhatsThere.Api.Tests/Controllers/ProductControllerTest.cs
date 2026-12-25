using System.Net;
using System.Text;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Logging.Abstractions;
using WhatsThere.Api.Controllers;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Options;
using WhatsThere.Api.Services.Products;
using WhatsThere.Generated;

namespace WhatsThere.Api.Tests.Controllers;

public class ProductControllerTest
{
    private const string Barcode = "4001724033501";

    [Theory]
    [InlineData("abc")]
    [InlineData("1234567")]
    [InlineData("123456789012345")]
    [InlineData("../../x")]
    public async Task GetProduct_RejectsWhatIsNoBarcode_WithoutCallingOpenFoodFacts(string barcode)
    {
        await using var database = await CreateDatabase();
        var clientFactory = new StubHttpClientFactory(_ => throw new InvalidOperationException("Unexpected HTTP request"));

        var result = await CreateController(database, clientFactory).GetProduct(barcode);

        Assert.IsType<BadRequestObjectResult>(result.Result);
        Assert.Equal(0, clientFactory.RequestCount);
    }

    [Fact]
    public async Task GetProduct_ReturnsCachedProduct_WithoutCallingOpenFoodFacts()
    {
        // Arrange
        await using var database = await CreateDatabase();
        database.Products.Add(new Product
        {
            Barcode = Barcode,
            Name = "Cached product",
            Brand = "Cached brand",
            DetailsFetchedAt = DateTime.UtcNow,
            ImageUrl = "https://example.com/product.jpg"
        });
        await database.SaveChangesAsync(TestContext.Current.CancellationToken);

        var clientFactory = new StubHttpClientFactory(_ => throw new InvalidOperationException("Unexpected HTTP request"));
        var controller = CreateController(database, clientFactory);

        // Act
        var result = await controller.GetProduct(Barcode);

        // Assert
        var response = Assert.IsType<ProductResponse>(Assert.IsType<OkObjectResult>(result.Result).Value);
        Assert.Equal(Barcode, response.Barcode);
        Assert.Equal("Cached product", response.Name);
        Assert.Equal("Cached brand", response.Brand);
        Assert.Equal(new Uri("https://example.com/product.jpg"), response.ImageUrl);
        Assert.Equal(0, clientFactory.RequestCount);
    }

    [Fact]
    public async Task GetProduct_RefreshesProductsOlderThanAMonth()
    {
        await using var database = await CreateDatabase();
        database.Products.Add(new Product { Barcode = Barcode, Name = "Old recipe", DetailsFetchedAt = DateTime.UtcNow.AddDays(-31) });
        await database.SaveChangesAsync(TestContext.Current.CancellationToken);
        var clientFactory = new StubHttpClientFactory(_ =>
            JsonResponse("""{"product":{"code":"4001724033501","product_name":"New recipe","nutriscore_grade":"b"}}"""));

        var result = await CreateController(database, clientFactory).GetProduct(Barcode);

        var response = Assert.IsType<ProductResponse>(Assert.IsType<OkObjectResult>(result.Result).Value);
        Assert.Equal(("New recipe", "b"), (response.Name, response.NutriScore));
        var cached = await database.Products.AsNoTracking().SingleAsync(TestContext.Current.CancellationToken);
        Assert.True(cached.DetailsFetchedAt > DateTime.UtcNow.AddMinutes(-1));
    }

    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task GetProduct_KeepsServingOldDataWhileOpenFoodFactsIsDown(bool unreachable)
    {
        await using var database = await CreateDatabase();
        database.Products.Add(new Product { Barcode = Barcode, Name = "Old but fine", DetailsFetchedAt = DateTime.UtcNow.AddDays(-90) });
        await database.SaveChangesAsync(TestContext.Current.CancellationToken);
        var clientFactory = new StubHttpClientFactory(_ => unreachable
            ? throw new HttpRequestException("no route to host")
            : new HttpResponseMessage(HttpStatusCode.ServiceUnavailable));

        var result = await CreateController(database, clientFactory).GetProduct(Barcode);

        Assert.Equal("Old but fine", Assert.IsType<ProductResponse>(Assert.IsType<OkObjectResult>(result.Result).Value).Name);
    }

    [Fact]
    public async Task GetProduct_FetchesAndCachesProduct_WhenNotLocallyCached()
    {
        // Arrange
        await using var database = await CreateDatabase();
        HttpRequestMessage? capturedRequest = null;
        var clientFactory = new StubHttpClientFactory(request =>
        {
            capturedRequest = request;
            return JsonResponse(
                """{"product":{"code":"4001724033501","product_name":"Remote product","brands":"Remote brand","image_url":"https://example.com/remote.jpg"}}""");
        });
        var controller = CreateController(database, clientFactory);

        // Act
        var result = await controller.GetProduct(Barcode);

        // Assert
        var response = Assert.IsType<ProductResponse>(Assert.IsType<OkObjectResult>(result.Result).Value);
        Assert.Equal(Barcode, response.Barcode);
        Assert.Equal("Remote product", response.Name);
        Assert.Equal("Remote brand", response.Brand);
        Assert.Equal(new Uri("https://example.com/remote.jpg"), response.ImageUrl);
        Assert.Equal(1, clientFactory.RequestCount);
        Assert.NotNull(capturedRequest);
        Assert.Equal(
            $"https://off.example/api/v3.6/product/{Barcode}.json?fields=code,product_name,brands,image_url,quantity," +
            "nutriscore_grade,nova_group,environmental_score_grade,ingredients_text,ingredients_text_de,ingredients_text_en," +
            "allergens_tags,categories_tags,nutrition",
            capturedRequest.RequestUri?.ToString());
        Assert.Contains("WhatsThere.Tests/1.0", capturedRequest.Headers.UserAgent.ToString());

        var cached = await database.Products.SingleAsync(TestContext.Current.CancellationToken);
        Assert.Equal(Barcode, cached.Barcode);
        Assert.Equal("Remote product", cached.Name);
        Assert.Equal("Remote brand", cached.Brand);
        Assert.Equal("https://example.com/remote.jpg", cached.ImageUrl);
    }

    [Fact]
    public async Task GetProduct_ReturnsNotFound_WhenOpenFoodFactsReturnsFailure()
    {
        // Arrange
        await using var database = await CreateDatabase();
        var clientFactory = new StubHttpClientFactory(_ => new HttpResponseMessage(HttpStatusCode.ServiceUnavailable));
        var controller = CreateController(database, clientFactory);

        // Act
        var result = await controller.GetProduct(Barcode);

        // Assert
        Assert.IsType<NotFoundResult>(result.Result);
        Assert.Empty(await database.Products.ToListAsync(TestContext.Current.CancellationToken));
    }

    [Theory]
    [InlineData("""{"product":null}""")]
    [InlineData("""{"product":{"code":"4001724033501","product_name":" "}}""")]
    public async Task GetProduct_ReturnsNotFound_WhenOpenFoodFactsHasNoUsableProduct(string json)
    {
        // Arrange
        await using var database = await CreateDatabase();
        var clientFactory = new StubHttpClientFactory(_ => JsonResponse(json));
        var controller = CreateController(database, clientFactory);

        // Act
        var result = await controller.GetProduct(Barcode);

        // Assert
        Assert.IsType<NotFoundResult>(result.Result);
        Assert.Empty(await database.Products.ToListAsync(TestContext.Current.CancellationToken));
    }

    [Fact]
    public async Task GetProduct_UsesRequestedBarcodeAndNullImage_WhenRemoteCodeIsMissingAndImageUrlIsInvalid()
    {
        // Arrange
        await using var database = await CreateDatabase();
        var clientFactory = new StubHttpClientFactory(_ => JsonResponse(
            """{"product":{"product_name":"Product without code","image_url":"not a uri"}}"""));
        var controller = CreateController(database, clientFactory);

        // Act
        var result = await controller.GetProduct(Barcode);

        // Assert
        var response = Assert.IsType<ProductResponse>(Assert.IsType<OkObjectResult>(result.Result).Value);
        Assert.Equal(Barcode, response.Barcode);
        Assert.Equal("Product without code", response.Name);
        Assert.Null(response.ImageUrl);
        var cached = await database.Products.SingleAsync(TestContext.Current.CancellationToken);
        Assert.Equal(Barcode, cached.Barcode);
        Assert.Equal("not a uri", cached.ImageUrl);
    }

    private static ProductController CreateController(AppDbContext database, StubHttpClientFactory clientFactory)
    {
        var strategies = new IProductLookupStrategy[]
        {
            new CachedProductLookupStrategy(database),
            new OpenFoodFactsProductLookupStrategy(
                database,
                clientFactory,
                NullLogger<OpenFoodFactsProductLookupStrategy>.Instance,
                Microsoft.Extensions.Options.Options.Create(new OpenFoodFactsOptions
                {
                    BaseUrl = "https://off.example/",
                    UserAgent = "WhatsThere.Tests/1.0"
                }))
        };
        var controller = new ProductController(strategies);
        controller.ControllerContext = new ControllerContext
        {
            HttpContext = new DefaultHttpContext()
        };
        return controller;
    }

    private static async Task<AppDbContext> CreateDatabase()
    {
        var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync(TestContext.Current.CancellationToken);
        var options = new DbContextOptionsBuilder<AppDbContext>()
            .UseSqlite(connection, contextOwnsConnection: true)
            .Options;
        var database = new AppDbContext(options);
        await database.Database.EnsureCreatedAsync(TestContext.Current.CancellationToken);
        return database;
    }

    private static HttpResponseMessage JsonResponse(string json) =>
        new(HttpStatusCode.OK)
        {
            Content = new StringContent(json, Encoding.UTF8, "application/json")
        };

    private sealed class StubHttpClientFactory(
        Func<HttpRequestMessage, HttpResponseMessage> responseFactory) : IHttpClientFactory
    {
        public int RequestCount { get; private set; }

        public HttpClient CreateClient(string name) =>
            new(new StubHttpMessageHandler(request =>
            {
                RequestCount++;
                return responseFactory(request);
            }), disposeHandler: true);
    }

    private sealed class StubHttpMessageHandler(
        Func<HttpRequestMessage, HttpResponseMessage> responseFactory) : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(
            HttpRequestMessage request,
            CancellationToken cancellationToken) =>
            Task.FromResult(responseFactory(request));
    }
}
