using System.Security.Claims;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Controllers;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Generated;

namespace WhatsThere.Api.Tests.Controllers;

public class SyncControllerTest
{
    [Fact]
    public async Task Sync_CreatesIncomingShoppingAndPantryItems()
    {
        // Arrange
        var userId = Guid.NewGuid();
        await using var connection = await CreateOpenConnectionAsync();
        await using var db = await CreateDatabaseAsync(connection);
        var controller = CreateController(db, userId);
        var updatedAt = new DateTimeOffset(2026, 10, 29, 12, 0, 0, TimeSpan.FromHours(2));
        var expiryDate = new DateTimeOffset(2027, 1, 15, 0, 0, 0, TimeSpan.FromHours(1));
        const string imageUrl = "https://images.openfoodfacts.org/images/products/test.jpg";
        var shoppingItemId = Guid.NewGuid();
        var pantryItemId = Guid.NewGuid();
        var request = new SyncRequest
        {
            ShoppingItems =
            [
                new SyncShoppingItemDto
                {
                    Id = shoppingItemId,
                    Name = "Milk",
                    Quantity = 2,
                    Barcode = "12345678",
                    IsBought = false,
                    UpdatedAt = updatedAt,
                    IsDeleted = false,
                    Version = 0
                }
            ],
            PantryItems =
            [
                new SyncPantryItemDto
                {
                    Id = pantryItemId,
                    Name = "Apples",
                    Barcode = "87654321",
                    ImageUrl = new Uri(imageUrl),
                    Quantity = 3,
                    ExpiryDate = expiryDate,
                    UpdatedAt = updatedAt,
                    IsDeleted = false,
                    Version = 0
                }
            ]
        };

        // Act
        var result = await controller.Sync(request);

        // Assert
        var response = Assert.IsType<SyncResponse>(Assert.IsType<OkObjectResult>(result.Result).Value);
        var shoppingItem = Assert.Single(response.ShoppingItems);
        Assert.Equal(shoppingItemId, shoppingItem.Id);
        Assert.Equal("Milk", shoppingItem.Name);
        Assert.Equal(1, shoppingItem.Version);
        Assert.Equal(updatedAt.UtcDateTime, shoppingItem.UpdatedAt.UtcDateTime);

        var pantryResponseItem = Assert.Single(response.PantryItems);
        Assert.Equal(pantryItemId, pantryResponseItem.Id);
        Assert.Equal("Apples", pantryResponseItem.Name);
        Assert.Equal(imageUrl, pantryResponseItem.ImageUrl?.ToString());
        Assert.Equal(1, pantryResponseItem.Version);
        Assert.Equal(expiryDate.UtcDateTime, pantryResponseItem.ExpiryDate?.UtcDateTime);

        var savedShoppingItem = await db.ShoppingListItems.SingleAsync(TestContext.Current.CancellationToken);
        Assert.Equal(userId, savedShoppingItem.UserId);
        Assert.Equal(updatedAt.UtcDateTime, savedShoppingItem.UpdatedAt);

        var savedPantryItem = await db.PantryItems.SingleAsync(TestContext.Current.CancellationToken);
        Assert.Equal(userId, savedPantryItem.UserId);
        Assert.Equal(expiryDate.UtcDateTime, savedPantryItem.ExpiryDate);
        Assert.Equal(imageUrl, savedPantryItem.ImageUrl);
    }

    [Fact]
    public async Task Sync_CreatesStoreWhenLegacyStoreRowsExist()
    {
        var userId = Guid.NewGuid();
        await using var connection = await CreateOpenConnectionAsync();
        var options = new DbContextOptionsBuilder<AppDbContext>()
            .UseSqlite(connection)
            .Options;

        await using (var migrationDb = new AppDbContext(options))
        {
            await migrationDb.Database.MigrateAsync("20261022151404_AddStoreAndGenericFields");
            await migrationDb.Database.ExecuteSqlRawAsync(
                """
                INSERT INTO Stores (Id, Name, Latitude, Longitude, RadiusMeters, CreatedAt)
                VALUES ({0}, {1}, 0, 0, 200, {2})
                """,
                Guid.NewGuid().ToString(),
                "Legacy store",
                "2026-10-20 12:00:00");
            await migrationDb.Database.MigrateAsync();
        }

        await using var db = new AppDbContext(options);
        var controller = CreateController(db, userId);
        var newStoreId = Guid.NewGuid();
        var result = await controller.Sync(new SyncRequest
        {
            StoreChains =
            [
                new SyncStoreChainDto
                {
                    Id = newStoreId,
                    Name = "New store",
                    UpdatedAt = DateTimeOffset.UtcNow,
                    IsDeleted = false,
                    Version = 1
                }
            ]
        });

        Assert.IsType<OkObjectResult>(result.Result);
        Assert.True(await db.Stores.AnyAsync(store => store.Id == newStoreId));
        Assert.Equal(Guid.Empty, (await db.Stores.SingleAsync(store => store.Name == "Legacy store")).UserId);
    }

