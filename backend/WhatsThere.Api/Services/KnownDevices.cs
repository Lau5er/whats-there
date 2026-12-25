using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;

namespace WhatsThere.Api.Services;

// Devices a user has signed in on, recognised by a random key the app keeps (only its hash is stored).
public static class KnownDevices
{
    public const int MinKeyLength = 32;
    private static readonly TimeSpan ForgetAfter = TimeSpan.FromDays(180);

    public static async Task<bool> IsKnownAsync(AppDbContext db, Guid userId, string keyHash, CancellationToken ct) =>
        await db.KnownDevices.AnyAsync(d => d.UserId == userId && d.KeyHash == keyHash, ct);

    // After a successful sign-in: this device is known from now on; devices unused for half a year are forgotten.
    public static async Task RememberAsync(AppDbContext db, Guid userId, string keyHash, DateTime now, CancellationToken ct)
    {
        var device = await db.KnownDevices.SingleOrDefaultAsync(d => d.UserId == userId && d.KeyHash == keyHash, ct);
        if (device is null)
            db.KnownDevices.Add(new KnownDevice { Id = Guid.NewGuid(), UserId = userId, KeyHash = keyHash, CreatedAt = now, LastUsedAt = now });
        else
            device.LastUsedAt = now;
        await db.SaveChangesAsync(ct);
        await db.KnownDevices.Where(d => d.UserId == userId && d.LastUsedAt < now - ForgetAfter).ExecuteDeleteAsync(ct);
    }
}
