using System.Text.Json;
using System.Text.Json.Serialization;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Extensions.Options;
using WhatsThere.Api.Options;

namespace WhatsThere.Api.Controllers;

[Authorize]
[ApiController]
public sealed class GeocodingController(
    IHttpClientFactory httpClientFactory,
    IOptions<GeoapifyOptions> geoapifyOptions,
    ILogger<GeocodingController> logger) : ControllerBase
{
    private readonly GeoapifyOptions _options = geoapifyOptions.Value;

    [HttpGet("api/v1/geocoding/autocomplete")]
    public async Task<ActionResult<AddressAutocompleteResponse>> AutocompleteAddress(
        [FromQuery] string text,
        [FromQuery] string? lang = "de",
        [FromQuery] int limit = 5)
    {
        var searchText = text.Trim();
        if (searchText.Length < 3 || searchText.Length > 200)
            return BadRequest();
        if (string.IsNullOrWhiteSpace(_options.ApiKey))
            return StatusCode(StatusCodes.Status503ServiceUnavailable);

        var resultLimit = Math.Clamp(limit, 1, 5);
        var language = string.IsNullOrWhiteSpace(lang) ? "de" : lang;
        var url = $"{_options.BaseUrl.TrimEnd('/')}/v1/geocode/autocomplete" +
                  $"?text={Uri.EscapeDataString(searchText)}" +
                  $"&lang={Uri.EscapeDataString(language)}" +
                  $"&format=json&limit={resultLimit}" +
                  $"&apiKey={Uri.EscapeDataString(_options.ApiKey)}";

        try
        {
            using var response = await httpClientFactory.CreateClient().GetAsync(
                url,
                HttpContext.RequestAborted);
            if (!response.IsSuccessStatusCode)
            {
                logger.LogWarning(
                    "Geoapify autocomplete returned status {StatusCode}",
                    (int)response.StatusCode);
                return StatusCode(StatusCodes.Status503ServiceUnavailable);
            }

            await using var stream = await response.Content.ReadAsStreamAsync(
                HttpContext.RequestAborted);
            var providerResponse = await JsonSerializer.DeserializeAsync<GeoapifyResponse>(
                stream,
                cancellationToken: HttpContext.RequestAborted);

            var suggestions = providerResponse?.Results?
                .Where(item =>
                    !string.IsNullOrWhiteSpace(item.Formatted) &&
                    item.Formatted.Length <= 500 &&
                    item.Latitude is >= -90 and <= 90 &&
                    item.Longitude is >= -180 and <= 180)
                .Take(resultLimit)
                .Select(item => new AddressSuggestion
                {
                    Formatted = item.Formatted!,
                    Latitude = item.Latitude!.Value,
                    Longitude = item.Longitude!.Value,
                    PlaceId = item.PlaceId
                })
                .ToList() ?? [];

            return Ok(new AddressAutocompleteResponse { Results = suggestions });
        }
        catch (HttpRequestException exception)
        {
            logger.LogWarning(exception, "Geoapify autocomplete request failed");
            return StatusCode(StatusCodes.Status503ServiceUnavailable);
        }
        catch (JsonException exception)
        {
            logger.LogWarning(exception, "Geoapify returned an invalid autocomplete response");
            return StatusCode(StatusCodes.Status503ServiceUnavailable);
        }
    }

    public sealed class AddressAutocompleteResponse
    {
        public List<AddressSuggestion> Results { get; set; } = [];
    }

    public sealed class AddressSuggestion
    {
        public string Formatted { get; set; } = string.Empty;
        public double Latitude { get; set; }
        public double Longitude { get; set; }
        public string? PlaceId { get; set; }
    }

    private sealed record GeoapifyResponse(
        [property: JsonPropertyName("results")] List<GeoapifyResult>? Results);

    private sealed record GeoapifyResult(
        [property: JsonPropertyName("formatted")] string? Formatted,
        [property: JsonPropertyName("lat")] double? Latitude,
        [property: JsonPropertyName("lon")] double? Longitude,
        [property: JsonPropertyName("place_id")] string? PlaceId);
}
