namespace WhatsThere.Api.Models;

public class User
{
    public Guid Id { get; set; }
    public string Username { get; set; } = string.Empty;
    public string PasswordHash { get; set; } = string.Empty;
    public bool IsAdmin { get; set; }
    public DateTime CreatedAt { get; set; }
    // Access tokens issued before this (whole seconds) are rejected: sign-out everywhere, password changes.
    public DateTime? SignedOutEverywhereAt { get; set; }
    public ICollection<RefreshToken> RefreshTokens { get; set; } = [];
    public ICollection<HouseholdMember> Memberships { get; set; } = [];
}
