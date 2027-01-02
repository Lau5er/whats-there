using System.Security.Claims;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Data.Sqlite;
using WhatsThere.Api.Controllers;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Services;
using WhatsThere.Api.Services.Sync;
using WhatsThere.Generated;

namespace WhatsThere.Api.Tests.Services;

public sealed class SyncServiceTest : IAsyncLifetime
{
    private readonly SqliteConnection _connection = new("Data Source=:memory:");
    private AppDbContext _db = null!;
    private readonly Guid _anna = Guid.NewGuid();
    private readonly Guid _ben = Guid.NewGuid();
    private readonly Guid _stranger = Guid.NewGuid();
    private readonly Guid _family = Guid.NewGuid();
    private static CancellationToken Ct => TestContext.Current.CancellationToken;

    public async ValueTask InitializeAsync()
    {
        await _connection.OpenAsync(Ct);
        _db = new AppDbContext(new DbContextOptionsBuilder<AppDbContext>().UseSqlite(_connection).Options);
        await _db.Database.MigrateAsync(Ct);

        foreach (var (id, name) in new[] { (_anna, "anna"), (_ben, "ben"), (_stranger, "stranger") })
            _db.Users.Add(new User { Id = id, Username = name, PasswordHash = "x", CreatedAt = DateTime.UtcNow });
        _db.Households.Add(new Household { Id = _family, Name = "Family", CreatedAt = DateTime.UtcNow });
        await _db.SaveChangesAsync(Ct);
        await JoinAsync(_anna, _family);
        await JoinAsync(_ben, _family);
    }

    public async ValueTask DisposeAsync()
    {
        await _db.DisposeAsync();
        await _connection.DisposeAsync();
    }

    private async Task JoinAsync(Guid userId, Guid householdId)
    {
        await using var tx = await _db.Database.BeginTransactionAsync(Ct);
        await Invites.AddMemberAsync(_db, householdId, userId, DateTime.UtcNow, Ct);
        await _db.SaveChangesAsync(Ct);
        await tx.CommitAsync(Ct);
        _db.ChangeTracker.Clear();
    }

    private Task<SyncResponse> SyncAsync(Guid userId, SyncRequest request) =>
        new SyncService(_db).SyncAsync(userId, request, Ct);

    private static ShoppingListOp NewList(Guid id, string name, Guid? householdId = null) => new()
    {
        OpId = Guid.NewGuid(), Id = id, Fields = ["name", "householdId"], Name = name, HouseholdId = householdId
    };

    private static ShoppingItemOp NewItem(Guid id, Guid listId, string name, int quantity = 1) => new()
    {
        OpId = Guid.NewGuid(), Id = id, Fields = ["listId", "name"], ListId = listId, Name = name, QuantityDelta = quantity
    };

    private static PantryItemOp NewPantry(Guid id, Guid householdId, string name, int quantity) => new()
    {
        OpId = Guid.NewGuid(), Id = id, Fields = ["householdId", "name"], HouseholdId = householdId, Name = name,
        QuantityDelta = quantity
    };

    [Fact]
    public async Task CreatesEntitiesAndReturnsThemWithACursor()
    {
        var listId = Guid.NewGuid();
        var itemId = Guid.NewGuid();
        var pantryId = Guid.NewGuid();

        var response = await SyncAsync(_anna, new SyncRequest
        {
            ShoppingListOps = [NewList(listId, "Weekly", _family)],
            ShoppingItemOps = [NewItem(itemId, listId, "Milk", 2)],
            PantryItemOps = [NewPantry(pantryId, _family, "Rice", 3)]
        });

        Assert.Empty(response.RejectedOpIds);
        Assert.True(response.Cursor > 0);
        Assert.Equal("Weekly", Assert.Single(response.ShoppingLists).Name);
        Assert.Equal(2, Assert.Single(response.ShoppingItems).Quantity);
        Assert.Equal(3, Assert.Single(response.PantryItems).Quantity);
        Assert.Equal(listId, Assert.Single(response.ShoppingListIds));
        Assert.Equal("Family", Assert.Single(response.Households).Name);
    }

