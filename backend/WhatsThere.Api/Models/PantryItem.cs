namespace WhatsThere.Api.Models;

public class PantryItem
{
    public Guid Id { get; set; }
    public Guid UserId { get; set; }
    public string Barcode { get; set; } = string.Empty;
    public string? CustomName { get; set; }
    public string? ImageUrl { get; set; }
    public int Quantity { get; set; }
    public DateTime? ExpiryDate { get; set; }
    public Guid? StoreId { get; set; } // Null = generic
    public bool IsGeneric { get; set; } = true;
    public DateTime UpdatedAt { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
    public long Version { get; set; }

    // Navigation
    public Store? Store { get; set; }
}
