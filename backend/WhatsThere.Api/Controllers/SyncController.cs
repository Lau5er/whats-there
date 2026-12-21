using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using WhatsThere.Api.Services;
using WhatsThere.Api.Services.Sync;
using WhatsThere.Generated;

namespace WhatsThere.Api.Controllers;

[Authorize]
[ApiController]
public class SyncController(SyncService sync) : SyncControllerBase
{
    public override async Task<ActionResult<SyncResponse>> Sync(SyncRequest body) =>
        User.GetUserId() is { } userId
            ? Ok(await sync.SyncAsync(userId, body, HttpContext.RequestAborted))
            : Unauthorized();
}
