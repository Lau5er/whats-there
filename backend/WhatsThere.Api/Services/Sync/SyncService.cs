using WhatsThere.Api.Controllers;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Services.Products;
using WhatsThere.Generated;

namespace WhatsThere.Api.Services.Sync;

// Push: ops are applied in server arrival order, at most once (by opId). Only the fields an op names
// are written, so concurrent edits of different fields both survive; quantities only change by delta.
// Deletes win over later edits. Pull: every row in the user's scope with Seq > cursor. See docs/SYNC.md.
public sealed class SyncService(AppDbContext db)
{
    private const int MaxNameLength = 200;
    private const int MaxNoteLength = 200;
    private const int MaxListNameLength = 100;
    public const int HistoryDays = 365;

    public async Task<SyncResponse> SyncAsync(Guid userId, SyncRequest request, CancellationToken ct)
    {
        var now = DateTime.UtcNow;
        var rejected = new List<Guid>();

        await using (var tx = await db.Database.BeginTransactionAsync(ct))
        {
            var seq = await SyncSequence.LockAsync(db, now, ct);
            var ctx = new ApplyContext(userId, await db.HouseholdIdsAsync(userId, ct), seq);
            var opIds = OpIds(request);
            var applied = (await db.AppliedOps.Where(o => opIds.Contains(o.OpId)).Select(o => o.OpId).ToListAsync(ct))
                .ToHashSet();

            async Task Run<TOp>(IEnumerable<TOp>? ops, Func<TOp, Guid> opId, Func<TOp, Task<bool>> apply)
            {
                foreach (var op in ops ?? [])
                {
                    if (!applied.Add(opId(op)))
                        continue;
                    if (await apply(op))
                        db.AppliedOps.Add(new AppliedOp { OpId = opId(op), AppliedAt = now });
                    else
                        rejected.Add(opId(op));
                }
            }

            // Parents before children, so creates within one request can reference each other.
            await Run(request.StoreChainOps, o => o.OpId, o => ApplyAsync(o, ctx, ct));
            await Run(request.StoreLocationOps, o => o.OpId, o => ApplyAsync(o, ctx, ct));
            await Run(request.ShoppingListOps, o => o.OpId, o => ApplyAsync(o, ctx, ct));
            await Run(request.ShoppingItemOps, o => o.OpId, o => ApplyAsync(o, ctx, ct));
            await Run(request.PantryItemOps, o => o.OpId, o => ApplyAsync(o, ctx, ct));
            await AddCheckoffEventsAsync(request.CheckoffEvents ?? [], ctx, now, ct);

            await db.AppliedOps.Where(o => o.AppliedAt < now.AddDays(-90)).ExecuteDeleteAsync(ct);
            await db.HistoryEvents.Where(e => e.At < now.AddDays(-HistoryDays)).ExecuteDeleteAsync(ct);
            await db.SaveChangesAsync(ct);
            await tx.CommitAsync(ct);
        }

        db.ChangeTracker.Clear();
        return await PullAsync(userId, Math.Max(0, request.Cursor), rejected, ct);
    }

    private sealed record ApplyContext(Guid UserId, List<Guid> Households, SyncSequence Seq);

    private static bool Has(List<string>? fields, string name) => fields?.Contains(name) == true;

    private static string? CleanName(string? value, int maxLength) =>
        string.IsNullOrWhiteSpace(value) || value.Trim().Length > maxLength ? null : value.Trim();

    private static string? CleanOptional(string? value, int maxLength = 500) =>
        string.IsNullOrWhiteSpace(value) ? null : value.Trim()[..Math.Min(value.Trim().Length, maxLength)];

    private static bool IsHttpUrl(string? value) =>
        value is null || (Uri.TryCreate(value, UriKind.Absolute, out var uri) && uri.Scheme is "http" or "https");

    // One of this household's photos (a photo of another household must not be borrowed by its id).
    private async Task<bool> IsOwnPhotoAsync(string? url, Guid householdId, CancellationToken ct) =>
        PhotosController.IdOf(url) is { } id && await db.ItemPhotos.AnyAsync(p => p.Id == id && p.HouseholdId == householdId, ct);

