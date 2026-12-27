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

    private static readonly Microsoft.Extensions.Options.IOptions<JwtOptions> Jwt = Microsoft.Extensions.Options.Options.Create(new JwtOptions
    {
        Key = "test-signing-key-that-is-long-enough-for-hmac", Issuer = "t", Audience = "t",
        AccessTokenMinutes = 15, RefreshTokenDays = 30
    });

    private AuthController Controller()
    {
        var jwt = Jwt;
        return new AuthController(_db, new TokenService(jwt), jwt, Microsoft.Extensions.Logging.Abstractions.NullLogger<AuthController>.Instance)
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

    private async Task<TokenResponse> SignIn()
    {
        await Controller().Register(new RegisterRequest { Username = "anna", Password = "password123" });
        _db.ChangeTracker.Clear();
        return (TokenResponse)((OkObjectResult)(await Controller().Login(new LoginRequest { Username = "anna", Password = "password123" })).Result!).Value!;
    }

    // Each call is a new request: it sees the database, not an earlier call's cached entities.
    private async Task<TokenResponse?> Refresh(string token)
    {
        _db.ChangeTracker.Clear();
        return ((await Controller().RefreshToken(new RefreshRequest { RefreshToken = token })).Result as OkObjectResult)?.Value as TokenResponse;
    }

    [Fact]
    public async Task ALostRefreshAnswerKeepsTheSession()
    {
        var first = await SignIn();
        var lost = await Refresh(first.RefreshToken); // reached the server, but the tab was frozen
        Assert.NotNull(lost);

        // Much later the client sends the token it still has: it gets new tokens, nobody is signed out.
        await _db.RefreshTokens.ExecuteUpdateAsync(s => s.SetProperty(t => t.RevokedAt, t => t.RevokedAt == null ? null : t.RevokedAt.Value.AddHours(-1)), Ct);
        var again = await Refresh(first.RefreshToken);
        Assert.NotNull(again);
        Assert.NotNull(await Refresh(again.RefreshToken));
        Assert.Null(await Refresh(lost.RefreshToken)); // the answer that never arrived is void now
    }

    [Fact]
    public async Task AnOldTokenBackAfterTheNewOneWasUsedEndsAllSessions()
    {
        var first = await SignIn();
        var second = (await Refresh(first.RefreshToken))!;
        var third = (await Refresh(second.RefreshToken))!; // the rightful client keeps refreshing

        Assert.Null(await Refresh(first.RefreshToken)); // a copy of the first token shows up
        Assert.Null(await Refresh(third.RefreshToken)); // so every session ended
    }

    [Fact]
    public async Task ASignedOutSessionStaysSignedOutWithoutEndingNewOnes()
    {
        var old = await SignIn();
        await Users.SignOutEverywhereAsync(_db, (await _db.Users.SingleAsync(Ct)).Id, DateTime.UtcNow, Ct);
        _db.ChangeTracker.Clear();
        var fresh = (TokenResponse)((OkObjectResult)(await Controller().Login(new LoginRequest { Username = "anna", Password = "password123" })).Result!).Value!;

        Assert.Null(await Refresh(old.RefreshToken));
        Assert.NotNull(await Refresh(fresh.RefreshToken));
    }

    private Task HalfAnHourPasses() => _db.RefreshTokens.ExecuteUpdateAsync(s => s
        .SetProperty(t => t.CreatedAt, t => t.CreatedAt.AddMinutes(-30))
        .SetProperty(t => t.RevokedAt, t => t.RevokedAt == null ? null : t.RevokedAt.Value.AddMinutes(-30)), Ct);

    [Fact]
    public async Task TwoHoldersTakingTurnsAreNoticed()
    {
        var stolen = await SignIn();
        var victim = (await Refresh(stolen.RefreshToken))!;
        await HalfAnHourPasses();
        var thief = (await Refresh(stolen.RefreshToken))!; // looks like a lost answer
        await HalfAnHourPasses();

        Assert.Null(await Refresh(victim.RefreshToken)); // but the answer did arrive: two holders
        Assert.Null(await Refresh(thief.RefreshToken));
    }

    [Fact]
    public async Task TwoTabsRefreshingAtTheSameMomentKeepTheSession()
    {
        var shared = await SignIn();
        var tab1 = (await Refresh(shared.RefreshToken))!;
        Assert.NotNull(await Refresh(shared.RefreshToken)); // second tab
        await HalfAnHourPasses();

        Assert.NotNull(await Refresh(tab1.RefreshToken)); // the first tab's answer was stored last
    }

    [Fact]
    public async Task AnAnswerLostTwiceKeepsTheSession()
    {
        var first = await SignIn();
        for (var i = 0; i < 3; i++)
        {
            Assert.NotNull(await Refresh(first.RefreshToken));
            await HalfAnHourPasses();
        }
        var arrived = (await Refresh(first.RefreshToken))!;
        Assert.NotNull(await Refresh(arrived.RefreshToken));
    }

    [Fact]
    public async Task ATokenFromBeforeASignOutEverywhereDoesNotEndNewSessions()
    {
        var old = await SignIn();
        var next = (await Refresh(old.RefreshToken))!;
        await Refresh(next.RefreshToken);
        await HalfAnHourPasses();
        await Users.SignOutEverywhereAsync(_db, (await _db.Users.SingleAsync(Ct)).Id, DateTime.UtcNow, Ct);
        _db.ChangeTracker.Clear();
        var fresh = (TokenResponse)((OkObjectResult)(await Controller().Login(new LoginRequest { Username = "anna", Password = "password123" })).Result!).Value!;

        Assert.Null(await Refresh(old.RefreshToken));
        Assert.NotNull(await Refresh(fresh.RefreshToken));
    }

    [Fact]
    public async Task LoggingOutEndsTheSessionEvenIfTheLastRefreshAnswerWasLost()
    {
        var first = await SignIn();
        var lost = (await Refresh(first.RefreshToken))!;
        _db.ChangeTracker.Clear();
        await Controller().Logout(new LogoutRequest { RefreshToken = first.RefreshToken });

        Assert.Null(await Refresh(first.RefreshToken));
        Assert.Null(await Refresh(lost.RefreshToken));
    }

    private async Task<string> InviteFrom(Guid creator)
    {
        var code = Invites.NewCode();
        _db.Invites.Add(new WhatsThere.Api.Models.Invite
        {
            Id = Guid.NewGuid(), CodeHash = Invites.Hash(code), HouseholdId = (await _db.Households.FirstAsync(Ct)).Id,
            CreatedByUserId = creator, CreatedAt = DateTime.UtcNow, ExpiresAt = DateTime.UtcNow.AddHours(1)
        });
        await _db.SaveChangesAsync(Ct);
        return code;
    }

    [Fact]
    public async Task WithoutAnInviteNobodyLearnsWhichUsernamesExist()
    {
        await SignIn();
        foreach (var name in new[] { "anna", "nobody" })
        {
            _db.ChangeTracker.Clear();
            var result = await Controller().Register(new RegisterRequest { Username = name, Password = "password123", InviteCode = "x" });
            Assert.IsType<BadRequestObjectResult>(result.Result);
        }
    }

    [Fact]
    public async Task AnInviteWorksOnlyWhileItsCreatorMayInvite()
    {
        await SignIn();
        var admin = await InviteFrom((await _db.Users.SingleAsync(Ct)).Id);
        var gone = await InviteFrom(Guid.NewGuid()); // deleted, or no member and no admin any more

        Assert.IsType<BadRequestObjectResult>((await Controller().Register(new RegisterRequest { Username = "mallory", Password = "password123", InviteCode = gone })).Result);
        _db.ChangeTracker.Clear();
        Assert.IsType<OkObjectResult>((await Controller().Register(new RegisterRequest { Username = "ben", Password = "password123", InviteCode = admin })).Result);
    }

    [Fact]
    public async Task ANewPasswordEndsInvitesAndTheSignInLock()
    {
        await Controller().Register(new RegisterRequest { Username = "anna", Password = "password123", DeviceKey = Phone });
        var anna = await _db.Users.SingleAsync(Ct);
        var code = await InviteFrom(anna.Id);
        await LockAnnaFromElsewhere();

        await Users.SetPasswordAsync(_db, anna, "new-password123", Ct);

        Assert.Equal(200, await LoginStatus("new-password123", Phone)); // the app signs in again right away
        await LockAnnaFromElsewhere();
        Assert.Equal(200, await LoginStatus("new-password123", Phone)); // and is a known device again
        _db.ChangeTracker.Clear();
        Assert.IsType<BadRequestObjectResult>((await Controller().Register(new RegisterRequest { Username = "mallory", Password = "password123", InviteCode = code })).Result);
    }

    private const string Phone = "phone-device-key-0123456789abcdef0123456789"; // as the app generates it

    private async Task<int> LoginStatus(string password, string? deviceKey = null)
    {
        var result = (await Controller().Login(new LoginRequest { Username = "anna", Password = password, DeviceKey = deviceKey })).Result;
        return result switch { OkObjectResult => 200, StatusCodeResult c => c.StatusCode, _ => -1 };
    }

    private async Task LockAnnaFromElsewhere()
    {
        for (var i = 0; i < FailedLogins.MaxFailures; i++) Assert.Equal(401, await LoginStatus("wrong-guess"));
    }

    [Fact]
    public async Task AKnownDeviceIsNotLockedOutBySomeoneElsesGuesses()
    {
        await Controller().Register(new RegisterRequest { Username = "anna", Password = "password123", DeviceKey = Phone });
        await LockAnnaFromElsewhere();

        Assert.Equal(429, await LoginStatus("password123"));         // a new device: locked
        Assert.Equal(200, await LoginStatus("password123", Phone));  // her phone: still gets in
    }

    [Fact]
    public async Task AKnownDeviceIsLockedOnlyByItsOwnWrongPasswords()
    {
        await Controller().Register(new RegisterRequest { Username = "anna", Password = "password123" });
        Assert.Equal(200, await LoginStatus("password123", Phone)); // now known
        for (var i = 0; i < FailedLogins.MaxFailures; i++) Assert.Equal(401, await LoginStatus("wrong", Phone));

        Assert.Equal(429, await LoginStatus("password123", Phone));
        Assert.Equal(200, await LoginStatus("password123")); // the phone's typos do not lock everyone else out
    }

    [Fact]
    public async Task AnAdminCanLiftALockAndTheAttemptsStayListed()
    {
        await Controller().Register(new RegisterRequest { Username = "anna", Password = "password123" });
        await LockAnnaFromElsewhere();
        Assert.Equal(429, await LoginStatus("password123"));

        await FailedLogins.UnlockAsync(_db, "anna", Ct);

        Assert.Equal(200, await LoginStatus("password123"));
        Assert.Equal(FailedLogins.MaxFailures + 1, await _db.FailedLogins.CountAsync(f => f.Username == "anna", Ct));
    }

    [Fact]
    public async Task SigningOutEverywhereForgetsTheKnownDevices()
    {
        await Controller().Register(new RegisterRequest { Username = "anna", Password = "password123", DeviceKey = Phone });
        var anna = await _db.Users.SingleAsync(u => u.Username == "anna", Ct);
        await Users.SignOutEverywhereAsync(_db, anna.Id, DateTime.UtcNow, Ct); // e.g. the phone was lost
        await LockAnnaFromElsewhere();

        Assert.Equal(429, await LoginStatus("password123", Phone));
    }

    [Fact]
    public async Task WrongPasswordsAreRecordedAndLockTheUsername()
    {
        await Controller().Register(new RegisterRequest { Username = "anna", Password = "password123" });

        for (var i = 0; i < FailedLogins.MaxFailures; i++)
            Assert.IsType<UnauthorizedResult>((await Controller().Login(new LoginRequest { Username = "Anna", Password = "wrong" })).Result);
        await Controller().Login(new LoginRequest { Username = "nobody", Password = "wrong" });

        // Locked now, even with the right password; other names are not affected.
        var controller = Controller();
        var locked = await controller.Login(new LoginRequest { Username = "anna", Password = "password123" });
        Assert.Equal(429, Assert.IsType<StatusCodeResult>(locked.Result).StatusCode);
        // When to try again: the whole window, as all failures just happened.
        var retryAfter = int.Parse(controller.Response.Headers.RetryAfter.ToString());
        Assert.InRange(retryAfter, FailedLogins.Window.TotalSeconds - 5, FailedLogins.Window.TotalSeconds);

        var failures = await _db.FailedLogins.ToListAsync(Ct);
        Assert.Equal(FailedLogins.MaxFailures + 2, failures.Count);
        Assert.All(failures.Where(f => f.Username == "anna"), f => Assert.True(f.KnownUser));
        Assert.False(failures.Single(f => f.Username == "nobody").KnownUser);
        Assert.Single(failures, f => f.Blocked);

        // The lockout ends once the failures are older than the window.
        foreach (var f in failures) f.At -= FailedLogins.Window;
        await _db.SaveChangesAsync(Ct);
        Assert.IsType<OkObjectResult>((await Controller().Login(new LoginRequest { Username = "anna", Password = "password123" })).Result);
    }

    [Theory]
    [InlineData("Jürgen", true)]
    [InlineData("zoë.k", true)]
    [InlineData("Linus C", false)]
    [InlineData("ab", false)]
    public void UsernamesAllowLettersOfAnyLanguageButNoSpaces(string username, bool valid) =>
        Assert.Equal(valid, Users.Validate(username, "password123") is null);

    [Fact]
    public async Task FirstRunCreatesNamedHouseholdAndSharedList()
    {
        var result = await Controller().Register(new RegisterRequest
        {
            Username = "anna", Password = "password123", HouseholdName = " Familie Müller ", ListName = "Einkaufsliste"
        });

        Assert.IsType<OkObjectResult>(result.Result);
        var household = await _db.Households.SingleAsync(Ct);
        Assert.Equal("Familie Müller", household.Name);
        var list = await _db.ShoppingLists.SingleAsync(Ct);
        Assert.Equal("Einkaufsliste", list.Name);
        Assert.Equal(household.Id, list.HouseholdId);
        Assert.True(list.Seq > 0);
    }

    [Fact]
    public async Task UsernamesIgnoreCase()
    {
        await Controller().Register(new RegisterRequest { Username = "Anna", Password = "password123" });
        _db.ChangeTracker.Clear();

        var code = await InviteFrom((await _db.Users.SingleAsync(Ct)).Id);
        var duplicate = await Controller().Register(new RegisterRequest { Username = "anna", Password = "password123", InviteCode = code });
        Assert.IsType<ConflictObjectResult>(duplicate.Result);
        _db.ChangeTracker.Clear();

        var login = await Controller().Login(new LoginRequest { Username = "ANNA", Password = "password123" });
        Assert.IsType<OkObjectResult>(login.Result);
        Assert.Equal("Anna", (await _db.Users.SingleAsync(Ct)).Username);
    }
}