    [Fact]
    public async Task RetriedOpsAreAppliedOnce()
    {
        var pantryId = Guid.NewGuid();
        var request = new SyncRequest { PantryItemOps = [NewPantry(pantryId, _family, "Rice", 3)] };

        await SyncAsync(_anna, request);
        var retry = await SyncAsync(_anna, request);

        Assert.Equal(3, Assert.Single(retry.PantryItems).Quantity);
    }

    [Fact]
    public async Task ConcurrentQuantityChangesAddUp()
    {
        var pantryId = Guid.NewGuid();
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [NewPantry(pantryId, _family, "Eggs", 6)] });

        // Both used eggs offline, then synced one after the other.
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [new() { OpId = Guid.NewGuid(), Id = pantryId, QuantityDelta = -2 }] });
        var response = await SyncAsync(_ben, new SyncRequest { PantryItemOps = [new() { OpId = Guid.NewGuid(), Id = pantryId, QuantityDelta = -3 }] });

        Assert.Equal(1, Assert.Single(response.PantryItems).Quantity);
    }

    [Fact]
    public async Task EditsOfDifferentFieldsBothSurvive()
    {
        var listId = Guid.NewGuid();
        var itemId = Guid.NewGuid();
        await SyncAsync(_anna, new SyncRequest
        {
            ShoppingListOps = [NewList(listId, "Weekly", _family)],
            ShoppingItemOps = [NewItem(itemId, listId, "Milk")]
        });

        await SyncAsync(_anna, new SyncRequest
        {
            ShoppingItemOps = [new() { OpId = Guid.NewGuid(), Id = itemId, Fields = ["name"], Name = "Oat milk" }]
        });
        var response = await SyncAsync(_ben, new SyncRequest
        {
            ShoppingItemOps = [new() { OpId = Guid.NewGuid(), Id = itemId, Fields = ["isBought"], IsBought = true }]
        });

        var item = Assert.Single(response.ShoppingItems);
        Assert.Equal("Oat milk", item.Name);
        Assert.True(item.IsBought);
    }

    [Fact]
    public async Task DeleteWinsOverLaterEdit()
    {
        var pantryId = Guid.NewGuid();
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [NewPantry(pantryId, _family, "Rice", 1)] });
        var benCursor = (await SyncAsync(_ben, new SyncRequest())).Cursor;
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [new() { OpId = Guid.NewGuid(), Id = pantryId, Delete = true }] });

        // Ben edited offline before he learned about the delete.
        var response = await SyncAsync(_ben, new SyncRequest
        {
            Cursor = benCursor,
            PantryItemOps = [new() { OpId = Guid.NewGuid(), Id = pantryId, Fields = ["name"], Name = "Basmati" }]
        });

        var item = Assert.Single(response.PantryItems);
        Assert.True(item.IsDeleted);
        Assert.Equal("Rice", item.Name);
    }

    [Fact]
    public async Task OutsidersCannotSeeOrChangeHouseholdData()
    {
        var pantryId = Guid.NewGuid();
        var privateListId = Guid.NewGuid();
        await SyncAsync(_anna, new SyncRequest
        {
            PantryItemOps = [NewPantry(pantryId, _family, "Rice", 1)],
            ShoppingListOps = [NewList(privateListId, "Anna's private list")]
        });

        var editOp = new PantryItemOp { OpId = Guid.NewGuid(), Id = pantryId, QuantityDelta = 100 };
        var addToForeignList = NewItem(Guid.NewGuid(), privateListId, "Sneaky");
        var response = await SyncAsync(_stranger, new SyncRequest
        {
            PantryItemOps = [editOp, NewPantry(Guid.NewGuid(), _family, "Planted", 1)],
            ShoppingItemOps = [addToForeignList]
        });

        Assert.Equal(3, response.RejectedOpIds.Count);
        Assert.Empty(response.PantryItems);
        Assert.Empty(response.ShoppingLists);
        Assert.Equal(1, (await _db.PantryItems.SingleAsync(Ct)).Quantity);

        var benView = await SyncAsync(_ben, new SyncRequest());
        Assert.DoesNotContain(privateListId, benView.ShoppingListIds);
    }

    [Fact]
    public async Task SharingAListDeliversItsOlderItemsToMembers()
    {
        var listId = Guid.NewGuid();
        await SyncAsync(_anna, new SyncRequest
        {
            ShoppingListOps = [NewList(listId, "Party")],
            ShoppingItemOps = [NewItem(Guid.NewGuid(), listId, "Chips"), NewItem(Guid.NewGuid(), listId, "Soda")]
        });
        var benCursor = (await SyncAsync(_ben, new SyncRequest())).Cursor;

        await SyncAsync(_anna, new SyncRequest
        {
            ShoppingListOps = [new() { OpId = Guid.NewGuid(), Id = listId, Fields = ["householdId"], HouseholdId = _family }]
        });
        var response = await SyncAsync(_ben, new SyncRequest { Cursor = benCursor });

        Assert.Single(response.ShoppingLists);
        Assert.Equal(2, response.ShoppingItems.Count);

        // Unsharing again removes it from Ben's accessible lists.
        await SyncAsync(_anna, new SyncRequest
        {
            ShoppingListOps = [new() { OpId = Guid.NewGuid(), Id = listId, Fields = ["householdId"], HouseholdId = null }]
        });
        Assert.DoesNotContain(listId, (await SyncAsync(_ben, new SyncRequest { Cursor = response.Cursor })).ShoppingListIds);
    }

    [Fact]
    public async Task OnlyTheOwnerCanDeleteOrReshareAList()
    {
        var listId = Guid.NewGuid();
        await SyncAsync(_anna, new SyncRequest { ShoppingListOps = [NewList(listId, "Weekly", _family)] });

        var response = await SyncAsync(_ben, new SyncRequest
        {
            ShoppingListOps =
            [
                new() { OpId = Guid.NewGuid(), Id = listId, Delete = true },
                new() { OpId = Guid.NewGuid(), Id = listId, Fields = ["name"], Name = "Renamed by Ben" }
            ]
        });

        Assert.Single(response.RejectedOpIds);
        var list = Assert.Single(response.ShoppingLists);
        Assert.False(list.IsDeleted);
        Assert.Equal("Renamed by Ben", list.Name);
    }

    [Fact]
    public async Task JoiningAHouseholdDeliversItsExistingData()
    {
        var pantryId = Guid.NewGuid();
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [NewPantry(pantryId, _family, "Rice", 1)] });
        var strangerCursor = (await SyncAsync(_stranger, new SyncRequest())).Cursor;

        await JoinAsync(_stranger, _family);
        var response = await SyncAsync(_stranger, new SyncRequest { Cursor = strangerCursor });

        Assert.Equal(pantryId, Assert.Single(response.PantryItems).Id);
    }

    [Fact]
    public async Task InvalidStoreReferenceRejectsOnlyThatOp()
    {
        var listId = Guid.NewGuid();
        var badItem = NewItem(Guid.NewGuid(), listId, "Bread");
        badItem.Fields.Add("storeId");
        badItem.StoreId = Guid.NewGuid();

        var response = await SyncAsync(_anna, new SyncRequest
        {
            ShoppingListOps = [NewList(listId, "Weekly")],
            ShoppingItemOps = [badItem, NewItem(Guid.NewGuid(), listId, "Butter")]
        });

        Assert.Equal(badItem.OpId, Assert.Single(response.RejectedOpIds));
        Assert.Equal("Butter", Assert.Single(response.ShoppingItems).Name);
    }

    [Fact]
    public async Task OnlyChangesAfterTheCursorArePulled()
    {
        var first = await SyncAsync(_anna, new SyncRequest { PantryItemOps = [NewPantry(Guid.NewGuid(), _family, "Rice", 1)] });
        var second = await SyncAsync(_anna, new SyncRequest
        {
            Cursor = first.Cursor,
            PantryItemOps = [NewPantry(Guid.NewGuid(), _family, "Pasta", 1)]
        });
        var third = await SyncAsync(_anna, new SyncRequest { Cursor = second.Cursor });

        Assert.Equal("Pasta", Assert.Single(second.PantryItems).Name);
        Assert.Empty(third.PantryItems);
        Assert.Equal(second.Cursor, third.Cursor);
    }

    [Fact]
    public async Task CheckoffEventsAreStoredOnce()
    {
        var storeId = Guid.NewGuid();
        var locationId = Guid.NewGuid();
        var checkoff = new CheckoffEventDto
        {
            Id = Guid.NewGuid(), StoreLocationId = locationId, ItemKey = "Milk", TripId = Guid.NewGuid(), Position = 0
        };
        var request = new SyncRequest
        {
            StoreChainOps = [new() { OpId = Guid.NewGuid(), Id = storeId, Fields = ["name"], Name = "Lidl" }],
            StoreLocationOps =
            [
                new()
                {
                    OpId = Guid.NewGuid(), Id = locationId, Fields = ["storeId", "name", "latitude", "longitude"],
                    StoreId = storeId, Name = "Centrum", Latitude = 58.28, Longitude = 12.28
                }
            ],
            CheckoffEvents = [checkoff]
        };

        await SyncAsync(_anna, request);
        var response = await SyncAsync(_ben, request);

        var stored = Assert.Single(response.CheckoffEvents);
        Assert.Equal("milk", stored.ItemKey);
    }

    [Fact]
    public async Task InviteCodesWorkOnceAndExpire()
    {
        var code = Invites.NewCode();
        var expired = Invites.NewCode();
        _db.Invites.AddRange(
            new Invite { Id = Guid.NewGuid(), CodeHash = Invites.Hash(code), HouseholdId = _family, CreatedByUserId = _anna, ExpiresAt = DateTime.UtcNow.AddHours(1) },
            new Invite { Id = Guid.NewGuid(), CodeHash = Invites.Hash(expired), HouseholdId = _family, CreatedByUserId = _anna, ExpiresAt = DateTime.UtcNow.AddHours(-1) });
        await _db.SaveChangesAsync(Ct);

        Assert.Null(await Invites.RedeemAsync(_db, expired, _stranger, Ct));
        await using (var tx = await _db.Database.BeginTransactionAsync(Ct))
        {
            // Codes are case- and dash-insensitive.
            Assert.Equal(_family, await Invites.RedeemAsync(_db, code.ToLowerInvariant().Replace("-", ""), _stranger, Ct));
            await _db.SaveChangesAsync(Ct);
            await tx.CommitAsync(Ct);
        }
        Assert.Null(await Invites.RedeemAsync(_db, code, _stranger, Ct));
        Assert.True(await _db.HouseholdMembers.AnyAsync(m => m.UserId == _stranger && m.HouseholdId == _family, Ct));
    }

    [Fact]
    public async Task PantryLocationIsSyncedAndValidated()
    {
        var milk = Guid.NewGuid();
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [NewPantry(milk, _family, "Milk", 1)] });
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [new() { OpId = Guid.NewGuid(), Id = milk, Fields = ["location"], Location = "fridge" }] });
        Assert.Equal("fridge", Assert.Single((await SyncAsync(_ben, new SyncRequest())).PantryItems).Location);

        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [new() { OpId = Guid.NewGuid(), Id = milk, Fields = ["location"], Location = "garage" }] });
        Assert.Null(Assert.Single((await SyncAsync(_ben, new SyncRequest())).PantryItems).Location);
    }

    private async Task<List<HistoryEventDto>> HistoryAsync(Guid userId)
    {
        var controller = new AccountController(_db)
        {
            ControllerContext = new ControllerContext
            {
                HttpContext = new DefaultHttpContext
                {
                    User = new ClaimsPrincipal(new ClaimsIdentity([new Claim(ClaimTypes.NameIdentifier, userId.ToString())]))
                }
            }
        };
        var result = await controller.GetHistory(90);
        return Assert.IsAssignableFrom<IEnumerable<HistoryEventDto>>(Assert.IsType<OkObjectResult>(result.Result).Value).ToList();
    }

    private static ShoppingItemOp Tick(Guid id, bool bought) => new()
    {
        OpId = Guid.NewGuid(), Id = id, Fields = ["isBought"], IsBought = bought
    };

    [Fact]
    public async Task TickingOffRecordsAPurchaseAndUntickingTakesItBack()
    {
        Guid listId = Guid.NewGuid(), milk = Guid.NewGuid(), bread = Guid.NewGuid();
        await SyncAsync(_anna, new SyncRequest
        {
            ShoppingListOps = [NewList(listId, "Family list", _family)],
            ShoppingItemOps = [NewItem(milk, listId, "Milk", 2), NewItem(bread, listId, "Bread")]
        });

        await SyncAsync(_ben, new SyncRequest { ShoppingItemOps = [Tick(milk, true), Tick(bread, true)] });
        await SyncAsync(_ben, new SyncRequest { ShoppingItemOps = [Tick(bread, false)] }); // slip of the finger
        await SyncAsync(_ben, new SyncRequest { ShoppingItemOps = [Tick(milk, true)] });   // already bought: no second entry

        var history = await HistoryAsync(_anna);
        var e = Assert.Single(history);
        Assert.Equal(("Milk", 2, HistoryEventDtoKind.Bought, "ben"), (e.Name, e.Quantity, e.Kind, e.Username));
    }

    [Fact]
    public async Task LoweringPantryStockRecordsWhatWasUsed()
    {
        var eggs = Guid.NewGuid();
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [NewPantry(eggs, _family, "Eggs", 6)] });
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [new() { OpId = Guid.NewGuid(), Id = eggs, QuantityDelta = -2 }] });
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [new() { OpId = Guid.NewGuid(), Id = eggs, QuantityDelta = 3 }] });
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [new() { OpId = Guid.NewGuid(), Id = eggs, QuantityDelta = -20 }] }); // clamped at 0

        var used = (await HistoryAsync(_ben)).Select(e => (e.Kind, e.Quantity)).ToList();
        Assert.Equal([(HistoryEventDtoKind.Used, 7), (HistoryEventDtoKind.Used, 2)], used);
    }

    [Fact]
    public async Task HistoryOfPrivateListsAndOtherHouseholdsStaysHidden()
    {
        Guid privateList = Guid.NewGuid(), item = Guid.NewGuid(), pantry = Guid.NewGuid();
        await SyncAsync(_anna, new SyncRequest
        {
            ShoppingListOps = [NewList(privateList, "Anna's own")],
            ShoppingItemOps = [NewItem(item, privateList, "Gift")],
            PantryItemOps = [NewPantry(pantry, _family, "Rice", 2)]
        });
        await SyncAsync(_anna, new SyncRequest
        {
            ShoppingItemOps = [Tick(item, true)],
            PantryItemOps = [new() { OpId = Guid.NewGuid(), Id = pantry, QuantityDelta = -1 }]
        });

        Assert.Equal(2, (await HistoryAsync(_anna)).Count);
        Assert.Equal("Rice", Assert.Single(await HistoryAsync(_ben)).Name);
        Assert.Empty(await HistoryAsync(_stranger));
    }

    private async Task<ShoppingListItem?> OpenRestockItem(Guid pantryId) =>
        await _db.ShoppingListItems.AsNoTracking()
            .SingleOrDefaultAsync(i => i.RestockForPantryItemId == pantryId && !i.IsDeleted && !i.IsBought, Ct);

    private Task<SyncResponse> Consume(Guid user, Guid pantryId, int delta) =>
        SyncAsync(user, new SyncRequest { PantryItemOps = [new() { OpId = Guid.NewGuid(), Id = pantryId, QuantityDelta = delta }] });

    [Fact]
    public async Task FallingBelowTargetPutsTheShortfallOnTheSharedList()
    {
        var listId = Guid.NewGuid();
        var pantryId = Guid.NewGuid();
        var create = NewPantry(pantryId, _family, "Milk", 5);
        create.Fields.Add("targetQuantity");
        create.TargetQuantity = 4;
        await SyncAsync(_anna, new SyncRequest { ShoppingListOps = [NewList(listId, "Weekly", _family)], PantryItemOps = [create] });
        Assert.Null(await OpenRestockItem(pantryId));

        await Consume(_ben, pantryId, -2);   // 3 left: one short
        var item = await OpenRestockItem(pantryId);
        Assert.Equal(1, item!.Quantity);
        Assert.Equal(listId, item.ListId);
        Assert.Equal("Milk", item.Name);

        await Consume(_ben, pantryId, -2);   // 1 left: follows the shortfall
        Assert.Equal(3, (await OpenRestockItem(pantryId))!.Quantity);

        await Consume(_anna, pantryId, 3);   // full again: open item goes away
        Assert.Null(await OpenRestockItem(pantryId));
    }

    [Fact]
    public async Task DeletingTheRestockItemByHandWinsUntilStockWasFullAgain()
    {
        var pantryId = Guid.NewGuid();
        var create = NewPantry(pantryId, _family, "Eggs", 2);
        create.Fields.Add("targetQuantity");
        create.TargetQuantity = 2;
        await SyncAsync(_anna, new SyncRequest { ShoppingListOps = [NewList(Guid.NewGuid(), "Weekly", _family)], PantryItemOps = [create] });

        await Consume(_anna, pantryId, -1);
        var item = await OpenRestockItem(pantryId);
        await SyncAsync(_anna, new SyncRequest { ShoppingItemOps = [new() { OpId = Guid.NewGuid(), Id = item!.Id, Delete = true }] });

        await Consume(_anna, pantryId, -1);  // still below target: stays gone
        Assert.Null(await OpenRestockItem(pantryId));

        await Consume(_anna, pantryId, 2);   // full again ...
        await Consume(_anna, pantryId, -1);  // ... and below: comes back
        Assert.Equal(1, (await OpenRestockItem(pantryId))!.Quantity);
    }

    [Fact]
    public async Task NewItemWithTargetAndNoStockIsAddedRightAway()
    {
        var pantryId = Guid.NewGuid();
        var create = NewPantry(pantryId, _family, "Rice", 0);
        create.Fields.Add("targetQuantity");
        create.TargetQuantity = 1;
        await SyncAsync(_anna, new SyncRequest { ShoppingListOps = [NewList(Guid.NewGuid(), "Weekly", _family)], PantryItemOps = [create] });

        Assert.Equal(1, (await OpenRestockItem(pantryId))!.Quantity);
    }

    private static PantryItemOp InGroup(Guid id, string? group, int? target = null) => new()
    {
        OpId = Guid.NewGuid(), Id = id, Fields = ["groupName", "targetQuantity"], GroupName = group, TargetQuantity = target
    };

    private static PantryItemOp Stock(Guid id, int delta) => new() { OpId = Guid.NewGuid(), Id = id, Fields = [], QuantityDelta = delta };

    private Task<List<ShoppingListItem>> OpenItems() =>
        _db.ShoppingListItems.AsNoTracking().Where(i => !i.IsDeleted && !i.IsBought).ToListAsync(Ct);

    // Two brands of tomatoes, 2 + 1 in stock, together at least 3.
    private async Task<(Guid Oro, Guid Baresa)> TomatoesAsync()
    {
        var (oro, baresa, lidl) = (Guid.NewGuid(), Guid.NewGuid(), Guid.NewGuid());
        var inLidl = NewPantry(baresa, _family, "Baresa", 1);
        inLidl.Fields.Add("storeId");
        inLidl.StoreId = lidl;
        await SyncAsync(_anna, new SyncRequest
        {
            StoreChainOps = [new StoreChainOp { OpId = Guid.NewGuid(), Id = lidl, Fields = ["name"], Name = "Lidl" }],
            ShoppingListOps = [NewList(Guid.NewGuid(), "Groceries", _family)],
            PantryItemOps = [NewPantry(oro, _family, "Oro", 2), inLidl, InGroup(oro, "Tomatoes", 3), InGroup(baresa, "Tomatoes", 3)]
        });
        return (oro, baresa);
    }

    [Fact]
    public async Task AlternativesCountTogetherAndAreBoughtAsOneItem()
    {
        var (oro, baresa) = await TomatoesAsync();
        Assert.Empty(await OpenItems());

        var pulled = await SyncAsync(_ben, new SyncRequest { PantryItemOps = [Stock(baresa, -1)] });
        Assert.All(pulled.PantryItems, p => Assert.Equal("Tomatoes", p.GroupName));
        var item = Assert.Single(await OpenItems());
        Assert.Equal(("Tomatoes", 1, "Baresa (Lidl), Oro", null, null), (item.Name, item.Quantity, item.Note, item.Barcode, item.StoreId));
        Assert.Equal(baresa, item.RestockForPantryItemId);

        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [Stock(oro, -2)] });
        Assert.Equal(3, Assert.Single(await OpenItems()).Quantity);
        // Any of them fills it up.
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [Stock(oro, 3)] });
        Assert.Empty(await OpenItems());
    }

    [Fact]
    public async Task GroupingItemsAlreadyOnTheListLeavesOneOfThem()
    {
        var (a, b) = (Guid.NewGuid(), Guid.NewGuid());
        await SyncAsync(_anna, new SyncRequest
        {
            ShoppingListOps = [NewList(Guid.NewGuid(), "Groceries", _family)],
            PantryItemOps = [NewPantry(a, _family, "A", 0), NewPantry(b, _family, "B", 1), InGroup(a, null, 2), InGroup(b, null, 2)]
        });
        Assert.Equal(2, (await OpenItems()).Count);

        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [InGroup(a, "Milk", 2), InGroup(b, "Milk", 2)] });
        var item = Assert.Single(await OpenItems());
        Assert.Equal(("Milk", 1, "A, B"), (item.Name, item.Quantity, item.Note));
    }

    [Fact]
    public async Task LeavingOrDeletingFromAGroupKeepsTheListRight()
    {
        var (oro, baresa) = await TomatoesAsync();
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [Stock(baresa, -1)] });

        // The entry belonged to Baresa; Oro is still one short.
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [new PantryItemOp { OpId = Guid.NewGuid(), Id = baresa, Delete = true }] });
        var item = Assert.Single(await OpenItems());
        Assert.Equal((oro, 1, null), (item.RestockForPantryItemId, item.Quantity, item.Note));

        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [InGroup(oro, null, 2)] });
        Assert.Empty(await OpenItems());
    }

    [Fact]
    public async Task AnItemThatLeavesItsGroupIsBoughtOnItsOwn()
    {
        var (oro, baresa) = await TomatoesAsync();
        await SyncAsync(_anna, new SyncRequest { PantryItemOps = [Stock(baresa, -1), InGroup(baresa, null, 1)] });
        var items = (await OpenItems()).OrderBy(i => i.Name).ToList();
        Assert.Equal([("Baresa", 1, (Guid?)baresa), ("Oro", 1, oro)], items.Select(i => (i.Name, i.Quantity, i.RestockForPantryItemId)));
    }
}