    // A replaced or removed photo nobody else shows any more is deleted. Deleted items keep theirs (undo).
    private async Task DeletePhotoIfUnusedAsync(PantryItem item, string? oldUrl, CancellationToken ct)
    {
        if (item.ImageUrl == oldUrl || PhotosController.IdOf(oldUrl) is not { } id)
            return;
        if (!await db.PantryItems.AnyAsync(p => p.Id != item.Id && p.ImageUrl == oldUrl, ct) &&
            await db.ItemPhotos.FindAsync([id], ct) is { } photo)
            db.ItemPhotos.Remove(photo); // saved together with the item
    }

    // A bad reference would fail the whole SaveChanges on its foreign key, so check it up front.
    private async Task<bool> StoreExistsAsync(Guid? storeId, CancellationToken ct) =>
        storeId is null || await db.Stores.FindAsync([storeId.Value], ct) is not null;

    private async Task<bool> ApplyAsync(StoreChainOp op, ApplyContext ctx, CancellationToken ct)
    {
        var store = await db.Stores.FindAsync([op.Id], ct);
        if (store is null)
        {
            if (op.Delete)
                return true;
            store = new Store { Id = op.Id };
            if (!Has(op.Fields, "name"))
                return false;
            db.Stores.Add(store);
        }
        else if (store.IsDeleted)
            return true;

        if (op.Delete)
            store.IsDeleted = true;
        else
        {
            if (Has(op.Fields, "name"))
            {
                if (CleanName(op.Name, MaxNameLength) is not { } name)
                    return Reject(store);
                store.Name = name;
            }
            if (Has(op.Fields, "brandColor"))
                store.BrandColor = CleanOptional(op.BrandColor, 32);
            if (Has(op.Fields, "logoUrl"))
            {
                if (!IsHttpUrl(CleanOptional(op.LogoUrl)))
                    return Reject(store);
                store.LogoUrl = CleanOptional(op.LogoUrl);
            }
        }

        ctx.Seq.Touch(store);
        return true;
    }

    private async Task<bool> ApplyAsync(StoreLocationOp op, ApplyContext ctx, CancellationToken ct)
    {
        var location = await db.StoreLocations.FindAsync([op.Id], ct);
        if (location is null)
        {
            if (op.Delete)
                return true;
            if (!Has(op.Fields, "storeId") || !Has(op.Fields, "name")
                || !Has(op.Fields, "latitude") || !Has(op.Fields, "longitude"))
                return false;
            location = new StoreLocation { Id = op.Id };
            db.StoreLocations.Add(location);
        }
        else if (location.IsDeleted)
            return true;

        if (op.Delete)
            location.IsDeleted = true;
        else
        {
            if (Has(op.Fields, "storeId"))
            {
                if (op.StoreId is not { } storeId || !await StoreExistsAsync(storeId, ct))
                    return Reject(location);
                location.StoreId = storeId;
            }
            if (Has(op.Fields, "name"))
            {
                if (CleanName(op.Name, MaxNameLength) is not { } name)
                    return Reject(location);
                location.Name = name;
            }
            if (Has(op.Fields, "latitude"))
            {
                if (op.Latitude is not (>= -90 and <= 90))
                    return Reject(location);
                location.Latitude = op.Latitude.Value;
            }
            if (Has(op.Fields, "longitude"))
            {
                if (op.Longitude is not (>= -180 and <= 180))
                    return Reject(location);
                location.Longitude = op.Longitude.Value;
            }
            if (Has(op.Fields, "radiusMeters"))
                location.RadiusMeters = Math.Clamp(op.RadiusMeters ?? 200, 10, 5000);
        }

        ctx.Seq.Touch(location);
        return true;
    }

