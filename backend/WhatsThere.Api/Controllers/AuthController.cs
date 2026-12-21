using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Options;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Options;
using WhatsThere.Api.Services;
using WhatsThere.Generated;

namespace WhatsThere.Api.Controllers;

[ApiController]
public class AuthController(AppDbContext db, TokenService tokens, IOptions<JwtOptions> options) : AuthControllerBase
{
    private readonly JwtOptions _jwt = options.Value;

    public override async Task<ActionResult<TokenResponse>> Login(LoginRequest body)
    {
        var user = await db.Users.SingleOrDefaultAsync(u => u.Username == body.Username);
        if (user is null || !BCrypt.Net.BCrypt.Verify(body.Password, user.PasswordHash))
            return Unauthorized();

        return Ok(await IssueTokensAsync(user));
    }

    public override async Task<ActionResult<TokenResponse>> Register(RegisterRequest body)
    {
        // if (await db.Users.AnyAsync(u => u.Username == body.Username))
        //     return Conflict(new ErrorResponse { Title = "Username already exists", Status = 409 });
        //
        // var user = new User
        // {
        //     Id = Guid.NewGuid(),
        //     Username = body.Username,
        //     PasswordHash = BCrypt.Net.BCrypt.HashPassword(body.Password),
        //     CreatedAt = DateTime.UtcNow
        // };
        //
        // db.Users.Add(user);
        // await db.SaveChangesAsync();
        //
        // return Ok(await IssueTokensAsync(user));
        return Conflict(new ErrorResponse { Title = "Registration not allowed", Status = 409 });
    }

    public override async Task<ActionResult<TokenResponse>> RefreshToken(RefreshRequest body)
    {
        var hash = tokens.HashToken(body.RefreshToken);
        var stored = await db.RefreshTokens
            .Include(r => r.User)
            .SingleOrDefaultAsync(r => r.TokenHash == hash && !r.IsRevoked && r.ExpiresAt > DateTime.UtcNow);

        if (stored is null)
            return Unauthorized();

        stored.IsRevoked = true;
        return Ok(await IssueTokensAsync(stored.User));
    }

    public override async Task<IActionResult> Logout(LogoutRequest body)
    {
        var hash = tokens.HashToken(body.RefreshToken);
        var stored = await db.RefreshTokens.SingleOrDefaultAsync(r => r.TokenHash == hash);

        if (stored is null) 
            return NoContent();

        stored.IsRevoked = true;
        await db.SaveChangesAsync();

        return NoContent();
    }

    private async Task<TokenResponse> IssueTokensAsync(User user)
    {
        var (accessToken, expiresAt) = tokens.GenerateAccessToken(user);
        var refreshToken = tokens.GenerateRefreshToken();

        db.RefreshTokens.Add(new RefreshToken
        {
            Id = Guid.NewGuid(),
            UserId = user.Id,
            TokenHash = tokens.HashToken(refreshToken),
            ExpiresAt = DateTime.UtcNow.AddDays(_jwt.RefreshTokenDays),
            IsRevoked = false,
            CreatedAt = DateTime.UtcNow
        });
        await db.SaveChangesAsync();

        return new TokenResponse
        {
            AccessToken = accessToken,
            RefreshToken = refreshToken,
            AccessTokenExpiresAt = expiresAt
        };
    }
}