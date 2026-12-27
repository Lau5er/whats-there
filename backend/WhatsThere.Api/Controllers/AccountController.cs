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
public class AccountController(AppDbContext db) : AccountControllerBase
{
    public override async Task<ActionResult<MeResponse>> GetMe()
    {
        var ct = HttpContext.RequestAborted;
        var user = User.GetUserId() is { } id ? await db.Users.FindAsync([id], ct) : null;
        if (user is null)
            return Unauthorized();

        return Ok(new MeResponse
        {
            Id = user.Id,
            Username = user.Username,
            IsAdmin = user.IsAdmin,
            Households = await db.HouseholdDtosAsync(user.Id, ct)
        });
    }

    public override async Task<ActionResult<ICollection<HistoryEventDto>>> GetHistory(int? days = 90)
    {
        var ct = HttpContext.RequestAborted;
        if (User.GetUserId() is not { } userId)
            return Unauthorized();
        var since = DateTime.UtcNow.AddDays(-Math.Clamp(days ?? 90, 1, SyncService.HistoryDays));
        var households = await db.HouseholdIdsAsync(userId, ct);

        var events = await db.HistoryEvents
            .Where(e => e.At >= since)
            .Where(e => e.HouseholdId == null ? e.UserId == userId : households.Contains(e.HouseholdId.Value))
            .OrderByDescending(e => e.At)
            .Take(5000) // shortcut: no paging, a family stays far below this in a year
            .ToListAsync(ct);
        var userIds = events.Select(e => e.UserId).Distinct().ToList();
        var names = await db.Users.Where(u => userIds.Contains(u.Id)).ToDictionaryAsync(u => u.Id, u => u.Username, ct);

        return Ok(events.Select(e => new HistoryEventDto
        {
            Id = e.Id,
            Kind = e.Kind == HistoryEvent.Used ? HistoryEventDtoKind.Used : HistoryEventDtoKind.Bought,
            Name = e.Name,
            Barcode = e.Barcode,
            Quantity = e.Quantity,
            At = new DateTimeOffset(DateTime.SpecifyKind(e.At, DateTimeKind.Utc)),
            UserId = e.UserId,
            Username = names.GetValueOrDefault(e.UserId),
            HouseholdId = e.HouseholdId
        }).ToList());
    }

    // Limited like the login, per IP and per user: a stolen access token must not allow guessing the current password.
    [EnableRateLimiting("auth")]
    public override async Task<IActionResult> ChangePassword(ChangePasswordRequest body)
    {
        var ct = HttpContext.RequestAborted;
        var user = User.GetUserId() is { } id ? await db.Users.FindAsync([id], ct) : null;
        if (user is null)
            return Unauthorized();

        var now = DateTime.UtcNow;
        var (lockedUntil, attempt) = await FailedLogins.BeginAttemptAsync(db, FailedLogins.Key(user.Username),
            HttpContext.Connection.RemoteIpAddress?.ToString(), knownUser: true, now, ct, FailedLogins.PasswordChange);
        if (lockedUntil is { } until)
        {
            Response.SetRetryAfter(until - now);
            return StatusCode(StatusCodes.Status429TooManyRequests);
        }
        if (!BCrypt.Net.BCrypt.Verify(body.CurrentPassword, user.PasswordHash))
            return BadRequest(ApiErrors.Of("current_password_wrong", "Current password is wrong"));

        await FailedLogins.SucceededAsync(db, attempt);
        await Users.SetPasswordAsync(db, user, body.NewPassword, ct);
        return NoContent();
    }

    public override async Task<IActionResult> SignOutEverywhere()
    {
        if (User.GetUserId() is not { } id)
            return Unauthorized();
        var (ct, now) = (HttpContext.RequestAborted, DateTime.UtcNow);
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        await SyncSequence.LockAsync(db, now, ct);
        await Users.SignOutEverywhereAsync(db, id, now, ct);
        await tx.CommitAsync(ct);
        return NoContent();
    }
}