    [Fact]
    public async Task Sync_UpdatesOnlyNewerItemsAndAdvancesVersion()
    {
        // Arrange
        var userId = Guid.NewGuid();
        var staleItemId = Guid.NewGuid();
        var newerItemId = Guid.NewGuid();
        var initialUpdatedAt = new DateTime(2026, 10, 28, 12, 0, 0, DateTimeKind.Utc);
        await using var connection = await CreateOpenConnectionAsync();
        await using var db = await CreateDatabaseAsync(connection);
        db.ShoppingListItems.AddRange(
            CreateShoppingItem(staleItemId, userId, "Keep this", initialUpdatedAt, version: 3),
            CreateShoppingItem(newerItemId, userId, "Old value", initialUpdatedAt, version: 3));
        await db.SaveChangesAsync(TestContext.Current.CancellationToken);

        var controller = CreateController(db, userId);
        var request = new SyncRequest
        {
            ShoppingItems =
            [
                CreateShoppingDto(staleItemId, "Stale update", initialUpdatedAt.AddMinutes(-1), version: 9),
                CreateShoppingDto(newerItemId, "New value", initialUpdatedAt.AddMinutes(1), version: 2)
            ]
        };

        // Act
        await controller.Sync(request);

        // Assert
        var savedItems = await db.ShoppingListItems
            .OrderBy(item => item.Id)
            .ToListAsync(TestContext.Current.CancellationToken);
        var staleItem = savedItems.Single(item => item.Id == staleItemId);
        Assert.Equal("Keep this", staleItem.Name);
        Assert.Equal(3, staleItem.Version);

        var newerItem = savedItems.Single(item => item.Id == newerItemId);
        Assert.Equal("New value", newerItem.Name);
        Assert.Equal(4, newerItem.Version);
    }

    [Fact]
    public async Task Sync_DoesNotModifyOrReturnAnotherUsersItems()
    {
        // Arrange
        var userId = Guid.NewGuid();
        var otherUserId = Guid.NewGuid();
        var otherUsersItemId = Guid.NewGuid();
        var updatedAt = new DateTime(2026, 10, 28, 12, 0, 0, DateTimeKind.Utc);
        await using var connection = await CreateOpenConnectionAsync();
        await using var db = await CreateDatabaseAsync(connection);
        db.ShoppingListItems.Add(CreateShoppingItem(otherUsersItemId, otherUserId, "Private item", updatedAt, version: 2));
        await db.SaveChangesAsync(TestContext.Current.CancellationToken);

        var controller = CreateController(db, userId);
        var request = new SyncRequest
        {
            ShoppingItems =
            [
                CreateShoppingDto(otherUsersItemId, "Tampered item", updatedAt.AddMinutes(1), version: 3)
            ]
        };

        // Act
        var result = await controller.Sync(request);

        // Assert
        var response = Assert.IsType<SyncResponse>(Assert.IsType<OkObjectResult>(result.Result).Value);
        Assert.Empty(response.ShoppingItems);
        var storedItem = await db.ShoppingListItems.SingleAsync(TestContext.Current.CancellationToken);
        Assert.Equal(otherUserId, storedItem.UserId);
        Assert.Equal("Private item", storedItem.Name);
        Assert.Equal(2, storedItem.Version);
    }

    [Fact]
    public async Task Sync_ReturnsOnlyCurrentUsersItemsUpdatedAfterLastSync()
    {
        // Arrange
        var userId = Guid.NewGuid();
        var otherUserId = Guid.NewGuid();
        var lastSync = new DateTime(2026, 10, 28, 12, 0, 0, DateTimeKind.Utc);
        await using var connection = await CreateOpenConnectionAsync();
        await using var db = await CreateDatabaseAsync(connection);
        db.ShoppingListItems.AddRange(
            CreateShoppingItem(Guid.NewGuid(), userId, "At sync boundary", lastSync, version: 1),
            CreateShoppingItem(Guid.NewGuid(), userId, "Updated after sync", lastSync.AddTicks(1), version: 1),
            CreateShoppingItem(Guid.NewGuid(), otherUserId, "Other user's item", lastSync.AddMinutes(1), version: 1));
        await db.SaveChangesAsync(TestContext.Current.CancellationToken);
        var controller = CreateController(db, userId);
        var request = new SyncRequest { LastSyncTimestamp = new DateTimeOffset(lastSync) };

        // Act
        var result = await controller.Sync(request);

        // Assert
        var response = Assert.IsType<SyncResponse>(Assert.IsType<OkObjectResult>(result.Result).Value);
        var item = Assert.Single(response.ShoppingItems);
        Assert.Equal("Updated after sync", item.Name);
    }

