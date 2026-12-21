using System.Net;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Extensions.FileProviders;
using Microsoft.Extensions.Logging.Abstractions;
using WhatsThere.Api.Controllers;
using WhatsThere.Api.Options;

namespace WhatsThere.Api.Tests.Controllers;

public sealed class MapTilesControllerTest : IDisposable
{
    private readonly string _root = Path.Combine(Path.GetTempPath(), "tiles-" + Guid.NewGuid().ToString("N"));
    private readonly List<string> _requestedUrls = [];
    private static readonly byte[] Png = [0x89, 0x50, 0x4E, 0x47];

    public void Dispose()
    {
        if (Directory.Exists(_root))
            Directory.Delete(_root, recursive: true);
    }

    private MapTilesController CreateController(string apiKey = "secret-key") =>
        new(new StubFactory(request =>
            {
                _requestedUrls.Add(request.RequestUri!.ToString());
                return new HttpResponseMessage(HttpStatusCode.OK) { Content = new ByteArrayContent(Png) };
            }),
            Microsoft.Extensions.Options.Options.Create(new GeoapifyOptions { ApiKey = apiKey }),
            new StubEnvironment { ContentRootPath = _root },
            NullLogger<MapTilesController>.Instance)
        {
            ControllerContext = new ControllerContext { HttpContext = new DefaultHttpContext() }
        };

    [Theory]
    [InlineData(21, 0, 0)]
    [InlineData(2, 4, 0)]
    [InlineData(2, 0, -1)]
    public async Task RejectsTilesOutsideTheWorld(int z, int x, int y)
    {
        Assert.IsType<BadRequestResult>(await CreateController().GetTile(z, x, y));
        Assert.Empty(_requestedUrls);
    }

    [Fact]
    public async Task FetchesOnceThenServesFromCache()
    {
        var first = Assert.IsType<FileContentResult>(await CreateController().GetTile(3, 4, 5));
        Assert.Equal(Png, first.FileContents);
        Assert.Equal("https://maps.geoapify.com/v1/tile/osm-bright/3/4/5@2x.png?apiKey=secret-key", Assert.Single(_requestedUrls));

        // Cached tiles are served even without a key, and without asking Geoapify again.
        var second = Assert.IsType<PhysicalFileResult>(await CreateController(apiKey: "").GetTile(3, 4, 5));
        Assert.EndsWith(Path.Combine("osm-bright", "3", "4", "5.png"), second.FileName);
        Assert.Single(_requestedUrls);
    }

    [Fact]
    public async Task WithoutKeyAndCacheTheServiceIsUnavailable()
    {
        var result = Assert.IsType<StatusCodeResult>(await CreateController(apiKey: "").GetTile(1, 0, 0));
        Assert.Equal(StatusCodes.Status503ServiceUnavailable, result.StatusCode);
    }

    private sealed class StubFactory(Func<HttpRequestMessage, HttpResponseMessage> respond) : IHttpClientFactory
    {
        public HttpClient CreateClient(string name) => new(new Handler(respond));

        private sealed class Handler(Func<HttpRequestMessage, HttpResponseMessage> respond) : HttpMessageHandler
        {
            protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct) =>
                Task.FromResult(respond(request));
        }
    }

    private sealed class StubEnvironment : IWebHostEnvironment
    {
        public string WebRootPath { get; set; } = "";
        public IFileProvider WebRootFileProvider { get; set; } = new NullFileProvider();
        public string ApplicationName { get; set; } = "Tests";
        public IFileProvider ContentRootFileProvider { get; set; } = new NullFileProvider();
        public string ContentRootPath { get; set; } = "";
        public string EnvironmentName { get; set; } = "Test";
    }
}
