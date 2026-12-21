using Microsoft.EntityFrameworkCore;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Services;

namespace WhatsThere.Api;

// dotnet WhatsThere.Api.dll create-user <username> [--admin] [--household "<name>"]
// The password is read from WHATSTHERE_PASSWORD or prompted for.
public static class Cli
{
    public static async Task<int> CreateUserAsync(IServiceProvider services, string[] args)
    {
        if (args.Length < 1 || args[0].StartsWith("--"))
        {
            Console.Error.WriteLine("Usage: create-user <username> [--admin] [--household \"<name>\"]");
            return 2;
        }

        var username = args[0];
        var isAdmin = args.Contains("--admin");
        var householdIndex = Array.IndexOf(args, "--household");
        var householdName = householdIndex >= 0 && householdIndex + 1 < args.Length ? args[householdIndex + 1] : null;
        var password = Environment.GetEnvironmentVariable("WHATSTHERE_PASSWORD") ?? ReadPassword();

        using var scope = services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<AppDbContext>();
        if (Users.Validate(username, password) is { } error)
        {
            Console.Error.WriteLine(error);
            return 1;
        }
        if (await Users.ExistsAsync(db, username, default))
        {
            Console.Error.WriteLine($"User '{username}' already exists.");
            return 1;
        }

        await using var tx = await db.Database.BeginTransactionAsync();
        var user = Users.Add(db, username, password, isAdmin);
        if (householdName is not null)
        {
            var household = new Household { Id = Guid.NewGuid(), Name = householdName, CreatedAt = user.CreatedAt };
            db.Households.Add(household);
            await Invites.AddMemberAsync(db, household.Id, user.Id, user.CreatedAt, default);
        }
        await db.SaveChangesAsync();
        await tx.CommitAsync();

        Console.WriteLine($"Created {(isAdmin ? "admin" : "user")} '{username}'"
            + (householdName is null ? "." : $" in new household '{householdName}'."));
        return 0;
    }

    private static string ReadPassword()
    {
        Console.Write("Password: ");
        if (Console.IsInputRedirected)
            return Console.ReadLine() ?? string.Empty;

        var password = new System.Text.StringBuilder();
        while (Console.ReadKey(intercept: true) is var key && key.Key != ConsoleKey.Enter)
        {
            if (key.Key == ConsoleKey.Backspace && password.Length > 0)
                password.Length--;
            else if (!char.IsControl(key.KeyChar))
                password.Append(key.KeyChar);
        }
        Console.WriteLine();
        return password.ToString();
    }
}
