using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.RateLimiting;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Options;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Options;
using WhatsThere.Api.Services;
using WhatsThere.Api.Services.Sync;
using WhatsThere.Generated;

namespace WhatsThere.Api.Controllers;

[ApiController]
public class AuthController(AppDbContext db, TokenService tokens, IOptions<JwtOptions> options) : AuthControllerBase
{
    private readonly JwtOptions _jwt = options.Value;

    [EnableRateLimiting("auth")]
    public override async Task<ActionResult<TokenResponse>> Login(LoginRequest body)
    {
        var user = await db.Users.SingleOrDefaultAsync(u => u.Username == body.Username);
        if (user is null || !BCrypt.Net.BCrypt.Verify(body.Password, user.PasswordHash))
            return Unauthorized();

        return Ok(await IssueTokensAsync(user));
    }

    [EnableRateLimiting("auth")]
    public override async Task<ActionResult<TokenResponse>> Register(RegisterRequest body)
    {
        var ct = HttpContext.RequestAborted;
        if (Users.Validate(body.Username, body.Password) is { } error)
            return BadRequest(new ErrorResponse { Title = error, Status = 400 });
        if (await Users.ExistsAsync(db, body.Username, ct))
            return Conflict(new ErrorResponse { Title = "Username already exists", Status = 409 });

        await using var tx = await db.Database.BeginTransactionAsync(ct);
        // Take the write lock before counting users, so two first-run registrations can't both become admin.
        var seq = await SyncSequence.LockAsync(db, DateTime.UtcNow, ct);
        var isFirstUser = !await db.Users.AnyAsync(ct);
        var user = Users.Add(db, body.Username, body.Password, isAdmin: isFirstUser);
        if (isFirstUser)
        {
            // First run: no invite needed; the new admin gets a household and, if asked, a first shared list.
            var household = new Household
            {
                Id = Guid.NewGuid(),
                Name = string.IsNullOrWhiteSpace(body.HouseholdName) ? body.Username : body.HouseholdName.Trim(),
                CreatedAt = user.CreatedAt
            };
            db.Households.Add(household);
            await Invites.AddMemberAsync(db, household.Id, user.Id, user.CreatedAt, ct);
            if (!string.IsNullOrWhiteSpace(body.ListName))
            {
                var list = new ShoppingList { Id = Guid.NewGuid(), Name = body.ListName.Trim(), OwnerUserId = user.Id, HouseholdId = household.Id };
                db.ShoppingLists.Add(list);
                seq.Touch(list);
            }
        }
        else if (string.IsNullOrWhiteSpace(body.InviteCode) || await Invites.RedeemAsync(db, body.InviteCode, user.Id, ct) is null)
            return BadRequest(new ErrorResponse { Title = "Invalid, used or expired invite code", Status = 400 });
        await db.SaveChangesAsync(ct);
        await tx.CommitAsync(ct);

        return Ok(await IssueTokensAsync(user));
    }

    public override async Task<ActionResult<TokenResponse>> RefreshToken(RefreshRequest body)
    {
        var hash = tokens.HashToken(body.RefreshToken);
        var stored = await db.RefreshTokens
            .Include(r => r.User)
            .SingleOrDefaultAsync(r => r.TokenHash == hash && !r.IsRevoked && r.ExpiresAt > DateTime.UtcNow);

        if (stored is null)
            return Unauthorized();

        stored.IsRevoked = true;
        return Ok(await IssueTokensAsync(stored.User));
    }

    public override async Task<IActionResult> Logout(LogoutRequest body)
    {
        var hash = tokens.HashToken(body.RefreshToken);
        var stored = await db.RefreshTokens.SingleOrDefaultAsync(r => r.TokenHash == hash);

        if (stored is null) 
            return NoContent();

        stored.IsRevoked = true;
        await db.SaveChangesAsync();

        return NoContent();
    }

    private async Task<TokenResponse> IssueTokensAsync(User user)
    {
        var (accessToken, expiresAt) = tokens.GenerateAccessToken(user);
        var refreshToken = tokens.GenerateRefreshToken();

        db.RefreshTokens.Add(new RefreshToken
        {
            Id = Guid.NewGuid(),
            UserId = user.Id,
            TokenHash = tokens.HashToken(refreshToken),
            ExpiresAt = DateTime.UtcNow.AddDays(_jwt.RefreshTokenDays),
            IsRevoked = false,
            CreatedAt = DateTime.UtcNow
        });
        await db.SaveChangesAsync();

        return new TokenResponse
        {
            AccessToken = accessToken,
            RefreshToken = refreshToken,
            AccessTokenExpiresAt = expiresAt
        };
    }
}