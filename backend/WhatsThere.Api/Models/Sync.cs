namespace WhatsThere.Api.Models;

public interface ISyncEntity
{
    Guid Id { get; }
    DateTime UpdatedAt { get; set; }
    bool IsDeleted { get; set; }
    long Seq { get; set; }
}

// Insert-only: the position at which an item was checked off during one shopping trip at a store location.
public class CheckoffEvent
{
    public Guid Id { get; set; }
    public Guid StoreLocationId { get; set; }
    public string ItemKey { get; set; } = string.Empty;
    public Guid TripId { get; set; }
    public int Position { get; set; }
    public DateTime CreatedAt { get; set; }
    public long Seq { get; set; }
}

// Ops already applied, so a retried sync request does not apply quantity deltas twice.
public class AppliedOp
{
    public Guid OpId { get; set; }
    public DateTime AppliedAt { get; set; }
}

// Single row holding the last assigned sync sequence number.
public class SyncState
{
    public int Id { get; set; }
    public long LastSeq { get; set; }
}
