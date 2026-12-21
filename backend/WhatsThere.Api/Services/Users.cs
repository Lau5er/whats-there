using System.Text.RegularExpressions;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;

namespace WhatsThere.Api.Services;

public static partial class Users
{
    [GeneratedRegex("^[A-Za-z0-9_.-]{3,32}$")]
    private static partial Regex UsernamePattern();

    // Returns an error message, or null when valid. The API checks the same rules via openapi.yaml.
    public static string? Validate(string username, string password) =>
        !UsernamePattern().IsMatch(username) ? "Username must be 3-32 characters: letters, digits, _ . -"
        : password.Length is < 8 or > 128 ? "Password must be 8-128 characters"
        : null;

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
}
