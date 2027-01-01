using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;
using WhatsThere.Api.Data;

namespace WhatsThere.Api.Tests.Services;

public sealed class PanelUsersMigrationTest
{
    [Fact]
    public async Task PanelsSetUpBeforeTheColumnAreMarkedAndLoseTheAdminRole()
    {
        var ct = TestContext.Current.CancellationToken;
        await using var connection = new SqliteConnection("Data Source=:memory:");
        await connection.OpenAsync(ct);
        await using var db = new AppDbContext(new DbContextOptionsBuilder<AppDbContext>().UseSqlite(connection).Options);
        var migrations = db.Database.GetMigrations().ToList();
        var before = migrations[migrations.FindIndex(m => m.EndsWith("_PanelUsers")) - 1];
        await db.GetService<IMigrator>().MigrateAsync(before, ct);
        foreach (var name in new[] { "Panel-KPTG8Y", "Panel-anna", "anna" })
            await db.Database.ExecuteSqlAsync(
                $"INSERT INTO Users (Id, Username, PasswordHash, IsAdmin, CreatedAt) VALUES ({Guid.NewGuid()}, {name}, 'x', 1, '2027-01-01')", ct);

        await db.Database.MigrateAsync(ct);

        var users = await db.Users.ToDictionaryAsync(u => u.Username, ct);
        Assert.True(users["Panel-KPTG8Y"] is { IsPanel: true, IsAdmin: false });
        Assert.True(users["Panel-anna"] is { IsPanel: false, IsAdmin: true });
        Assert.True(users["anna"] is { IsPanel: false, IsAdmin: true });
    }
}
