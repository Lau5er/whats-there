using System.IdentityModel.Tokens.Jwt;
using System.Security.Claims;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Generated;

namespace WhatsThere.Api.Controllers;

[Authorize]
[ApiController]
public class SyncController(AppDbContext db) : SyncControllerBase
{
    public override async Task<ActionResult<SyncResponse>> Sync(SyncRequest body)
    {
        var ct = HttpContext.RequestAborted;

        // 1. Authentifizierten User ermitteln
        var userIdValue = User.FindFirstValue(JwtRegisteredClaimNames.Sub)
            ?? User.FindFirstValue(ClaimTypes.NameIdentifier);

        if (!Guid.TryParse(userIdValue, out var userId))
            return Unauthorized();

        await using var transaction = await db.Database.BeginTransactionAsync(ct);
        var now = DateTimeOffset.UtcNow;
        var lastSyncUtc = ToUtcOrNull(body.LastSyncTimestamp);

        // 2. Client-Änderungen anwenden (STRIKTE REIHENFOLGE wegen Foreign Keys!)
        // 2a. Zuerst Ketten
        await MergeStoreChainsAsync(userId, body.StoreChains ?? [], ct);
        // 2b. Dann Filialen (verweisen auf Ketten)
        await MergeStoreLocationsAsync(userId, body.StoreLocations ?? [], ct);
        // 2c. Dann Artikel (können optional auf Ketten verweisen)
        await MergeShoppingItemsAsync(userId, body.ShoppingItems ?? [], ct);
        await MergePantryItemsAsync(userId, body.PantryItems ?? [], ct);

        await db.SaveChangesAsync(ct);
        await transaction.CommitAsync(ct);

        // Tombstones stay in the database so clients that were offline can still receive deletions.
        // 3. Änderungen vom Server abfragen:
        // Stores & Locations teilen sich alle Nutzer der Instanz:
        var chainsQuery = db.Stores.AsNoTracking();
        var locationsQuery = db.StoreLocations.AsNoTracking();

        // Vorrat & Einkaufsliste sind privat für diesen Nutzer:
        var shoppingQuery = db.ShoppingListItems.AsNoTracking().Where(i => i.UserId == userId);
        var pantryQuery = db.PantryItems.AsNoTracking().Where(i => i.UserId == userId);

        if (lastSyncUtc is not null)
        {
            var since = lastSyncUtc.Value;
            var requestedChainIds = (body.StoreChains ?? []).Select(s => s.Id).ToList();
            var requestedLocationIds = (body.StoreLocations ?? []).Select(l => l.Id).ToList();
            var requestedShoppingIds = (body.ShoppingItems ?? []).Select(i => i.Id).ToList();
            var requestedPantryIds = (body.PantryItems ?? []).Select(i => i.Id).ToList();
            chainsQuery = chainsQuery.Where(s => s.UpdatedAt > since || requestedChainIds.Contains(s.Id));
            locationsQuery = locationsQuery.Where(l => l.UpdatedAt > since || requestedLocationIds.Contains(l.Id));
            shoppingQuery = shoppingQuery.Where(i => i.UpdatedAt > since || requestedShoppingIds.Contains(i.Id));
            pantryQuery = pantryQuery.Where(i => i.UpdatedAt > since || requestedPantryIds.Contains(i.Id));
        }

        var storeChains = await chainsQuery.ToListAsync(ct);
        var storeLocations = await locationsQuery.ToListAsync(ct);
        var shoppingItems = await shoppingQuery.ToListAsync(ct);
        var pantryItems = await pantryQuery.ToListAsync(ct);
        var pantryBarcodesWithoutImages = pantryItems
            .Where(item => string.IsNullOrWhiteSpace(item.ImageUrl) && !string.IsNullOrWhiteSpace(item.Barcode))
            .Select(item => item.Barcode)
            .Distinct()
            .ToList();
        var cachedProductImages = await db.Products.AsNoTracking()
            .Where(product => pantryBarcodesWithoutImages.Contains(product.Barcode))
            .ToDictionaryAsync(product => product.Barcode, product => product.ImageUrl, ct);

        // 4. Antwort zusammenstellen
        return Ok(new SyncResponse
        {
            NewSyncTimestamp = now,
            StoreChains = storeChains.Select(s => new SyncStoreChainDto
            {
                Id = s.Id,
                Name = s.Name,
                BrandColor = s.BrandColor,
                LogoUrl = !string.IsNullOrWhiteSpace(s.LogoUrl) && Uri.TryCreate(s.LogoUrl, UriKind.Absolute, out var uri) ? uri : null,
                UpdatedAt = ToOffset(s.UpdatedAt),
                IsDeleted = s.IsDeleted,
                DeletedAt = ToOffsetOrNull(s.DeletedAt),
                Version = s.Version
            }).ToList(),
            StoreLocations = storeLocations.Select(l => new SyncStoreLocationDto
            {
                Id = l.Id,
                StoreId = l.StoreId,
                Name = l.Name,
                Latitude = l.Latitude,
                Longitude = l.Longitude,
                RadiusMeters = l.RadiusMeters,
                UpdatedAt = ToOffset(l.UpdatedAt),
                IsDeleted = l.IsDeleted,
                DeletedAt = ToOffsetOrNull(l.DeletedAt),
                Version = l.Version
            }).ToList(),
            ShoppingItems = shoppingItems.Select(i => new SyncShoppingItemDto
            {
                Id = i.Id,
                Name = i.Name,
                Quantity = i.Quantity,
                Barcode = i.Barcode,
                IsBought = i.IsBought,
                StoreId = i.StoreId,
                UpdatedAt = ToOffset(i.UpdatedAt),
                IsDeleted = i.IsDeleted,
                DeletedAt = ToOffsetOrNull(i.DeletedAt),
                Version = i.Version
            }).ToList(),
            PantryItems = pantryItems.Select(i => new SyncPantryItemDto
            {
                Id = i.Id,
                Name = i.CustomName ?? "Unbenanntes Produkt",
                Barcode = i.Barcode,
                ImageUrl = ToAbsoluteUriOrNull(i.ImageUrl ?? cachedProductImages.GetValueOrDefault(i.Barcode)),
                Quantity = i.Quantity,
                StoreId = i.StoreId,
                ExpiryDate = ToOffsetOrNull(i.ExpiryDate),
                UpdatedAt = ToOffset(i.UpdatedAt),
                IsDeleted = i.IsDeleted,
                DeletedAt = ToOffsetOrNull(i.DeletedAt),
                Version = i.Version
            }).ToList()
        });
    }

