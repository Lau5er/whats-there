using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Services;

namespace WhatsThere.Api.Controllers;

// The firmware that belongs to this server version, for the pantry panels (firmware/main/update.c). The release
// workflow puts it into the image; it is binary, so not part of openapi.yaml.
[Authorize]
[ApiController]
public sealed class PanelController(AppDbContext db, IWebHostEnvironment environment, IConfiguration configuration) : ControllerBase
{
    [HttpGet("api/v1/panel/firmware")]
    public async Task<IActionResult> Firmware()
    {
        var userId = User.GetUserId();
        if (!await db.Users.AnyAsync(u => u.Id == userId && u.IsPanel, HttpContext.RequestAborted))
            return Forbid();
        var path = Path.Combine(environment.ContentRootPath, configuration["Panel:Firmware"] ?? "panel/firmware.bin");
        return System.IO.File.Exists(path) ? PhysicalFile(path, "application/octet-stream") : NotFound();
    }
}
