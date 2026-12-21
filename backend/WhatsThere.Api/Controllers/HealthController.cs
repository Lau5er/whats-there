using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using WhatsThere.Generated;

namespace WhatsThere.Api.Controllers;

[ApiController]
public class HealthController : HealthControllerBase
{
    public override Task<ActionResult<HealthResponse>> GetHealth() =>
        Task.FromResult<ActionResult<HealthResponse>>(new HealthResponse
        {
            Status = HealthResponseStatus.Ok,
            Time = DateTimeOffset.UtcNow
        });
}