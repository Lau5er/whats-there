using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.Mvc.Filters;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Services;
using WhatsThere.Generated;

namespace WhatsThere.Api.Controllers;

[Authorize]
[ApiController]
public class AdminController(AppDbContext db, ILogger<AdminController> logger) : AdminControllerBase, IAsyncActionFilter
{
    private CancellationToken Ct => HttpContext.RequestAborted;

    // Checked against the database on every call, so revoking admin rights takes effect immediately.
    [NonAction]
    public async Task OnActionExecutionAsync(ActionExecutingContext context, ActionExecutionDelegate next)
    {
        if (User.GetUserId() is not { } id || !await db.IsAdminAsync(id, Ct))
        {
            context.Result = Forbid();
            return;
        }
        await next();
    }

    public override async Task<ActionResult<ICollection<FailedLoginDto>>> ListFailedLogins() =>
        Ok(await db.FailedLogins.AsNoTracking()
            .OrderByDescending(f => f.At)
            .Take(200)
            .Select(f => new FailedLoginDto
            {
                Username = f.Username,
                IpAddress = f.IpAddress,
                KnownUser = f.KnownUser,
                Blocked = f.Blocked,
                At = DateTime.SpecifyKind(f.At, DateTimeKind.Utc)
            })
            .ToListAsync(Ct));

    public override async Task<ActionResult<ICollection<AdminUserDto>>> ListUsers()
    {
        var users = await db.Users.AsNoTracking()
            .OrderBy(u => u.Username)
            .Select(u => new AdminUserDto
            {
                Id = u.Id,
                Username = u.Username,
                IsAdmin = u.IsAdmin,
                CreatedAt = DateTime.SpecifyKind(u.CreatedAt, DateTimeKind.Utc),
                HouseholdIds = u.Memberships.Select(m => m.HouseholdId).ToList()
            })
            .ToListAsync(Ct);
        var locked = await FailedLogins.LockedUntilAsync(db, DateTime.UtcNow, Ct);
        foreach (var user in users)
            if (locked.TryGetValue(FailedLogins.Key(user.Username), out var until))
                user.LockedUntil = DateTime.SpecifyKind(until, DateTimeKind.Utc);
        return Ok(users);
    }

    public override async Task<ActionResult<AdminUserDto>> CreateUser(CreateUserRequest body)
    {
        if (Users.Validate(body.Username, body.Password) is { } error)
            return BadRequest(new ErrorResponse { Title = error, Status = 400 });
        if (await Users.ExistsAsync(db, body.Username, Ct))
            return Conflict(new ErrorResponse { Title = "Username already exists", Status = 409 });
        if (body.HouseholdId is { } h && !await db.Households.AnyAsync(x => x.Id == h, Ct))
            return BadRequest(new ErrorResponse { Title = "Unknown household", Status = 400 });

        await using var tx = await db.Database.BeginTransactionAsync(Ct);
        var user = Users.Add(db, body.Username, body.Password, body.IsAdmin);
        if (body.HouseholdId is { } householdId)
            await Invites.AddMemberAsync(db, householdId, user.Id, user.CreatedAt, Ct);
        await db.SaveChangesAsync(Ct);
        await tx.CommitAsync(Ct);

        return Ok(new AdminUserDto
        {
            Id = user.Id,
            Username = user.Username,
            IsAdmin = user.IsAdmin,
            CreatedAt = user.CreatedAt,
            HouseholdIds = body.HouseholdId is { } id ? [id] : []
        });
    }

    public override async Task<IActionResult> DeleteUser(Guid userId)
    {
        if (userId == User.GetUserId())
            return BadRequest(new ErrorResponse { Title = "You cannot delete yourself", Status = 400 });
        if (!await db.Users.AnyAsync(u => u.Id == userId, Ct))
            return NotFound();

        await using var tx = await db.Database.BeginTransactionAsync(Ct);
        // Private lists die with their owner; shared lists stay with the household (owner becomes null).
        await db.ShoppingLists.Where(l => l.OwnerUserId == userId && l.HouseholdId == null).ExecuteDeleteAsync(Ct);
        // Households where this user was the only member go too.
        await db.Households
            .Where(h => h.Members.Any(m => m.UserId == userId) && h.Members.All(m => m.UserId == userId))
            .ExecuteDeleteAsync(Ct);
        await db.Users.Where(u => u.Id == userId).ExecuteDeleteAsync(Ct);
        await tx.CommitAsync(Ct);
        return NoContent();
    }

    public override async Task<IActionResult> SetAdmin(Guid userId, SetAdminRequest body)
    {
        // The caller stays admin, so the server never ends up without one.
        if (userId == User.GetUserId())
            return BadRequest(new ErrorResponse { Title = "You cannot change your own role", Status = 400 });
        var user = await db.Users.FindAsync([userId], Ct);
        if (user is null)
            return NotFound();
        // Admin rights are checked against the database on every request, so this applies at once.
        user.IsAdmin = body.IsAdmin;
        await db.SaveChangesAsync(Ct);
        logger.LogWarning("Admin role of {User} set to {IsAdmin} by {By}", user.Username, body.IsAdmin, User.GetUserId());
        return NoContent();
    }

    public override async Task<IActionResult> UnlockUser(Guid userId)
    {
        var user = await db.Users.FindAsync([userId], Ct);
        if (user is null)
            return NotFound();
        await FailedLogins.UnlockAsync(db, FailedLogins.Key(user.Username), Ct);
        logger.LogWarning("Sign-in lock of {User} lifted by {By}", user.Username, User.GetUserId());
        return NoContent();
    }

    public override async Task<IActionResult> ResetPassword(Guid userId, ResetPasswordRequest body)
    {
        var user = await db.Users.FindAsync([userId], Ct);
        if (user is null)
            return NotFound();
        if (body.Password.Length is < 8 or > 128)
            return BadRequest(new ErrorResponse { Title = "Password must be 8-128 characters", Status = 400 });

        user.PasswordHash = BCrypt.Net.BCrypt.HashPassword(body.Password);
        await db.SaveChangesAsync(Ct);
        await Users.SignOutEverywhereAsync(db, userId, DateTime.UtcNow, Ct);
        return NoContent();
    }

    public override async Task<ActionResult<ICollection<AdminHouseholdDto>>> ListHouseholds() =>
        Ok((await db.HouseholdDtosAsync(null, Ct))
            .Select(h => new AdminHouseholdDto { Id = h.Id, Name = h.Name, Members = h.Members })
            .ToList());
}