    private async Task MergeStoreChainsAsync(Guid userId, IEnumerable<SyncStoreChainDto> incoming, CancellationToken ct)
    {
        var incomingList = incoming.ToList();
        if (incomingList.Count == 0) return;

        var ids = incomingList.Select(c => c.Id).ToList();
        var existing = await db.Stores
            .Where(s => ids.Contains(s.Id))
            .ToDictionaryAsync(s => s.Id, ct);

        foreach (var dto in incomingList)
        {
            var updatedAt = ToUtc(dto.UpdatedAt);
            var deletedAt = ToUtcOrNull(dto.DeletedAt);

            if (!existing.TryGetValue(dto.Id, out var item))
            {
                item = new Store
                {
                    Id = dto.Id,
                    UserId = userId,
                    Name = dto.Name,
                    BrandColor = dto.BrandColor,
                    LogoUrl = dto.LogoUrl?.ToString(),
                    UpdatedAt = updatedAt,
                    IsDeleted = dto.IsDeleted,
                    DeletedAt = deletedAt,
                    Version = dto.Version > 0 ? dto.Version : 1
                };
                db.Stores.Add(item);
                existing[dto.Id] = item;
                continue;
            }

            // Wenn auf dem Server schon neuere Daten liegen -> überspringen
            if (updatedAt <= item.UpdatedAt)
                continue;

            item.Name = dto.Name;
            item.BrandColor = dto.BrandColor;
            item.LogoUrl = dto.LogoUrl?.ToString();
            item.UpdatedAt = updatedAt;
            item.IsDeleted = dto.IsDeleted;
            item.DeletedAt = deletedAt;
            item.Version = Math.Max(item.Version + 1, dto.Version);
        }
    }

    private async Task MergeStoreLocationsAsync(Guid userId, IEnumerable<SyncStoreLocationDto> incoming, CancellationToken ct)
    {
        var incomingList = incoming.ToList();
        if (incomingList.Count == 0) return;

        var ids = incomingList.Select(l => l.Id).ToList();
        var existing = await db.StoreLocations
            .Where(l => ids.Contains(l.Id))
            .ToDictionaryAsync(l => l.Id, ct);

        foreach (var dto in incomingList)
        {
            var updatedAt = ToUtc(dto.UpdatedAt);
            var deletedAt = ToUtcOrNull(dto.DeletedAt);

            if (!existing.TryGetValue(dto.Id, out var item))
            {
                item = new StoreLocation
                {
                    Id = dto.Id,
                    UserId = userId,
                    StoreId = dto.StoreId,
                    Name = dto.Name,
                    Latitude = dto.Latitude,
                    Longitude = dto.Longitude,
                    RadiusMeters = dto.RadiusMeters,
                    UpdatedAt = updatedAt,
                    IsDeleted = dto.IsDeleted,
                    DeletedAt = deletedAt,
                    Version = dto.Version > 0 ? dto.Version : 1
                };
                db.StoreLocations.Add(item);
                existing[dto.Id] = item;
                continue;
            }

            if (updatedAt <= item.UpdatedAt)
                continue;

            item.StoreId = dto.StoreId;
            item.Name = dto.Name;
            item.Latitude = dto.Latitude;
            item.Longitude = dto.Longitude;
            item.RadiusMeters = dto.RadiusMeters;
            item.UpdatedAt = updatedAt;
            item.IsDeleted = dto.IsDeleted;
            item.DeletedAt = deletedAt;
            item.Version = Math.Max(item.Version + 1, dto.Version);
        }
    }

