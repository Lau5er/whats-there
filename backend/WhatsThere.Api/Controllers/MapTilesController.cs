using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Extensions.Options;
using WhatsThere.Api.Options;
using WhatsThere.Api.Services;

namespace WhatsThere.Api.Controllers;

// Raster map tiles via the server, so the Geoapify key never reaches the app. Not in openapi.yaml:
// MapLibre fetches these PNGs directly, the generated clients never call it.
[Authorize]
[ApiController]
public sealed class MapTilesController(
    IHttpClientFactory httpClientFactory,
    IOptions<GeoapifyOptions> geoapifyOptions,
    IWebHostEnvironment environment,
    ILogger<MapTilesController> logger) : ControllerBase
{
    private readonly GeoapifyOptions _options = geoapifyOptions.Value;

    [HttpGet("api/v1/maps/tiles/{z:int}/{x:int}/{y:int}.png")]
    public async Task<IActionResult> GetTile(int z, int x, int y)
    {
        if (z is < 0 or > 20 || x < 0 || y < 0 || x >= 1 << z || y >= 1 << z)
            return BadRequest();

        Response.Headers.CacheControl = "private, max-age=604800";
        var file = Path.Combine(environment.ContentRootPath, _options.TileCacheDir, _options.MapStyle, $"{z}", $"{x}", $"{y}.png");
        if (System.IO.File.Exists(file) && System.IO.File.GetLastWriteTimeUtc(file) > DateTime.UtcNow.AddDays(-_options.TileCacheDays))
            return PhysicalFile(file, "image/png");

        if (string.IsNullOrWhiteSpace(_options.ApiKey))
            return StatusCode(StatusCodes.Status503ServiceUnavailable);

        // @2x = 512 px tiles for sharp maps on phone screens.
        var url = $"{_options.MapsBaseUrl.TrimEnd('/')}/v1/tile/{_options.MapStyle}/{z}/{x}/{y}@2x.png?apiKey={Uri.EscapeDataString(_options.ApiKey)}";
        try
        {
            using var response = await httpClientFactory.CreateClient().GetAsync(url, HttpContext.RequestAborted);
            if (!response.IsSuccessStatusCode)
            {
                logger.LogWarning("Geoapify tile {Z}/{X}/{Y} returned status {StatusCode}", z, x, y, (int)response.StatusCode);
                return StatusCode(StatusCodes.Status503ServiceUnavailable);
            }

            var bytes = await response.Content.ReadAsByteArrayAsync(HttpContext.RequestAborted);
            Directory.CreateDirectory(Path.GetDirectoryName(file)!);
            var temp = file + "." + Guid.NewGuid().ToString("N") + ".tmp";
            await System.IO.File.WriteAllBytesAsync(temp, bytes, HttpContext.RequestAborted);
            System.IO.File.Move(temp, file, overwrite: true);
            if (Interlocked.Increment(ref _writesSinceCheck) % CheckEveryWrites == 0) TrimCache();
            return File(bytes, "image/png");
        }
        catch (HttpRequestException e)
        {
            logger.LogWarning(e, "Geoapify tile request failed");
            return StatusCode(StatusCodes.Status503ServiceUnavailable);
        }
    }

    // Every CheckEveryWrites new tiles, one trim at a time: a member panning a lot must not fill the disk.
    private void TrimCache()
    {
        if (!TrimLock.Wait(0)) return;
        try
        {
            TileCache.Trim(new DirectoryInfo(Path.Combine(environment.ContentRootPath, _options.TileCacheDir)),
                (long)_options.TileCacheMaxMegabytes * 1024 * 1024);
        }
        catch (IOException e)
        {
            logger.LogWarning(e, "Trimming the tile cache failed");
        }
        finally
        {
            TrimLock.Release();
        }
    }

    private const int CheckEveryWrites = 200;
    private static int _writesSinceCheck;
    private static readonly SemaphoreSlim TrimLock = new(1, 1);
}
