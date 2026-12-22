using System.IdentityModel.Tokens.Jwt;
using System.Security.Claims;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Generated;

namespace WhatsThere.Api.Services;

public static class Access
{
    public static Guid? GetUserId(this ClaimsPrincipal user) =>
        Guid.TryParse(user.FindFirstValue(JwtRegisteredClaimNames.Sub) ?? user.FindFirstValue(ClaimTypes.NameIdentifier), out var id)
            ? id
            : null;

    public static Task<List<Guid>> HouseholdIdsAsync(this AppDbContext db, Guid userId, CancellationToken ct) =>
        db.HouseholdMembers.Where(m => m.UserId == userId).Select(m => m.HouseholdId).ToListAsync(ct);

    public static IQueryable<ShoppingList> AccessibleLists(this AppDbContext db, Guid userId, List<Guid> householdIds) =>
        db.ShoppingLists.Where(l => l.OwnerUserId == userId || (l.HouseholdId != null && householdIds.Contains(l.HouseholdId.Value)));

    public static bool CanAccess(ShoppingList list, Guid userId, ICollection<Guid> householdIds) =>
        list.OwnerUserId == userId || (list.HouseholdId is { } h && householdIds.Contains(h));

    // Deleting and re-sharing a list is up to its owner; ownerless lists (owner deleted) to any member.
    public static bool CanManage(ShoppingList list, Guid userId, ICollection<Guid> householdIds) =>
        list.OwnerUserId == userId || (list.OwnerUserId is null && CanAccess(list, userId, householdIds));

    public static Task<bool> IsAdminAsync(this AppDbContext db, Guid userId, CancellationToken ct) =>
        db.Users.AnyAsync(u => u.Id == userId && u.IsAdmin, ct);

    public static async Task<List<HouseholdDto>> HouseholdDtosAsync(this AppDbContext db, Guid? memberId, CancellationToken ct)
    {
        var query = db.Households.AsNoTracking();
        if (memberId is { } id)
            query = query.Where(h => h.Members.Any(m => m.UserId == id));
        return await query
            .OrderBy(h => h.Name)
            .Select(h => new HouseholdDto
            {
                Id = h.Id,
                Name = h.Name,
                RestockListId = h.RestockListId,
                Members = h.Members
                    .OrderBy(m => m.User.Username)
                    .Select(m => new HouseholdMemberDto { UserId = m.UserId, Username = m.User.Username })
                    .ToList()
            })
            .ToListAsync(ct);
    }
}
