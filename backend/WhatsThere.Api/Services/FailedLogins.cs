using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;

namespace WhatsThere.Api.Services;

// Wrong passwords: kept for the admin page, and after MaxFailures within Window a username is locked
// until the oldest of them is older than Window. Note: anyone can lock an account this way for a while;
// that is the price of stopping password guessing spread over many IPs.
public static class FailedLogins
{
    public const int MaxFailures = 5;
    public static readonly TimeSpan Window = TimeSpan.FromMinutes(15);
    private static readonly TimeSpan KeepFor = TimeSpan.FromDays(30);

    // Only what could be a username is kept: a password typed into the name field must not end up in
    // the admin list. Everything else is recorded (and locked) as one empty name.
    public static string Key(string username)
    {
        var key = username.Trim().ToLowerInvariant();
        return Users.IsValidUsername(key) ? key : "";
    }

    public static async Task<bool> IsLockedAsync(AppDbContext db, string key, DateTime now, CancellationToken ct) =>
        await LockedUntilAsync(db, key, now, ct) is not null;

    // When the lock on [key] ends, or null if it is not locked. Counts the failures from unknown devices:
    // anyone can cause those, so they lock only unknown devices out.
    public static async Task<DateTime?> LockedUntilAsync(AppDbContext db, string key, DateTime now, CancellationToken ct) =>
        LockEnd(await RecentFailures(db, now).Where(f => f.Username == key && f.DeviceKeyHash == null).Select(f => f.At).ToListAsync(ct));

    // A known device is locked only by its own wrong passwords.
    public static async Task<DateTime?> DeviceLockedUntilAsync(AppDbContext db, string key, string deviceKeyHash, DateTime now, CancellationToken ct) =>
        LockEnd(await RecentFailures(db, now).Where(f => f.Username == key && f.DeviceKeyHash == deviceKeyHash).Select(f => f.At).ToListAsync(ct));

    // Usernames locked right now (for unknown devices), with when each lock ends.
    public static async Task<Dictionary<string, DateTime>> LockedUntilAsync(AppDbContext db, DateTime now, CancellationToken ct) =>
        (await RecentFailures(db, now).Where(f => f.DeviceKeyHash == null).Select(f => new { f.Username, f.At }).ToListAsync(ct))
            .GroupBy(f => f.Username)
            .Select(g => (g.Key, Until: LockEnd(g.Select(f => f.At).ToList())))
            .Where(l => l.Until is not null)
            .ToDictionary(l => l.Key, l => l.Until!.Value);

    // Lifts the lock on [key] at once (admin page, `unlock-user` on the command line); the entries stay listed.
    public static Task<int> UnlockAsync(AppDbContext db, string key, CancellationToken ct) =>
        db.FailedLogins.Where(f => f.Username == key && !f.Released).ExecuteUpdateAsync(s => s.SetProperty(f => f.Released, true), ct);

    // Attempts made while locked do not count, so retrying does not extend a lock.
    private static IQueryable<FailedLogin> RecentFailures(AppDbContext db, DateTime now) =>
        db.FailedLogins.AsNoTracking().Where(f => !f.Blocked && !f.Released && f.At > now - Window);

    // Locked while MaxFailures of them lie within Window; free once enough are older than that.
    private static DateTime? LockEnd(List<DateTime> failures)
    {
        if (failures.Count < MaxFailures) return null;
        failures.Sort();
        return failures[^MaxFailures] + Window;
    }

    public static async Task RecordAsync(
        AppDbContext db, string key, string? ip, bool knownUser, bool blocked, DateTime now, CancellationToken ct, string? deviceKeyHash = null)
    {
        db.FailedLogins.Add(new FailedLogin
        {
            Id = Guid.NewGuid(), Username = key, IpAddress = ip, KnownUser = knownUser, Blocked = blocked, At = now, DeviceKeyHash = deviceKeyHash
        });
        await db.SaveChangesAsync(ct);
        await db.FailedLogins.Where(f => f.At < now - KeepFor).ExecuteDeleteAsync(ct);
    }
}
