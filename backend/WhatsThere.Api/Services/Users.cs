using System.Text.RegularExpressions;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Services.Sync;

namespace WhatsThere.Api.Services;

public static partial class Users
{
    // Letters of any language (Jürgen, Zoë), digits and _ . -; no spaces, since it is a login name.
    [GeneratedRegex(@"^[\p{L}\p{N}_.-]{3,32}$")]
    private static partial Regex UsernamePattern();

    // Returns what is wrong, or null when valid. The API checks the same rules via openapi.yaml.
    public static Generated.ErrorResponse? Validate(string username, string password) =>
        !UsernamePattern().IsMatch(username)
            ? ApiErrors.Of("username_invalid", "Username must be 3-32 characters: letters, digits, _ . - (no spaces)")
        : password.Length is < 8 or > 128 ? ApiErrors.Of("password_invalid", "Password must be 8-128 characters")
        : null;

    public static bool IsValidUsername(string username) => UsernamePattern().IsMatch(username);

    public static Task<bool> ExistsAsync(AppDbContext db, string username, CancellationToken ct) =>
        db.Users.AnyAsync(u => u.Username == username, ct);

    public static User Add(AppDbContext db, string username, string password, bool isAdmin, bool isPanel = false)
    {
        var user = new User
        {
            Id = Guid.NewGuid(),
            Username = username,
            PasswordHash = BCrypt.Net.BCrypt.HashPassword(password),
            IsAdmin = isAdmin,
            IsPanel = isPanel,
            CreatedAt = DateTime.UtcNow
        };
        db.Users.Add(user);
        return user;
    }

    // New password (own change or admin reset): ends every session and lifts the sign-in lock, since the
    // devices the user could have signed in on despite it are forgotten.
    public static async Task SetPasswordAsync(AppDbContext db, User user, string password, CancellationToken ct)
    {
        var hash = BCrypt.Net.BCrypt.HashPassword(password); // slow: before taking the lock
        var now = DateTime.UtcNow;
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        await SyncSequence.LockAsync(db, now, ct);
        user.PasswordHash = hash;
        await db.SaveChangesAsync(ct);
        await SignOutEverywhereAsync(db, user.Id, now, ct);
        await FailedLogins.UnlockAsync(db, FailedLogins.Key(user.Username), ct);
        await tx.CommitAsync(ct);
    }

    // Ends every session of the user at once: refresh tokens are revoked and access tokens issued
    // until now stop working with the next request (see the JWT check in Program.cs).
    // Call inside a transaction holding the write lock, so no refresh or login slips in between.
    public static async Task SignOutEverywhereAsync(AppDbContext db, Guid userId, DateTime now, CancellationToken ct)
    {
        // Whole seconds, like the tokens' "not before": a token issued right after (this device signing in
        // again) stays valid.
        var at = new DateTime(now.Ticks - now.Ticks % TimeSpan.TicksPerSecond, DateTimeKind.Utc);
        await db.RefreshTokens.Where(t => t.UserId == userId)
            .ExecuteUpdateAsync(s => s.SetProperty(t => t.IsRevoked, true).SetProperty(t => t.RevokedAt, t => t.RevokedAt ?? now), ct);
        await db.Users.Where(u => u.Id == userId).ExecuteUpdateAsync(s => s.SetProperty(u => u.SignedOutEverywhereAt, at), ct);
        // A lost phone must not keep its exemption from the sign-in lock.
        await db.KnownDevices.Where(d => d.UserId == userId).ExecuteDeleteAsync(ct);
        // Nor may whoever held a stolen session come back with an invite code made with it.
        await db.Invites.Where(i => i.CreatedByUserId == userId && i.UsedAt == null).ExecuteDeleteAsync(ct);
    }
}