    private async Task<bool> ApplyAsync(ShoppingListOp op, ApplyContext ctx, CancellationToken ct)
    {
        var list = await db.ShoppingLists.FindAsync([op.Id], ct);
        if (list is null)
        {
            if (op.Delete)
                return true;
            if (!Has(op.Fields, "name"))
                return false;
            list = new ShoppingList { Id = op.Id, OwnerUserId = ctx.UserId };
            db.ShoppingLists.Add(list);
        }
        else
        {
            if (!Access.CanAccess(list, ctx.UserId, ctx.Households))
                return false;
            if (list.IsDeleted)
                return true;
            if ((op.Delete || Has(op.Fields, "householdId")) && !Access.CanManage(list, ctx.UserId, ctx.Households))
                return false;
        }

        var items = db.ShoppingListItems.Where(i => i.ListId == list.Id && !i.IsDeleted);
        if (op.Delete)
        {
            list.IsDeleted = true;
            foreach (var item in await items.ToListAsync(ct))
            {
                item.IsDeleted = true;
                ctx.Seq.Touch(item);
            }
        }
        else
        {
            if (Has(op.Fields, "name"))
            {
                if (CleanName(op.Name, MaxListNameLength) is not { } name)
                    return Reject(list);
                list.Name = name;
            }
            if (Has(op.Fields, "householdId") && op.HouseholdId != list.HouseholdId)
            {
                if (op.HouseholdId is { } h && !ctx.Households.Contains(h))
                    return Reject(list);
                list.HouseholdId = op.HouseholdId;
                // Re-stamp the items so members of the new household receive them on their next pull.
                foreach (var item in await items.ToListAsync(ct))
                    ctx.Seq.Touch(item);
            }
        }

        ctx.Seq.Touch(list);
        return true;
    }

    private async Task<bool> ApplyAsync(ShoppingItemOp op, ApplyContext ctx, CancellationToken ct)
    {
        var item = await db.ShoppingListItems.FindAsync([op.Id], ct);
        if (item is null)
        {
            if (op.Delete)
                return true;
            if (!Has(op.Fields, "listId") || !Has(op.Fields, "name"))
                return false;
            item = new ShoppingListItem { Id = op.Id, CreatedAt = DateTime.UtcNow, CreatedByUserId = ctx.UserId };
            db.ShoppingListItems.Add(item);
        }
        else
        {
            var currentList = await db.ShoppingLists.FindAsync([item.ListId], ct);
            if (currentList is null || !Access.CanAccess(currentList, ctx.UserId, ctx.Households))
                return false;
            if (item.IsDeleted)
                return true;
        }

        var wasBought = item.IsBought;
        if (op.Delete)
            item.IsDeleted = true;
        else
        {
            if (Has(op.Fields, "listId"))
            {
                var target = op.ListId is { } listId ? await db.ShoppingLists.FindAsync([listId], ct) : null;
                if (target is null || target.IsDeleted || !Access.CanAccess(target, ctx.UserId, ctx.Households))
                    return Reject(item);
                item.ListId = target.Id;
            }
            if (Has(op.Fields, "name"))
            {
                if (CleanName(op.Name, MaxNameLength) is not { } name)
                    return Reject(item);
                item.Name = name;
            }
            if (Has(op.Fields, "barcode"))
                item.Barcode = CleanOptional(op.Barcode, 64);
            if (Has(op.Fields, "note"))
                item.Note = CleanOptional(op.Note, MaxNoteLength);
            if (Has(op.Fields, "category"))
                item.Category = op.Category is { } c && ProductCategories.All.Contains(c) ? c : null;
            if (Has(op.Fields, "isBought"))
                item.IsBought = op.IsBought ?? false;
            if (Has(op.Fields, "storeId"))
            {
                if (!await StoreExistsAsync(op.StoreId, ct))
                    return Reject(item);
                item.StoreId = op.StoreId;
            }
            item.Quantity = Math.Max(0, item.Quantity + (op.QuantityDelta ?? 0));
        }

        ctx.Seq.Touch(item);
        await RecordBoughtAsync(item, wasBought, ctx, ct);
        return true;
    }

    // Ticking off records a purchase; unticking (a slip of the finger) takes it back.
    private async Task RecordBoughtAsync(ShoppingListItem item, bool wasBought, ApplyContext ctx, CancellationToken ct)
    {
        if (!wasBought && item.IsBought && !item.IsDeleted)
        {
            var list = await db.ShoppingLists.FindAsync([item.ListId], ct);
            db.HistoryEvents.Add(new HistoryEvent
            {
                Id = Guid.NewGuid(), HouseholdId = list?.HouseholdId, UserId = ctx.UserId, ItemId = item.Id,
                Kind = HistoryEvent.Bought, Name = item.Name, Barcode = item.Barcode, Quantity = item.Quantity,
                At = DateTime.UtcNow
            });
        }
        else if (wasBought && !item.IsBought && !item.IsDeleted)
        {
            var last = await db.HistoryEvents
                .Where(e => e.ItemId == item.Id && e.Kind == HistoryEvent.Bought)
                .OrderByDescending(e => e.At).FirstOrDefaultAsync(ct);
            if (last is not null)
                db.HistoryEvents.Remove(last);
        }
    }

