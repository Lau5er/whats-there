namespace WhatsThere.Api.Models;

public class Store
{
    public Guid Id { get; set; }
    public Guid UserId { get; set; } // Gehört einem Nutzer
    public string Name { get; set; } = string.Empty;
    public string? BrandColor { get; set; }
    public string? LogoUrl { get; set; }

    // Sync-Eigenschaften:
    public DateTime UpdatedAt { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
    public long Version { get; set; } = 1;

    public List<StoreLocation> Locations { get; set; } = [];
}

public class StoreLocation
{
    public Guid Id { get; set; }
    public Guid UserId { get; set; } // Gehört einem Nutzer
    public Guid StoreId { get; set; } // Foreign Key zu Store
    public string Name { get; set; } = string.Empty;
    public double Latitude { get; set; }
    public double Longitude { get; set; }
    public int RadiusMeters { get; set; } = 200;

    // Sync-Eigenschaften:
    public DateTime UpdatedAt { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
    public long Version { get; set; } = 1;
}