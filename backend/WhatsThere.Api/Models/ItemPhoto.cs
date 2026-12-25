namespace WhatsThere.Api.Models;

// A photo a household took of one of its items (for things Open Food Facts has no picture of).
// Kept in the database, so backups include it; the app shrinks photos to well below MaxBytes.
public class ItemPhoto
{
    public const int MaxBytes = 2 * 1024 * 1024;

    public Guid Id { get; set; }
    public Guid HouseholdId { get; set; }
    public Household Household { get; set; } = null!;
    public string ContentType { get; set; } = "image/jpeg";
    public byte[] Data { get; set; } = [];
    public DateTime CreatedAt { get; set; }
}