    private async Task<bool> ApplyAsync(PantryItemOp op, ApplyContext ctx, CancellationToken ct)
    {
        var item = await db.PantryItems.FindAsync([op.Id], ct);
        if (item is null)
        {
            if (op.Delete)
                return true;
            if (!Has(op.Fields, "householdId") || !Has(op.Fields, "name"))
                return false;
            item = new PantryItem { Id = op.Id };
            db.PantryItems.Add(item);
        }
        else
        {
            if (!ctx.Households.Contains(item.HouseholdId))
                return false;
            if (item.IsDeleted)
                return true;
        }

        var oldQuantity = item.Quantity;
        var (oldHousehold, oldGroup) = (item.HouseholdId, item.GroupName);
        var newGroup = Has(op.Fields, "groupName") ? CleanOptional(op.GroupName, MaxNameLength) : oldGroup;
        var wasBelowTarget = IsBelowTarget(await AlternativesAsync(item, oldHousehold, oldGroup, ct));
        var groupWasBelowTarget = newGroup is not null && newGroup != oldGroup
            && IsBelowTarget(await AlternativesAsync(null, item.HouseholdId, newGroup, ct));
        var oldImageUrl = item.ImageUrl;
        if (op.Delete)
            item.IsDeleted = true;
        else
        {
            if (Has(op.Fields, "targetQuantity"))
                item.TargetQuantity = op.TargetQuantity is >= 0 ? op.TargetQuantity : null;
            item.GroupName = newGroup;
            if (Has(op.Fields, "location"))
                item.Location = op.Location is "fridge" or "freezer" or "cupboard" ? op.Location : null;
            if (Has(op.Fields, "householdId"))
            {
                if (op.HouseholdId is not { } h || !ctx.Households.Contains(h))
                    return Reject(item);
                item.HouseholdId = h;
            }
            if (Has(op.Fields, "name"))
            {
                if (CleanName(op.Name, MaxNameLength) is not { } name)
                    return Reject(item);
                item.CustomName = name;
            }
            if (Has(op.Fields, "barcode"))
                item.Barcode = CleanOptional(op.Barcode, 64) ?? string.Empty;
            if (Has(op.Fields, "imageUrl"))
            {
                var imageUrl = CleanOptional(op.ImageUrl);
                if (!IsHttpUrl(imageUrl) && !await IsOwnPhotoAsync(imageUrl, item.HouseholdId, ct))
                    return Reject(item);
                item.ImageUrl = imageUrl;
            }
            if (Has(op.Fields, "storeId"))
            {
                if (!await StoreExistsAsync(op.StoreId, ct))
                    return Reject(item);
                item.StoreId = op.StoreId;
            }
            item.Quantity = Math.Max(0, item.Quantity + (op.QuantityDelta ?? 0));
        }

        ctx.Seq.Touch(item);
        if (!item.IsDeleted && item.Quantity < oldQuantity)
            db.HistoryEvents.Add(new HistoryEvent
            {
                Id = Guid.NewGuid(), HouseholdId = item.HouseholdId, UserId = ctx.UserId, ItemId = item.Id,
                Kind = HistoryEvent.Used, Name = item.CustomName ?? string.Empty, Barcode = string.IsNullOrEmpty(item.Barcode) ? null : item.Barcode,
                Quantity = oldQuantity - item.Quantity, At = DateTime.UtcNow
            });
        var moved = (item.HouseholdId, item.GroupName) != (oldHousehold, oldGroup);
        if (moved && oldGroup is not null && await AlternativesAsync(null, oldHousehold, oldGroup, ct) is { Count: > 0 } left)
            await RestockAsync(left, item, wasBelowTarget, regrouped: true, ctx, ct);
        var counted = await AlternativesAsync(item, item.HouseholdId, item.GroupName, ct);
        // A group just founded takes over from its first item.
        var wasBelow = !moved || (oldGroup is null && counted.Count == 1) ? wasBelowTarget : groupWasBelowTarget;
        await RestockAsync(counted, item, wasBelow, moved || (op.Delete && oldGroup is not null), ctx, ct);
        await DeletePhotoIfUnusedAsync(item, oldImageUrl, ct); // only now: a rejected op keeps the old photo
        return true;
    }

