using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Controllers;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Services;

namespace WhatsThere.Api.Tests.Controllers;

public sealed class FailedLoginsTest : IAsyncLifetime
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

    [Fact]
    public async Task OldEntriesAreDeletedWhenANewOneIsRecorded()
    {
        var now = DateTime.UtcNow;
        _db.FailedLogins.Add(new FailedLogin { Id = Guid.NewGuid(), Username = "old", At = now.AddDays(-31) });
        _db.FailedLogins.Add(new FailedLogin { Id = Guid.NewGuid(), Username = "recent", At = now.AddDays(-29) });
        await _db.SaveChangesAsync(Ct);

        await FailedLogins.RecordAsync(_db, FailedLogins.Key("  New  "), "203.0.113.7", knownUser: false, blocked: false, now, Ct);

        Assert.Equal(["new", "recent"], await _db.FailedLogins.Select(f => f.Username).OrderBy(u => u).ToListAsync(Ct));
    }

    [Fact]
    public async Task LockEndsWhenFewerThanFiveRecentFailuresRemain()
    {
        var now = DateTime.UtcNow;
        void Fail(string name, int minutesAgo, bool blocked = false) =>
            _db.FailedLogins.Add(new FailedLogin { Id = Guid.NewGuid(), Username = name, At = now.AddMinutes(-minutesAgo), Blocked = blocked });
        // anna: six failures 14..9 minutes ago; the lock lasts until the second oldest leaves the window.
        foreach (var m in new[] { 14, 13, 12, 11, 10, 9 }) Fail("anna", m);
        Fail("anna", 1, blocked: true); // tried again while locked: does not extend the lock
        // ben: only four recent failures (a fifth is too old), so not locked.
        foreach (var m in new[] { 20, 4, 3, 2, 1 }) Fail("ben", m);
        await _db.SaveChangesAsync(Ct);

        var locked = await FailedLogins.LockedUntilAsync(_db, now, Ct);

        Assert.Equal(["anna"], locked.Keys);
        Assert.Equal(now.AddMinutes(-13) + FailedLogins.Window, locked["anna"], TimeSpan.FromSeconds(1));
        Assert.True(await FailedLogins.IsLockedAsync(_db, "anna", now, Ct));
        Assert.False(await FailedLogins.IsLockedAsync(_db, "anna", locked["anna"].AddSeconds(1), Ct)); // and really free then
    }

    [Fact]
    public void OnlyPossibleUsernamesAreKept()
    {
        Assert.Equal("anna", FailedLogins.Key("  Anna "));
        Assert.Equal("", FailedLogins.Key("my secret pass!")); // a password typed into the name field
        Assert.Equal("", FailedLogins.Key(new string('a', 200)));
    }

    [Fact]
    public async Task AdminListIsNewestFirstWithUtcTimes()
    {
        var now = DateTime.UtcNow;
        await FailedLogins.RecordAsync(_db, "first", "203.0.113.7", knownUser: true, blocked: false, now.AddMinutes(-2), Ct);
        await FailedLogins.RecordAsync(_db, "second", null, knownUser: false, blocked: true, now, Ct);

        var controller = new AdminController(_db, Microsoft.Extensions.Logging.Abstractions.NullLogger<AdminController>.Instance) { ControllerContext = new ControllerContext { HttpContext = new DefaultHttpContext() } };
        var list = Assert.IsType<OkObjectResult>((await controller.ListFailedLogins()).Result).Value as IEnumerable<WhatsThere.Generated.FailedLoginDto>;

        Assert.Equal(["second", "first"], list!.Select(f => f.Username));
        Assert.True(list!.First().Blocked);
        Assert.Equal(TimeSpan.Zero, list!.First().At.Offset);
    }
}
