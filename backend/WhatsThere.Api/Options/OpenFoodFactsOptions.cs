namespace WhatsThere.Api.Options;

public class OpenFoodFactsOptions
{
    public const string SectionName = "OpenFoodFacts";

    public string BaseUrl { get; set; } = "https://world.openfoodfacts.org";
    public string UserAgent { get; set; } = "WhatsThere/1.0 (lau5er@icloud.com)";
    public string? Username { get; set; }
    public string? Password { get; set; }
}