    // The items whose stock counts together: a group's, or [single] alone if there is no group.
    private async Task<List<PantryItem>> AlternativesAsync(PantryItem? single, Guid householdId, string? group, CancellationToken ct)
    {
        if (group is null)
            return single is null || single.IsDeleted ? [] : [single];
        // Also look at changes made earlier in this request, which are not in the database yet.
        return (await db.PantryItems.Where(p => p.HouseholdId == householdId && p.GroupName == group).ToListAsync(ct))
            .Concat(db.PantryItems.Local)
            .Where(p => p.HouseholdId == householdId && p.GroupName == group && !p.IsDeleted)
            .DistinctBy(p => p.Id)
            .OrderBy(p => p.CustomName)
            .ToList();
    }

    private static int? Shortfall(List<PantryItem> items) => items.Max(p => p.TargetQuantity) - items.Sum(p => p.Quantity);

    private static bool IsBelowTarget(List<PantryItem> items) => Shortfall(items) > 0;

    // Keeps the automatic shopping item of a pantry item (or of a group of alternatives) in line with its target quantity:
    // created when stock falls below target, follows the shortfall while open, removed once stock is back.
    // Deleting it by hand wins: it only comes back after stock was full and falls below target again.
    private async Task RestockAsync(
        List<PantryItem> items, PantryItem changed, bool wasBelowTarget, bool regrouped, ApplyContext ctx, CancellationToken ct)
    {
        // Also look at items added earlier in this request, which are not in the database yet.
        var ids = items.Select(p => p.Id).Append(changed.Id).ToHashSet();
        bool IsOpen(ShoppingListItem i) => i.RestockForPantryItemId is { } id && ids.Contains(id) && !i.IsDeleted && !i.IsBought;
        var linked = await db.ShoppingListItems.Where(i => i.RestockForPantryItemId != null && ids.Contains(i.RestockForPantryItemId.Value)).ToListAsync(ct);
        var allOpen = linked.Concat(db.ShoppingListItems.Local).Where(IsOpen).DistinctBy(i => i.Id).ToList();
        var isBelow = IsBelowTarget(items);
        var open = isBelow ? allOpen.FirstOrDefault() : null;
        // Items that were on the list one by one before they became a group are there once now.
        foreach (var obsolete in allOpen.Where(i => i != open))
        {
            obsolete.IsDeleted = true;
            ctx.Seq.Touch(obsolete);
        }
        if (!isBelow)
            return;

        var shortfall = Shortfall(items)!.Value;
        // Of several, the one used last: most likely the one bought again.
        var pantry = items.Contains(changed) ? changed : items[0];
        if (open is not null)
        {
            if (regrouped)
                await DescribeAsync(open, items, pantry, ct);
            if (regrouped || open.Quantity != shortfall)
            {
                open.Quantity = shortfall;
                ctx.Seq.Touch(open);
            }
            return;
        }
        if (wasBelowTarget)
            return;

        var household = await db.Households.FindAsync([pantry.HouseholdId], ct);
        // Lists created earlier in this request are only in the change tracker so far.
        var shared = (await db.ShoppingLists.Where(l => l.HouseholdId == pantry.HouseholdId).ToListAsync(ct))
            .Concat(db.ShoppingLists.Local.Where(l => l.HouseholdId == pantry.HouseholdId))
            .Where(l => !l.IsDeleted)
            .DistinctBy(l => l.Id)
            .ToList();
        var list = shared.FirstOrDefault(l => l.Id == household!.RestockListId) ?? shared.OrderBy(l => l.Name).FirstOrDefault();
        if (list is null)
            return;

        var item = new ShoppingListItem { Id = Guid.NewGuid(), ListId = list.Id, Quantity = shortfall, CreatedAt = DateTime.UtcNow };
        await DescribeAsync(item, items, pantry, ct);
        db.ShoppingListItems.Add(item);
        ctx.Seq.Touch(item);
    }

