using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.RateLimiting;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Services;
using WhatsThere.Api.Services.Sync;
using WhatsThere.Generated;

namespace WhatsThere.Api.Controllers;

[Authorize]
[ApiController]
public class HouseholdsController(AppDbContext db) : HouseholdsControllerBase
{
    private CancellationToken Ct => HttpContext.RequestAborted;
    private Guid UserId => User.GetUserId() ?? throw new UnauthorizedAccessException();

    private Task<bool> IsMemberAsync(Guid householdId) =>
        db.HouseholdMembers.AnyAsync(m => m.HouseholdId == householdId && m.UserId == UserId, Ct);

    private async Task<HouseholdDto> DtoAsync(Guid householdId) =>
        (await db.HouseholdDtosAsync(UserId, Ct)).Single(h => h.Id == householdId);

    public override async Task<ActionResult<HouseholdDto>> CreateHousehold(HouseholdNameRequest body)
    {
        var household = new Household { Id = Guid.NewGuid(), Name = body.Name.Trim(), CreatedAt = DateTime.UtcNow };
        await using var tx = await db.Database.BeginTransactionAsync(Ct);
        db.Households.Add(household);
        await Invites.AddMemberAsync(db, household.Id, UserId, household.CreatedAt, Ct);
        await db.SaveChangesAsync(Ct);
        await tx.CommitAsync(Ct);
        return Ok(await DtoAsync(household.Id));
    }

    [EnableRateLimiting("auth")]
    public override async Task<ActionResult<HouseholdDto>> JoinHousehold(JoinHouseholdRequest body)
    {
        await using var tx = await db.Database.BeginTransactionAsync(Ct);
        if (await Invites.RedeemAsync(db, body.Code, UserId, Ct) is not { } householdId)
            return BadRequest(ApiErrors.InviteInvalid);
        await db.SaveChangesAsync(Ct);
        await tx.CommitAsync(Ct);
        return Ok(await DtoAsync(householdId));
    }

    public override async Task<ActionResult<HouseholdDto>> RenameHousehold(Guid householdId, HouseholdNameRequest body)
    {
        var household = await db.Households.FindAsync([householdId], Ct);
        if (household is null || !await IsMemberAsync(householdId))
            return NotFound();
        household.Name = body.Name.Trim();
        await db.SaveChangesAsync(Ct);
        return Ok(await DtoAsync(householdId));
    }

    public override async Task<ActionResult<HouseholdDto>> SetRestockList(Guid householdId, RestockListRequest body)
    {
        var household = await db.Households.FindAsync([householdId], Ct);
        if (household is null || !await IsMemberAsync(householdId))
            return NotFound();
        if (body.ListId is { } listId
            && !await db.ShoppingLists.AnyAsync(l => l.Id == listId && l.HouseholdId == householdId && !l.IsDeleted, Ct))
            return BadRequest(ApiErrors.Of("list_not_shared", "The list is not shared with this household"));
        household.RestockListId = body.ListId;
        await db.SaveChangesAsync(Ct);
        return Ok(await DtoAsync(householdId));
    }

    public override async Task<ActionResult<InviteResponse>> CreateInvite(Guid householdId, CreateInviteRequest? body)
    {
        if (!await db.Households.AnyAsync(h => h.Id == householdId, Ct)
            || !(await IsMemberAsync(householdId) || await db.IsAdminAsync(UserId, Ct)))
            return NotFound();

        var code = Invites.NewCode();
        var now = DateTime.UtcNow;
        var invite = new Invite
        {
            Id = Guid.NewGuid(),
            CodeHash = Invites.Hash(code),
            HouseholdId = householdId,
            CreatedByUserId = UserId,
            CreatedAt = now,
            ExpiresAt = now.AddHours(Math.Clamp(body?.ExpiresInHours ?? 72, 1, 720))
        };
        db.Invites.Add(invite);
        await db.SaveChangesAsync(Ct);
        return Ok(new InviteResponse { Code = code, HouseholdId = householdId, ExpiresAt = invite.ExpiresAt });
    }

    public override async Task<IActionResult> RemoveMember(Guid householdId, Guid userId)
    {
        if (userId != UserId && !await db.IsAdminAsync(UserId, Ct))
            return NotFound();
        var member = await db.HouseholdMembers.FindAsync([householdId, userId], Ct);
        if (member is null)
            return NotFound();

        await using var tx = await db.Database.BeginTransactionAsync(Ct);
        var seq = await SyncSequence.LockAsync(db, DateTime.UtcNow, Ct);
        // Last one out deletes the household; members, pantry, shared lists and invites cascade.
        if (!await db.HouseholdMembers.AnyAsync(m => m.HouseholdId == householdId && m.UserId != userId, Ct))
            await db.Households.Where(h => h.Id == householdId).ExecuteDeleteAsync(Ct);
        else
        {
            db.HouseholdMembers.Remove(member);
            // Shared lists stay with the household, as when a user is deleted: an owner keeps access to a list.
            foreach (var list in await db.ShoppingLists.Where(l => l.HouseholdId == householdId && l.OwnerUserId == userId).ToListAsync(Ct))
            {
                list.OwnerUserId = null;
                seq.Touch(list);
            }
            await db.SaveChangesAsync(Ct);
            // Or an old code of theirs would work again once they are back.
            await db.Invites.Where(i => i.HouseholdId == householdId && i.CreatedByUserId == userId && i.UsedAt == null).ExecuteDeleteAsync(Ct);
        }
        await tx.CommitAsync(Ct);
        return NoContent();
    }
}
