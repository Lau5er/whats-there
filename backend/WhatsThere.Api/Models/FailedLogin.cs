namespace WhatsThere.Api.Models;

// A login with a wrong username or password, for the admin page and the per-username lockout.
public class FailedLogin
{
    public Guid Id { get; set; }
    public string Username { get; set; } = string.Empty; // as typed, lower case, at most 100 chars
    public string? IpAddress { get; set; }
    public bool KnownUser { get; set; }
    public bool Blocked { get; set; } // rejected by the lockout without checking the password
    public string? DeviceKeyHash { get; set; } // set when it came from one of the user's known devices
    public bool Released { get; set; } // an admin lifted the lock: kept for the list, no longer counted
    public DateTime At { get; set; }
}
