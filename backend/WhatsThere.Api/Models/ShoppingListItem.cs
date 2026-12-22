namespace WhatsThere.Api.Models;

// A list is private (HouseholdId null, owner only) or shared with one household.
public class ShoppingList : ISyncEntity
{
    public Guid Id { get; set; }
    public string Name { get; set; } = string.Empty;
    public Guid? OwnerUserId { get; set; } // null after the owner was deleted: any member may manage it
    public Guid? HouseholdId { get; set; }
    public DateTime UpdatedAt { get; set; }
    public bool IsDeleted { get; set; }
    public long Seq { get; set; }
}

public class ShoppingListItem : ISyncEntity
{
    public Guid Id { get; set; }
    public Guid ListId { get; set; }
    public string? Barcode { get; set; }
    public string Name { get; set; } = string.Empty;
    public int Quantity { get; set; }
    public bool IsBought { get; set; }
    public Guid? StoreId { get; set; } // null = available in every store
    public Guid? RestockForPantryItemId { get; set; } // set on items the server added because stock ran low
    public string? Note { get; set; }                 // e.g. "lactose-free"
    public string? Category { get; set; }             // store aisle, see ProductCategories
    public Guid? CreatedByUserId { get; set; }        // for "Ben added bread"; null for automatic items
    public DateTime CreatedAt { get; set; } // fixes the list order; edits do not move an item
    public DateTime UpdatedAt { get; set; }
    public bool IsDeleted { get; set; }
    public long Seq { get; set; }
    public Store? Store { get; set; }
}
