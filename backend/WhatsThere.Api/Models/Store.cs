namespace WhatsThere.Api.Models;

// Stores are shared by everyone on the instance.
public class Store : ISyncEntity
{
    public Guid Id { get; set; }
    public string Name { get; set; } = string.Empty;
    public string? BrandColor { get; set; }
    public string? LogoUrl { get; set; }
    public DateTime UpdatedAt { get; set; }
    public bool IsDeleted { get; set; }
    public long Seq { get; set; }
    public List<StoreLocation> Locations { get; set; } = [];
}

public class StoreLocation : ISyncEntity
{
    public Guid Id { get; set; }
    public Guid StoreId { get; set; }
    public string Name { get; set; } = string.Empty;
    public double Latitude { get; set; }
    public double Longitude { get; set; }
    public int RadiusMeters { get; set; } = 200;
    public DateTime UpdatedAt { get; set; }
    public bool IsDeleted { get; set; }
    public long Seq { get; set; }
}
