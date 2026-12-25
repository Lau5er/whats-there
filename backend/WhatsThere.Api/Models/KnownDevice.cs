namespace WhatsThere.Api.Models;

// A device the user signed in on before (the app sends a random key it keeps; only its hash is stored).
// Wrong passwords from someone else do not lock the user out on these devices.
public class KnownDevice
{
    public Guid Id { get; set; }
    public Guid UserId { get; set; }
    public User User { get; set; } = null!;
    public string KeyHash { get; set; } = string.Empty;
    public DateTime CreatedAt { get; set; }
    public DateTime LastUsedAt { get; set; }
}
