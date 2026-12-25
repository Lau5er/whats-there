namespace WhatsThere.Api.Models;

// A login with a wrong username or password, for the admin page and the per-username lockout.
public class FailedLogin
{
    public Guid Id { get; set; }
    public string Username { get; set; } = string.Empty; // as typed, lower case, at most 100 chars
    public string? IpAddress { get; set; }
    public bool KnownUser { get; set; }
    public bool Blocked { get; set; } // rejected by the lockout without checking the password
    public DateTime At { get; set; }
}
