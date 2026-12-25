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
public class AuthController(AppDbContext db, TokenService tokens, IOptions<JwtOptions> options, ILogger<AuthController> logger)
    : AuthControllerBase
{
    private readonly JwtOptions _jwt = options.Value;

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
            return BadRequest(error);
        if (await Users.ExistsAsync(db, body.Username, ct))
            return Conflict(ApiErrors.UsernameTaken);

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
            return BadRequest(ApiErrors.InviteInvalid);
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

        if (!stored.IsRevoked)
            return Ok(await RotateAsync(stored, now));

        var successor = stored.ReplacedById is { } id ? await db.RefreshTokens.FindAsync([id], HttpContext.RequestAborted) : null;
        // The answer to the last refresh never arrived (tab frozen in the background, phone asleep, connection
        // lost), or a second tab refreshed at the same moment: the new token was never used. Exchange that one.
        if (successor is { IsRevoked: false } && successor.ExpiresAt > now)
            return Ok(await RotateAsync(successor, now));
        // The new token was used and exchanged as well, yet the old one comes back: two parties hold this
        // session, so someone copied it. End every session of the user.
        if (successor?.ReplacedById is not null)
        {
            logger.LogWarning("Refresh token of user {UserId} reused after rotation: signing out everywhere", stored.UserId);
            await Users.SignOutEverywhereAsync(db, stored.UserId, now, HttpContext.RequestAborted);
        }
        return Unauthorized();
    }

    private async Task<TokenResponse> RotateAsync(RefreshToken token, DateTime now)
    {
        var user = token.User ?? await db.Users.SingleAsync(u => u.Id == token.UserId, HttpContext.RequestAborted);
        var (response, replacement) = AddTokens(user);
        token.IsRevoked = true;
        token.RevokedAt = now;
        token.ReplacedById = replacement.Id;
        await db.SaveChangesAsync(HttpContext.RequestAborted);
        return response;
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
        var (response, _) = AddTokens(user);
        await db.SaveChangesAsync();
        return response;
    }

    // A new access token and refresh token; the refresh token is added to the context, not saved yet.
    private (TokenResponse Response, RefreshToken Stored) AddTokens(User user)
    {
        var (accessToken, expiresAt) = tokens.GenerateAccessToken(user);
        var refreshToken = tokens.GenerateRefreshToken();
        var stored = new RefreshToken
        {
            Id = Guid.NewGuid(),
            UserId = user.Id,
            TokenHash = tokens.HashToken(refreshToken),
            ExpiresAt = DateTime.UtcNow.AddDays(_jwt.RefreshTokenDays),
            IsRevoked = false,
            CreatedAt = DateTime.UtcNow
        };
        db.RefreshTokens.Add(stored);
        return (new TokenResponse { AccessToken = accessToken, RefreshToken = refreshToken, AccessTokenExpiresAt = expiresAt }, stored);
    }
}
