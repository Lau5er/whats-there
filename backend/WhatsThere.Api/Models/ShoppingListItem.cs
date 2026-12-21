namespace WhatsThere.Api.Models;

public class ShoppingListItem
{
    public Guid Id { get; set; }
    public Guid UserId { get; set; }
    public string? Barcode { get; set; }
    public string Name { get; set; } = string.Empty;
    public int Quantity { get; set; }
    public bool IsBought { get; set; }
    public DateTime? ExpiryDate { get; set; } // Set when moved to pantry
    public Guid? StoreId { get; set; } // Null = generic (all stores)
    public bool IsGeneric { get; set; } = true; // True = appears in all stores
    public DateTime UpdatedAt { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
    public long Version { get; set; }

    // Navigation
    public Store? Store { get; set; }
}
