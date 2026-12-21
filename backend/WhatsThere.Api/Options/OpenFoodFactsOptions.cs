namespace WhatsThere.Api.Options;

public class OpenFoodFactsOptions
{
    public const string SectionName = "OpenFoodFacts";

    public string BaseUrl { get; set; } = "https://world.openfoodfacts.org";
    // Open Food Facts asks for a contact address, e.g. "WhatsThere/1.0 (you@example.com)".
    public string UserAgent { get; set; } = "";
    public string? Username { get; set; }
    public string? Password { get; set; }
}
