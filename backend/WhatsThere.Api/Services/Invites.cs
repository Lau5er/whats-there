using System.Security.Cryptography;
using System.Text;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Services.Sync;

namespace WhatsThere.Api.Services;

public static class Invites
{
    // No 0/O/1/I so codes survive being read out loud.
    private const string Alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    public static string NewCode()
    {
        var chars = RandomNumberGenerator.GetItems<char>(Alphabet, 12);
        return $"{new string(chars, 0, 4)}-{new string(chars, 4, 4)}-{new string(chars, 8, 4)}";
    }

    public static string Hash(string code)
    {
        var normalized = new string(code.ToUpperInvariant().Where(char.IsLetterOrDigit).ToArray());
        return Convert.ToHexStringLower(SHA256.HashData(Encoding.UTF8.GetBytes(normalized)));
    }

    // Marks the invite used and adds the user to its household. Returns null for an unknown, used or expired
    // code, and for one whose creator could not invite any more (left, removed, deleted, no longer admin).
    public static async Task<Guid?> RedeemAsync(AppDbContext db, string code, Guid userId, CancellationToken ct)
    {
        var now = DateTime.UtcNow;
        var hash = Hash(code);
        var invite = await db.Invites.SingleOrDefaultAsync(i => i.CodeHash == hash, ct);
        if (invite is null || invite.UsedAt is not null || invite.ExpiresAt <= now)
            return null;
        if (!await db.HouseholdMembers.AnyAsync(m => m.HouseholdId == invite.HouseholdId && m.UserId == invite.CreatedByUserId, ct)
            && !await db.IsAdminAsync(invite.CreatedByUserId, ct))
            return null;

        invite.UsedAt = now;
        invite.UsedByUserId = userId;
        await AddMemberAsync(db, invite.HouseholdId, userId, now, ct);
        return invite.HouseholdId;
    }

    // Call inside a transaction: the membership Seq must commit together with the counter.
    public static async Task AddMemberAsync(AppDbContext db, Guid householdId, Guid userId, DateTime now, CancellationToken ct)
    {
        if (await db.HouseholdMembers.AnyAsync(m => m.HouseholdId == householdId && m.UserId == userId, ct))
            return;
        var seq = await SyncSequence.LockAsync(db, now, ct);
        db.HouseholdMembers.Add(new HouseholdMember { HouseholdId = householdId, UserId = userId, JoinedAt = now, Seq = seq.Next() });
    }
}
