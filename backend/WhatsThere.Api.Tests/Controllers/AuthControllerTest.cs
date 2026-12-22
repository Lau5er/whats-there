using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Controllers;
using WhatsThere.Api.Data;
using WhatsThere.Api.Options;
using WhatsThere.Api.Services;
using WhatsThere.Generated;

namespace WhatsThere.Api.Tests.Controllers;

public sealed class AuthControllerTest : IAsyncLifetime
{
    private readonly SqliteConnection _connection = new("Data Source=:memory:");
    private AppDbContext _db = null!;
    private static CancellationToken Ct => TestContext.Current.CancellationToken;

    public async ValueTask InitializeAsync()
    {
        await _connection.OpenAsync(Ct);
        _db = new AppDbContext(new DbContextOptionsBuilder<AppDbContext>().UseSqlite(_connection).Options);
        await _db.Database.MigrateAsync(Ct);
    }

    public async ValueTask DisposeAsync()
    {
        await _db.DisposeAsync();
        await _connection.DisposeAsync();
    }

    private AuthController Controller()
    {
        var jwt = Microsoft.Extensions.Options.Options.Create(new JwtOptions
        {
            Key = "test-signing-key-that-is-long-enough-for-hmac", Issuer = "t", Audience = "t",
            AccessTokenMinutes = 15, RefreshTokenDays = 30
        });
        return new AuthController(_db, new TokenService(jwt), jwt)
        {
            ControllerContext = new ControllerContext { HttpContext = new DefaultHttpContext() }
        };
    }

    [Fact]
    public async Task FirstUserBecomesAdminWithoutInviteLaterUsersNeedOne()
    {
        var first = await Controller().Register(new RegisterRequest { Username = "anna", Password = "password123" });
        Assert.IsType<OkObjectResult>(first.Result);
        var anna = await _db.Users.Include(u => u.Memberships).SingleAsync(Ct);
        Assert.True(anna.IsAdmin);
        Assert.Single(anna.Memberships);

        _db.ChangeTracker.Clear();
        var second = await Controller().Register(new RegisterRequest { Username = "mallory", Password = "password123" });
        Assert.IsType<BadRequestObjectResult>(second.Result);
        Assert.Equal(1, await _db.Users.CountAsync(Ct));
    }

    [Theory]
    [InlineData("Jürgen", true)]
    [InlineData("zoë.k", true)]
    [InlineData("Linus C", false)]
    [InlineData("ab", false)]
    public void UsernamesAllowLettersOfAnyLanguageButNoSpaces(string username, bool valid) =>
        Assert.Equal(valid, Users.Validate(username, "password123") is null);
}
