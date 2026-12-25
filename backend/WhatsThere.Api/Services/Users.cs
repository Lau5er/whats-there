using System.Text.RegularExpressions;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;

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

    public static User Add(AppDbContext db, string username, string password, bool isAdmin)
    {
        var user = new User
        {
            Id = Guid.NewGuid(),
            Username = username,
            PasswordHash = BCrypt.Net.BCrypt.HashPassword(password),
            IsAdmin = isAdmin,
            CreatedAt = DateTime.UtcNow
        };
        db.Users.Add(user);
        return user;
    }

    // Ends every session of the user at once: refresh tokens are revoked and access tokens issued
    // until now stop working with the next request (see the JWT check in Program.cs).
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
    }
}