    [Fact]
    public async Task Sync_ReturnsAndRetainsCanonicalTombstoneForRequestedItem()
    {
        var userId = Guid.NewGuid();
        var itemId = Guid.NewGuid();
        var updatedAt = new DateTime(2026, 10, 28, 12, 0, 0, DateTimeKind.Utc);
        var lastSync = updatedAt.AddHours(1);
        await using var connection = await CreateOpenConnectionAsync();
        await using var db = await CreateDatabaseAsync(connection);
        var deletedItem = CreateShoppingItem(itemId, userId, "Deleted item", updatedAt, version: 3);
        deletedItem.IsDeleted = true;
        deletedItem.DeletedAt = updatedAt;
        db.ShoppingListItems.Add(deletedItem);
        await db.SaveChangesAsync(TestContext.Current.CancellationToken);

        var controller = CreateController(db, userId);
        var result = await controller.Sync(new SyncRequest
        {
            LastSyncTimestamp = new DateTimeOffset(lastSync),
            ShoppingItems =
            [
                CreateShoppingDto(itemId, "Stale active item", updatedAt.AddMinutes(-1), version: 1)
            ]
        });

        var response = Assert.IsType<SyncResponse>(Assert.IsType<OkObjectResult>(result.Result).Value);
        var returnedItem = Assert.Single(response.ShoppingItems);
        Assert.Equal(itemId, returnedItem.Id);
        Assert.True(returnedItem.IsDeleted);
        Assert.Equal(updatedAt, returnedItem.DeletedAt?.UtcDateTime);

        var storedItem = await db.ShoppingListItems.SingleAsync(TestContext.Current.CancellationToken);
        Assert.True(storedItem.IsDeleted);
        Assert.Equal(updatedAt, storedItem.DeletedAt);
        Assert.Equal(3, storedItem.Version);
    }

    [Fact]
    public async Task Sync_ReturnsUnauthorizedWhenUserIdClaimIsMissing()
    {
        // Arrange
        await using var connection = await CreateOpenConnectionAsync();
        await using var db = await CreateDatabaseAsync(connection);
        var controller = CreateController(db, null);

        // Act
        var result = await controller.Sync(new SyncRequest());

        // Assert
        Assert.IsType<UnauthorizedResult>(result.Result);
        Assert.Empty(await db.ShoppingListItems.ToListAsync(TestContext.Current.CancellationToken));
        Assert.Empty(await db.PantryItems.ToListAsync(TestContext.Current.CancellationToken));
    }

    private static async Task<SqliteConnection> CreateOpenConnectionAsync()
    {
        var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync(TestContext.Current.CancellationToken);
        return connection;
    }

    private static async Task<AppDbContext> CreateDatabaseAsync(SqliteConnection connection)
    {
        var options = new DbContextOptionsBuilder<AppDbContext>()
            .UseSqlite(connection)
            .Options;
        var db = new AppDbContext(options);
        await db.Database.EnsureCreatedAsync(TestContext.Current.CancellationToken);
        return db;
    }

    private static SyncController CreateController(AppDbContext db, Guid? userId)
    {
        var controller = new SyncController(db)
        {
            ControllerContext = new ControllerContext
            {
                HttpContext = new DefaultHttpContext
                {
                    User = new ClaimsPrincipal(
                        new ClaimsIdentity(
                            userId is null
                                ? []
                                : [new Claim("sub", userId.Value.ToString())],
                            "Test"))
                }
            }
        };

        return controller;
    }

    private static ShoppingListItem CreateShoppingItem(
        Guid id,
        Guid userId,
        string name,
        DateTime updatedAt,
        long version) =>
        new()
        {
            Id = id,
            UserId = userId,
            Name = name,
            Quantity = 1,
            UpdatedAt = updatedAt,
            Version = version
        };

    private static SyncShoppingItemDto CreateShoppingDto(
        Guid id,
        string name,
        DateTime updatedAt,
        long version) =>
        new()
        {
            Id = id,
            Name = name,
            Quantity = 2,
            Barcode = string.Empty,
            IsBought = false,
            UpdatedAt = new DateTimeOffset(updatedAt),
            IsDeleted = false,
            Version = version
        };
}
