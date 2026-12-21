using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;

namespace WhatsThere.Api.Services.Sync;

// Hands out the server-side change sequence used as the sync cursor. Use inside a transaction.
public sealed class SyncSequence
{
    private readonly SyncState _state;
    private readonly DateTime _now;

    private SyncSequence(SyncState state, DateTime now) => (_state, _now) = (state, now);

    public static async Task<SyncSequence> LockAsync(AppDbContext db, DateTime now, CancellationToken ct)
    {
        // Write first so SQLite takes its write lock now: concurrent syncs then queue up
        // instead of failing later on a stale read snapshot.
        await db.Database.ExecuteSqlRawAsync("UPDATE SyncState SET LastSeq = LastSeq WHERE Id = 1", ct);
        return new SyncSequence(await db.SyncState.SingleAsync(s => s.Id == 1, ct), now);
    }

    public long Next() => ++_state.LastSeq;

    public void Touch(ISyncEntity entity)
    {
        entity.Seq = Next();
        entity.UpdatedAt = _now;
    }
}
