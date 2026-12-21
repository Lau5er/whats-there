using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Services;
using WhatsThere.Generated;

namespace WhatsThere.Api.Controllers;

[Authorize]
[ApiController]
public class AccountController(AppDbContext db) : AccountControllerBase
{
    public override async Task<ActionResult<MeResponse>> GetMe()
    {
        var ct = HttpContext.RequestAborted;
        var user = User.GetUserId() is { } id ? await db.Users.FindAsync([id], ct) : null;
        if (user is null)
            return Unauthorized();

        return Ok(new MeResponse
        {
            Id = user.Id,
            Username = user.Username,
            IsAdmin = user.IsAdmin,
            Households = await db.HouseholdDtosAsync(user.Id, ct)
        });
    }

    public override async Task<IActionResult> ChangePassword(ChangePasswordRequest body)
    {
        var ct = HttpContext.RequestAborted;
        var user = User.GetUserId() is { } id ? await db.Users.FindAsync([id], ct) : null;
        if (user is null)
            return Unauthorized();
        if (!BCrypt.Net.BCrypt.Verify(body.CurrentPassword, user.PasswordHash))
            return BadRequest(new ErrorResponse { Title = "Current password is wrong", Status = 400 });

        user.PasswordHash = BCrypt.Net.BCrypt.HashPassword(body.NewPassword);
        await db.RefreshTokens.Where(t => t.UserId == user.Id).ExecuteUpdateAsync(s => s.SetProperty(t => t.IsRevoked, true), ct);
        await db.SaveChangesAsync(ct);
        return NoContent();
    }
}
