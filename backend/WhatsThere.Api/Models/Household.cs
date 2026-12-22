namespace WhatsThere.Api.Models;

// Members share the household's pantry and the lists shared with it. All members are equal.
public class Household
{
    public Guid Id { get; set; }
    public string Name { get; set; } = string.Empty;
    public DateTime CreatedAt { get; set; }
    public Guid? RestockListId { get; set; } // list for automatic restock items; null = first shared list
    public ICollection<HouseholdMember> Members { get; set; } = [];
}

public class HouseholdMember
{
    public Guid HouseholdId { get; set; }
    public Guid UserId { get; set; }
    public DateTime JoinedAt { get; set; }
    // Sync sequence at join time: lets sync send the whole household to a member who joined after their cursor.
    public long Seq { get; set; }
    public Household Household { get; set; } = null!;
    public User User { get; set; } = null!;
}

public class Invite
{
    public Guid Id { get; set; }
    public string CodeHash { get; set; } = string.Empty;
    public Guid HouseholdId { get; set; }
    public Guid CreatedByUserId { get; set; }
    public DateTime CreatedAt { get; set; }
    public DateTime ExpiresAt { get; set; }
    public DateTime? UsedAt { get; set; }
    public Guid? UsedByUserId { get; set; }
}
