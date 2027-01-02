namespace WhatsThere.Api.Models;

public class PantryItem : ISyncEntity
{
    public Guid Id { get; set; }
    public Guid HouseholdId { get; set; }
    public string Barcode { get; set; } = string.Empty;
    public string? CustomName { get; set; }
    public string? ImageUrl { get; set; }
    public int Quantity { get; set; }
    public int? TargetQuantity { get; set; } // keep at least this many; below it the server puts the rest on the list
    public string? Location { get; set; } // fridge, freezer, cupboard
    public string? GroupName { get; set; } // alternatives to each other have the same one; their stock counts together
    public Guid? StoreId { get; set; }
    public DateTime UpdatedAt { get; set; }
    public bool IsDeleted { get; set; }
    public long Seq { get; set; }
    public Store? Store { get; set; }
}