    private async Task MergeShoppingItemsAsync(Guid userId, IEnumerable<SyncShoppingItemDto> incoming, CancellationToken ct)
    {
        var incomingList = incoming.ToList();
        if (incomingList.Count == 0) return;

        var ids = incomingList.Select(i => i.Id).ToList();
        var existing = await db.ShoppingListItems
            .Where(i => ids.Contains(i.Id))
            .ToDictionaryAsync(i => i.Id, ct);

        foreach (var dto in incomingList)
        {
            var updatedAt = ToUtc(dto.UpdatedAt);
            var deletedAt = ToUtcOrNull(dto.DeletedAt);

            if (!existing.TryGetValue(dto.Id, out var item))
            {
                item = new ShoppingListItem
                {
                    Id = dto.Id,
                    UserId = userId,
                    Name = dto.Name,
                    Quantity = dto.Quantity,
                    Barcode = dto.Barcode,
                    IsBought = dto.IsBought,
                    StoreId = dto.StoreId,
                    UpdatedAt = updatedAt,
                    IsDeleted = dto.IsDeleted,
                    DeletedAt = deletedAt,
                    Version = dto.Version > 0 ? dto.Version : 1
                };
                db.ShoppingListItems.Add(item);
                existing[dto.Id] = item;
                continue;
            }

            if (item.UserId != userId || updatedAt <= item.UpdatedAt)
                continue;

            item.Name = dto.Name;
            item.Quantity = dto.Quantity;
            item.Barcode = dto.Barcode;
            item.IsBought = dto.IsBought;
            item.StoreId = dto.StoreId;
            item.UpdatedAt = updatedAt;
            item.IsDeleted = dto.IsDeleted;
            item.DeletedAt = deletedAt;
            item.Version = Math.Max(item.Version + 1, dto.Version);
        }
    }

    private async Task MergePantryItemsAsync(Guid userId, IEnumerable<SyncPantryItemDto> incoming, CancellationToken ct)
    {
        var incomingList = incoming.ToList();
        if (incomingList.Count == 0) return;

        var ids = incomingList.Select(i => i.Id).ToList();
        var existing = await db.PantryItems
            .Where(i => ids.Contains(i.Id))
            .ToDictionaryAsync(i => i.Id, ct);

        foreach (var dto in incomingList)
        {
            var updatedAt = ToUtc(dto.UpdatedAt);
            var deletedAt = ToUtcOrNull(dto.DeletedAt);

            if (!existing.TryGetValue(dto.Id, out var item))
            {
                item = new PantryItem
                {
                    Id = dto.Id,
                    UserId = userId,
                    Barcode = dto.Barcode ?? string.Empty,
                    CustomName = dto.Name,
                    ImageUrl = dto.ImageUrl?.ToString(),
                    Quantity = dto.Quantity,
                    StoreId = dto.StoreId,
                    ExpiryDate = ToUtcOrNull(dto.ExpiryDate),
                    UpdatedAt = updatedAt,
                    IsDeleted = dto.IsDeleted,
                    DeletedAt = deletedAt,
                    Version = dto.Version > 0 ? dto.Version : 1
                };
                db.PantryItems.Add(item);
                existing[dto.Id] = item;
                continue;
            }

            if (item.UserId != userId || updatedAt <= item.UpdatedAt)
                continue;

            item.Barcode = dto.Barcode ?? string.Empty;
            item.CustomName = dto.Name;
            item.ImageUrl = dto.ImageUrl?.ToString() ?? item.ImageUrl;
            item.Quantity = dto.Quantity;
            item.StoreId = dto.StoreId;
            item.ExpiryDate = ToUtcOrNull(dto.ExpiryDate);
            item.UpdatedAt = updatedAt;
            item.IsDeleted = dto.IsDeleted;
            item.DeletedAt = deletedAt;
            item.Version = Math.Max(item.Version + 1, dto.Version);
        }
    }

    private static DateTime ToUtc(DateTimeOffset value) => value.UtcDateTime;
    private static DateTime? ToUtcOrNull(DateTimeOffset? value) => value?.UtcDateTime;

    private static DateTimeOffset ToOffset(DateTime value) =>
        new(DateTime.SpecifyKind(value, DateTimeKind.Utc));
    private static DateTimeOffset? ToOffsetOrNull(DateTime? value) =>
        value.HasValue ? ToOffset(value.Value) : null;
    private static Uri? ToAbsoluteUriOrNull(string? value) =>
        !string.IsNullOrWhiteSpace(value) && Uri.TryCreate(value, UriKind.Absolute, out var uri)
            ? uri
            : null;
}