    // What to buy: the product, or for a group its name and what to choose from.
    private async Task DescribeAsync(ShoppingListItem item, List<PantryItem> items, PantryItem pantry, CancellationToken ct)
    {
        var barcodes = items.Select(p => p.Barcode).Where(b => b != "").ToList();
        item.RestockForPantryItemId = pantry.Id;
        item.Category = (await db.Products.AsNoTracking()
            .Where(pr => barcodes.Contains(pr.Barcode) && pr.Category != null).OrderBy(pr => pr.Barcode).FirstOrDefaultAsync(ct))?.Category;
        item.StoreId = items.All(p => p.StoreId == pantry.StoreId) ? pantry.StoreId : null;
        if (items.Count == 1)
        {
            item.Name = pantry.CustomName ?? pantry.Barcode;
            item.Barcode = string.IsNullOrEmpty(pantry.Barcode) ? null : pantry.Barcode;
            item.Note = null;
            return;
        }
        item.Name = pantry.GroupName!;
        item.Barcode = null;
        var choices = new List<string>();
        foreach (var p in items)
            choices.Add(p.StoreId is { } id && await db.Stores.FindAsync([id], ct) is { } store ? $"{p.CustomName} ({store.Name})" : p.CustomName ?? p.Barcode);
        item.Note = CleanOptional(string.Join(", ", choices), MaxNoteLength);
    }

    // Undo a half-applied op: detach a new entity, reload an existing one.
    private bool Reject(object entity)
    {
        var entry = db.Entry(entity);
        if (entry.State == EntityState.Added)
            entry.State = EntityState.Detached;
        else
            entry.Reload();
        return false;
    }

    private async Task AddCheckoffEventsAsync(ICollection<CheckoffEventDto> events, ApplyContext ctx, DateTime now, CancellationToken ct)
    {
        foreach (var e in events)
        {
            var key = CleanName(e.ItemKey, MaxNameLength)?.ToLowerInvariant();
            if (key is null || e.Position < 0
                || await db.CheckoffEvents.FindAsync([e.Id], ct) is not null
                || await db.StoreLocations.FindAsync([e.StoreLocationId], ct) is null)
                continue;

            db.CheckoffEvents.Add(new CheckoffEvent
            {
                Id = e.Id,
                StoreLocationId = e.StoreLocationId,
                ItemKey = key,
                TripId = e.TripId,
                Position = e.Position,
                CreatedAt = now,
                Seq = ctx.Seq.Next()
            });
        }
    }

