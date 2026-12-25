using System.Globalization;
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
    private static readonly TimeSpan ReuseGrace = TimeSpan.FromSeconds(60);

    [EnableRateLimiting("auth")]
    public override async Task<ActionResult<TokenResponse>> Login(LoginRequest body)
    {
        var ct = HttpContext.RequestAborted;
        var now = DateTime.UtcNow;
        var key = FailedLogins.Key(body.Username);
        var ip = HttpContext.Connection.RemoteIpAddress?.ToString();
        var user = await db.Users.SingleOrDefaultAsync(u => u.Username == body.Username, ct);
        // A device this user signed in on before is not locked out by someone else's wrong passwords.
        var deviceHash = DeviceKeyHash(body.DeviceKey);
        var knownDevice = user is not null && deviceHash is not null && await KnownDevices.IsKnownAsync(db, user.Id, deviceHash, ct);
        var countedAs = knownDevice ? deviceHash : null;
        // Per username (or per known device), on top of the per-IP limit: guessing one password from many addresses.
        var lockedUntil = knownDevice
            ? await FailedLogins.DeviceLockedUntilAsync(db, key, deviceHash!, now, ct)
            : await FailedLogins.LockedUntilAsync(db, key, now, ct);
        if (lockedUntil is { } until)
        {
            await FailedLogins.RecordAsync(db, key, ip, knownUser: user is not null, blocked: true, now, ct, countedAs);
            // Tells the app when to try again (it shows the time).
            Response.Headers.RetryAfter = ((int)Math.Ceiling((until - now).TotalSeconds)).ToString(CultureInfo.InvariantCulture);
            return StatusCode(StatusCodes.Status429TooManyRequests);
        }

        if (user is null || !BCrypt.Net.BCrypt.Verify(body.Password, user.PasswordHash))
        {
            await FailedLogins.RecordAsync(db, key, ip, knownUser: user is not null, blocked: false, now, ct, countedAs);
            return Unauthorized();
        }

        if (deviceHash is not null) await KnownDevices.RememberAsync(db, user.Id, deviceHash, now, ct);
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

        if (DeviceKeyHash(body.DeviceKey) is { } deviceHash) await KnownDevices.RememberAsync(db, user.Id, deviceHash, DateTime.UtcNow, ct);
        return Ok(await IssueTokensAsync(user));
    }

    private string? DeviceKeyHash(string? deviceKey) =>
        deviceKey is { Length: >= KnownDevices.MinKeyLength } ? tokens.HashToken(deviceKey) : null;

    public override async Task<ActionResult<TokenResponse>> RefreshToken(RefreshRequest body)
    {
        var hash = tokens.HashToken(body.RefreshToken);
        var now = DateTime.UtcNow;
        var stored = await db.RefreshTokens
            .Include(r => r.User)
            .SingleOrDefaultAsync(r => r.TokenHash == hash);

        if (stored is null || stored.ExpiresAt <= now)
            return Unauthorized();

        if (stored.IsRevoked)
        {
            // An old token used again means someone else holds a copy: end all sessions of that user.
            // Shortly after a refresh it is two tabs refreshing at the same time, not theft.
            if (stored.RevokedAt is not { } revokedAt || now - revokedAt > ReuseGrace)
                await Users.SignOutEverywhereAsync(db, stored.UserId, now, HttpContext.RequestAborted);
            return Unauthorized();
        }

        stored.IsRevoked = true;
        stored.RevokedAt = now;
        return Ok(await IssueTokensAsync(stored.User));
    }

    public override async Task<IActionResult> Logout(LogoutRequest body)
    {
        var hash = tokens.HashToken(body.RefreshToken);
        var stored = await db.RefreshTokens.SingleOrDefaultAsync(r => r.TokenHash == hash);

        if (stored is null) 
            return NoContent();

        stored.IsRevoked = true;
        stored.RevokedAt ??= DateTime.UtcNow;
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