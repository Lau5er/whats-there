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
    // Checked for unknown usernames, so the response time does not tell which accounts exist.
    private static readonly string NobodysPasswordHash = BCrypt.Net.BCrypt.HashPassword(Guid.NewGuid().ToString());
    // Two tabs refreshing with the same token do so within this time of each other.
    private static readonly TimeSpan SameMoment = TimeSpan.FromMinutes(1);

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
        // Per username (or per known device), on top of the per-IP limit: guessing one password from many addresses.
        var (lockedUntil, attempt) = await FailedLogins.BeginAttemptAsync(
            db, key, ip, knownUser: user is not null, now, ct, knownDevice ? deviceHash : null);
        if (lockedUntil is { } until)
        {
            // Tells the app when to try again (it shows the time).
            Response.SetRetryAfter(until - now);
            return StatusCode(StatusCodes.Status429TooManyRequests);
        }

        var passwordRight = BCrypt.Net.BCrypt.Verify(body.Password, user?.PasswordHash ?? NobodysPasswordHash);
        if (user is null || !passwordRight)
            return Unauthorized();
        await FailedLogins.SucceededAsync(db, attempt);

        await using var tx = await db.Database.BeginTransactionAsync(ct);
        await SyncSequence.LockAsync(db, now, ct);
        // The password was changed while this one was being checked: the old one no longer opens a session.
        if (!await db.Users.AnyAsync(u => u.Id == user.Id && u.PasswordHash == user.PasswordHash, ct))
            return Unauthorized();
        if (deviceHash is not null) await KnownDevices.RememberAsync(db, user.Id, deviceHash, now, ct);
        var response = await IssueTokensAsync(user);
        await tx.CommitAsync(ct);
        return Ok(response);
    }

    [EnableRateLimiting("auth")]
    public override async Task<ActionResult<TokenResponse>> Register(RegisterRequest body)
    {
        var ct = HttpContext.RequestAborted;
        if (Users.Validate(body.Username, body.Password) is { } error)
            return BadRequest(error);

        await using var tx = await db.Database.BeginTransactionAsync(ct);
        // Take the write lock before counting users, so two first-run registrations can't both become admin.
        var seq = await SyncSequence.LockAsync(db, DateTime.UtcNow, ct);
        // A panel always needs an invite: it must not become the admin of a fresh server.
        var isFirstUser = !body.IsPanel && !await db.Users.AnyAsync(ct);
        var user = Users.Add(db, body.Username, body.Password, isAdmin: isFirstUser, body.IsPanel);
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
        // Only after the invite: without one, nobody learns which usernames exist.
        else if (await Users.ExistsAsync(db, body.Username, ct))
            return Conflict(ApiErrors.UsernameTaken);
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
        var ct = HttpContext.RequestAborted;
        // Reading and replacing a token must not overlap with another refresh of it or a sign-out everywhere.
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        await SyncSequence.LockAsync(db, now, ct);
        var result = await ExchangeAsync(hash, now, ct);
        await tx.CommitAsync(ct);
        return result is null ? Unauthorized() : Ok(result);
    }

    private async Task<TokenResponse?> ExchangeAsync(string hash, DateTime now, CancellationToken ct)
    {
        var stored = await db.RefreshTokens
            .Include(r => r.User)
            .SingleOrDefaultAsync(r => r.TokenHash == hash, ct);

        // From before a sign-out everywhere: that session is over, and its tokens say nothing about newer ones.
        if (stored is null || stored.ExpiresAt <= now || stored.CreatedAt < stored.User.SignedOutEverywhereAt)
            return null;

        if (!stored.IsRevoked)
            return (await RotateAsync(stored, now)).Response;

        var successor = stored.ReplacedById is { } id ? await db.RefreshTokens.FindAsync([id], ct) : null;
        // This token was replaced below because it seemed never to have arrived, yet someone has it. Unless two
        // tabs refreshed at the same moment, two parties hold this session.
        var arrivedAfterAll = stored.ReplacedById is not null
            && stored.RevokedAt - stored.CreatedAt > SameMoment
            && await db.RefreshTokens.AnyAsync(r => r.Id != stored.Id && r.ReplacedById == stored.ReplacedById, ct);
        // The answer to the last refresh never arrived (tab frozen in the background, phone asleep, connection
        // lost), or a second tab refreshed at the same moment: the new token was never used. Exchange that one.
        if (!arrivedAfterAll && successor is { IsRevoked: false } && successor.ExpiresAt > now)
        {
            var (response, replacement) = await RotateAsync(successor, now);
            stored.ReplacedById = replacement.Id; // both point to the new one now: marks the successor as "never arrived"
            await db.SaveChangesAsync(ct);
            return response;
        }
        // The new token was used and exchanged as well, yet the old one comes back: two parties hold this
        // session, so someone copied it. End every session of the user.
        if (arrivedAfterAll || successor?.ReplacedById is not null)
        {
            logger.LogWarning("Refresh token of user {UserId} reused after rotation: signing out everywhere", stored.UserId);
            await Users.SignOutEverywhereAsync(db, stored.UserId, now, ct);
        }
        return null;
    }

    private async Task<(TokenResponse Response, RefreshToken Replacement)> RotateAsync(RefreshToken token, DateTime now)
    {
        var user = token.User ?? await db.Users.SingleAsync(u => u.Id == token.UserId, HttpContext.RequestAborted);
        var (response, replacement) = AddTokens(user);
        token.IsRevoked = true;
        token.RevokedAt = now;
        token.ReplacedById = replacement.Id;
        await db.SaveChangesAsync(HttpContext.RequestAborted);
        return (response, replacement);
    }

    public override async Task<IActionResult> Logout(LogoutRequest body)
    {
        var hash = tokens.HashToken(body.RefreshToken);
        var now = DateTime.UtcNow;
        await using var tx = await db.Database.BeginTransactionAsync();
        await SyncSequence.LockAsync(db, now, CancellationToken.None);
        var stored = await db.RefreshTokens.SingleOrDefaultAsync(r => r.TokenHash == hash);
        // Its successors too: the answer to the last refresh may never have reached the client.
        while (stored is not null)
        {
            stored.IsRevoked = true;
            stored.RevokedAt ??= now;
            stored = stored.ReplacedById is { } next ? await db.RefreshTokens.FindAsync(next) : null;
        }
        await db.SaveChangesAsync();
        await tx.CommitAsync();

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
