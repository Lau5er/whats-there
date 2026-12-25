using System.Text.RegularExpressions;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Services;

namespace WhatsThere.Api.Controllers;

// Item photos: uploaded as the raw image body, shown only to members of the household. Not in openapi.yaml:
// the apps send and load the bytes directly (the generated clients have no use for binary bodies).
[Authorize]
[ApiController]
public sealed partial class PhotosController(AppDbContext db) : ControllerBase
{
    private const int MaxPhotosPerHousehold = 5000;

    [HttpPost("api/v1/households/{householdId:guid}/photos")]
    [RequestSizeLimit(ItemPhoto.MaxBytes)]
    public async Task<IActionResult> Upload(Guid householdId)
    {
        var ct = HttpContext.RequestAborted;
        if (User.GetUserId() is not { } userId || !(await db.HouseholdIdsAsync(userId, ct)).Contains(householdId))
            return NotFound();
        if (await db.ItemPhotos.CountAsync(p => p.HouseholdId == householdId, ct) >= MaxPhotosPerHousehold)
            return BadRequest(ApiErrors.Of("too_many_photos", "This household has too many photos"));

        using var body = new MemoryStream();
        await Request.Body.CopyToAsync(body, ct);
        var data = body.ToArray();
        if (ContentTypeOf(data) is not { } contentType)
            return BadRequest(ApiErrors.Of("photo_invalid", "Only JPEG, PNG or WebP images up to 2 MB"));

        var photo = new ItemPhoto { Id = Guid.NewGuid(), HouseholdId = householdId, ContentType = contentType, Data = data, CreatedAt = DateTime.UtcNow };
        db.ItemPhotos.Add(photo);
        await db.SaveChangesAsync(ct);
        var url = UrlOf(photo.Id);
        return Created(url, new { url });
    }

    [HttpGet("api/v1/photos/{id:guid}")]
    public async Task<IActionResult> Get(Guid id)
    {
        var ct = HttpContext.RequestAborted;
        if (User.GetUserId() is not { } userId)
            return Unauthorized();
        var householdIds = await db.HouseholdIdsAsync(userId, ct);
        var photo = await db.ItemPhotos.AsNoTracking().SingleOrDefaultAsync(p => p.Id == id && householdIds.Contains(p.HouseholdId), ct);
        if (photo is null)
            return NotFound();
        // A photo never changes: a new one gets a new id.
        Response.Headers.CacheControl = "private, max-age=31536000, immutable";
        return File(photo.Data, photo.ContentType);
    }

    public static string UrlOf(Guid id) => $"/api/v1/photos/{id}";

    // The photo id in one of our photo URLs, or null for anything else (e.g. an Open Food Facts image).
    public static Guid? IdOf(string? url) =>
        url is not null && PhotoUrl().Match(url) is { Success: true } m ? Guid.Parse(m.Groups[1].Value) : null;

    // By the file's first bytes, not by what the client claims.
    internal static string? ContentTypeOf(byte[] data) => data switch
    {
        [0xFF, 0xD8, 0xFF, ..] => "image/jpeg",
        [0x89, 0x50, 0x4E, 0x47, ..] => "image/png",
        [0x52, 0x49, 0x46, 0x46, _, _, _, _, 0x57, 0x45, 0x42, 0x50, ..] => "image/webp",
        _ => null
    };

    [GeneratedRegex(@"^/api/v1/photos/([0-9a-fA-F-]{36})$")]
    private static partial Regex PhotoUrl();
}
