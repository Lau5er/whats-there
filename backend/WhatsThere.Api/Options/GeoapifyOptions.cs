namespace WhatsThere.Api.Options;

public sealed class GeoapifyOptions
{
    public const string SectionName = "Geoapify";

    public string ApiKey { get; set; } = string.Empty;
    public string BaseUrl { get; set; } = "https://api.geoapify.com";
    public string MapsBaseUrl { get; set; } = "https://maps.geoapify.com";
    public string MapStyle { get; set; } = "osm-bright";
    // Relative paths are resolved against the content root. Tiles may be cached per Geoapify's terms.
    public string TileCacheDir { get; set; } = "tile-cache";
    public int TileCacheDays { get; set; } = 30;
    // Upper bound for the tile cache; the oldest tiles go first when it is exceeded.
    public int TileCacheMaxMegabytes { get; set; } = 500;
}
