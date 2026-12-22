using System.Reflection;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Generated;

namespace WhatsThere.Api.Controllers;

[ApiController]
public class HealthController(AppDbContext db) : HealthControllerBase
{
    public override async Task<ActionResult<HealthResponse>> GetHealth() =>
        new HealthResponse
        {
            Status = HealthResponseStatus.Ok,
            Time = DateTimeOffset.UtcNow,
            SetupRequired = !await db.Users.AnyAsync(HttpContext.RequestAborted),
            Version = Version
        };

    // "1.2.0+<commit>" -> "1.2.0"
    private static readonly string Version =
        (typeof(HealthController).Assembly.GetCustomAttribute<AssemblyInformationalVersionAttribute>()?.InformationalVersion ?? "")
        .Split('+')[0];
}