    private async Task<SyncResponse> PullAsync(Guid userId, long cursor, List<Guid> rejected, CancellationToken ct)
    {
        // One read transaction = one consistent snapshot, so the returned cursor matches the rows.
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        var lastSeq = await db.SyncState.Where(s => s.Id == 1).Select(s => s.LastSeq).SingleAsync(ct);
        var full = cursor == 0;

        var households = await db.HouseholdDtosAsync(userId, ct);
        var householdIds = households.Select(h => h.Id).ToList();
        // Households joined after the cursor: their older rows were never sent to this user.
        var joined = await db.HouseholdMembers
            .Where(m => m.UserId == userId && m.Seq > cursor)
            .Select(m => m.HouseholdId)
            .ToListAsync(ct);

        var accessibleLists = db.AccessibleLists(userId, householdIds).AsNoTracking();
        var listIds = await accessibleLists.Where(l => !l.IsDeleted).Select(l => l.Id).ToListAsync(ct);
        var joinedListIds = await accessibleLists
            .Where(l => l.HouseholdId != null && joined.Contains(l.HouseholdId.Value))
            .Select(l => l.Id)
            .ToListAsync(ct);

        var chains = await db.Stores.AsNoTracking()
            .Where(s => s.Seq > cursor && !(full && s.IsDeleted)).ToListAsync(ct);
        var locations = await db.StoreLocations.AsNoTracking()
            .Where(l => l.Seq > cursor && !(full && l.IsDeleted)).ToListAsync(ct);
        var lists = await accessibleLists
            .Where(l => (l.Seq > cursor && !(full && l.IsDeleted)) || (joinedListIds.Contains(l.Id) && !l.IsDeleted))
            .ToListAsync(ct);
        var items = await db.ShoppingListItems.AsNoTracking()
            .Where(i => listIds.Contains(i.ListId))
            .Where(i => (i.Seq > cursor && !(full && i.IsDeleted)) || (joinedListIds.Contains(i.ListId) && !i.IsDeleted))
            .ToListAsync(ct);
        var pantry = await db.PantryItems.AsNoTracking()
            .Where(p => householdIds.Contains(p.HouseholdId))
            .Where(p => (p.Seq > cursor && !(full && p.IsDeleted)) || (joined.Contains(p.HouseholdId) && !p.IsDeleted))
            .ToListAsync(ct);
        // shortcut: check-off events are never pruned; cap per store location if they ever get large.
        var checkoffs = await db.CheckoffEvents.AsNoTracking().Where(e => e.Seq > cursor).ToListAsync(ct);

        var missingImages = pantry
            .Where(p => p.ImageUrl is null && !string.IsNullOrEmpty(p.Barcode))
            .Select(p => p.Barcode)
            .Concat(items.Where(i => !string.IsNullOrEmpty(i.Barcode)).Select(i => i.Barcode!))
            .Distinct().ToList();
        var productImages = await db.Products.AsNoTracking()
            .Where(p => missingImages.Contains(p.Barcode) && p.ImageUrl != null)
            .ToDictionaryAsync(p => p.Barcode, p => p.ImageUrl, ct);

        return new SyncResponse
        {
            Cursor = lastSeq,
            Households = households,
            ShoppingListIds = listIds,
            RejectedOpIds = rejected,
            StoreChains = chains.Select(s => new StoreChainDto
            {
                Id = s.Id, Name = s.Name, BrandColor = s.BrandColor, LogoUrl = s.LogoUrl, IsDeleted = s.IsDeleted
            }).ToList(),
            StoreLocations = locations.Select(l => new StoreLocationDto
            {
                Id = l.Id, StoreId = l.StoreId, Name = l.Name, Latitude = l.Latitude, Longitude = l.Longitude,
                RadiusMeters = l.RadiusMeters, IsDeleted = l.IsDeleted
            }).ToList(),
            ShoppingLists = lists.Select(l => new ShoppingListDto
            {
                Id = l.Id, Name = l.Name, OwnerUserId = l.OwnerUserId, HouseholdId = l.HouseholdId, IsDeleted = l.IsDeleted
            }).ToList(),
            ShoppingItems = items.Select(i => new ShoppingItemDto
            {
                Id = i.Id, ListId = i.ListId, Name = i.Name, Barcode = i.Barcode, Quantity = i.Quantity,
                IsBought = i.IsBought, StoreId = i.StoreId, IsDeleted = i.IsDeleted, UpdatedAt = Utc(i.UpdatedAt),
                CreatedAt = Utc(i.CreatedAt), ImageUrl = i.Barcode is { } b ? productImages.GetValueOrDefault(b) : null,
                RestockForPantryItemId = i.RestockForPantryItemId, Note = i.Note, Category = i.Category,
                CreatedByUserId = i.CreatedByUserId
            }).ToList(),
            PantryItems = pantry.Select(p => new PantryItemDto
            {
                Id = p.Id, HouseholdId = p.HouseholdId, Name = p.CustomName ?? p.Barcode,
                Barcode = string.IsNullOrEmpty(p.Barcode) ? null : p.Barcode,
                ImageUrl = p.ImageUrl ?? productImages.GetValueOrDefault(p.Barcode),
                Quantity = p.Quantity, TargetQuantity = p.TargetQuantity, Location = p.Location, GroupName = p.GroupName, StoreId = p.StoreId,
                IsDeleted = p.IsDeleted, UpdatedAt = Utc(p.UpdatedAt)
            }).ToList(),
            CheckoffEvents = checkoffs.Select(e => new CheckoffEventDto
            {
                Id = e.Id, StoreLocationId = e.StoreLocationId, ItemKey = e.ItemKey, TripId = e.TripId, Position = e.Position
            }).ToList()
        };
    }

    private static DateTimeOffset Utc(DateTime value) => new(DateTime.SpecifyKind(value, DateTimeKind.Utc));

    private static List<Guid> OpIds(SyncRequest r) =>
        (r.StoreChainOps ?? []).Select(o => o.OpId)
            .Concat((r.StoreLocationOps ?? []).Select(o => o.OpId))
            .Concat((r.ShoppingListOps ?? []).Select(o => o.OpId))
            .Concat((r.ShoppingItemOps ?? []).Select(o => o.OpId))
            .Concat((r.PantryItemOps ?? []).Select(o => o.OpId))
            .ToList();
}
