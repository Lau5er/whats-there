using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.Extensions.DependencyInjection;
using WhatsThere.Api.Models;
using WhatsThere.Api.Options;
using WhatsThere.Api.Services;

namespace WhatsThere.Api.Tests.Security;

// The whole HTTP pipeline (middleware, authentication, routing), as an attacker sees it: missing or
// forged tokens, other people's households, admin endpoints, login limits and response headers.
public sealed class HttpSecurityTest : IAsyncLifetime
{
    private const string JwtKey = "http-test-signing-key-that-is-long-enough-for-hmac";
    private readonly string _dbPath = Path.Combine(Path.GetTempPath(), $"whatsthere-http-{Guid.NewGuid()}.db");
    private WebApplicationFactory<Program> _factory = null!;
    private static CancellationToken Ct => TestContext.Current.CancellationToken;

    public ValueTask InitializeAsync()
    {
        // Read by WebApplication.CreateBuilder before the factory's own settings apply.
        Environment.SetEnvironmentVariable("Jwt__Key", JwtKey);
        Environment.SetEnvironmentVariable("OpenFoodFacts__UserAgent", "WhatsThereTests/1.0 (tests@example.invalid)");
        Environment.SetEnvironmentVariable("ConnectionStrings__DefaultConnection", $"Data Source={_dbPath}");
        _factory = new WebApplicationFactory<Program>().WithWebHostBuilder(b => b.UseEnvironment("Testing"));
        return ValueTask.CompletedTask;
    }

    public async ValueTask DisposeAsync()
    {
        await _factory.DisposeAsync();
        Microsoft.Data.Sqlite.SqliteConnection.ClearAllPools();
        foreach (var f in new[] { _dbPath, _dbPath + "-wal", _dbPath + "-shm" }) File.Delete(f);
    }

    // Requests appear to come from this address (TestServer has none of its own).
    private HttpClient ClientFrom(string ip) => _factory.WithWebHostBuilder(b => b.ConfigureServices(s =>
        s.AddSingleton<IStartupFilter>(new RemoteIp(IPAddress.Parse(ip))))).CreateClient();

    private sealed class RemoteIp(IPAddress ip) : IStartupFilter
    {
        public Action<Microsoft.AspNetCore.Builder.IApplicationBuilder> Configure(Action<Microsoft.AspNetCore.Builder.IApplicationBuilder> next) => app =>
        {
            app.Use((context, nextMiddleware) =>
            {
                context.Connection.RemoteIpAddress = ip;
                return nextMiddleware(context);
            });
            next(app);
        };
    }

    private static async Task<string> TokenAsync(HttpClient client, string path, object body)
    {
        var response = await client.PostAsJsonAsync(path, body, Ct);
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        return (await response.Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("accessToken").GetString()!;
    }

    private static HttpRequestMessage Request(HttpMethod method, string path, string? token, object? body = null)
    {
        var request = new HttpRequestMessage(method, path);
        if (token != null) request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
        if (body != null) request.Content = JsonContent.Create(body);
        return request;
    }

    // anna: first user = admin, with a household; mallory: a normal user with a household of her own.
    private async Task<(HttpClient Client, string Anna, string Mallory, Guid AnnaHousehold)> SetUpAsync()
    {
        var client = ClientFrom("10.0.0.2");
        var anna = await TokenAsync(client, "/api/v1/auth/register",
            new { username = "anna", password = "password123", householdName = "Anna's home", listName = "List" });
        var me = await (await client.SendAsync(Request(HttpMethod.Get, "/api/v1/me", anna), Ct)).Content.ReadFromJsonAsync<JsonElement>(Ct);
        var household = me.GetProperty("households")[0].GetProperty("id").GetGuid();

        var created = await client.SendAsync(Request(HttpMethod.Post, "/api/v1/admin/users", anna,
            new { username = "mallory", password = "password123", isAdmin = false }), Ct);
        Assert.Equal(HttpStatusCode.OK, created.StatusCode);
        var mallory = await TokenAsync(client, "/api/v1/auth/login", new { username = "mallory", password = "password123" });
        Assert.Equal(HttpStatusCode.OK, (await client.SendAsync(Request(HttpMethod.Post, "/api/v1/households", mallory, new { name = "Mallory's" }), Ct)).StatusCode);
        return (client, anna, mallory, household);
    }

    [Fact]
    public async Task EveryResponseCarriesTheSecurityHeaders()
    {
        var response = await ClientFrom("10.0.0.2").GetAsync("/api/v1/health", Ct);
        Assert.Equal("nosniff", response.Headers.GetValues("X-Content-Type-Options").Single());
        Assert.Equal("DENY", response.Headers.GetValues("X-Frame-Options").Single());
        Assert.Equal("no-referrer", response.Headers.GetValues("Referrer-Policy").Single());
        var csp = response.Headers.GetValues("Content-Security-Policy").Single();
        Assert.Contains("script-src 'self' 'wasm-unsafe-eval'", csp);
        Assert.Contains("frame-ancestors 'none'", csp);
        Assert.DoesNotContain("unsafe-eval'", csp.Replace("wasm-unsafe-eval'", ""));
    }

    [Theory]
    [InlineData("GET", "/api/v1/me")]
    [InlineData("POST", "/api/v1/sync")]
    [InlineData("GET", "/api/v1/history")]
    [InlineData("GET", "/api/v1/products/4006381333931")]
    [InlineData("GET", "/api/v1/admin/users")]
    [InlineData("GET", "/api/v1/admin/failed-logins")]
    [InlineData("POST", "/api/v1/households")]
    [InlineData("GET", "/api/v1/panel/firmware")]
    [InlineData("GET", "/api/v1/maps/tiles/1/0/0.png")]
    [InlineData("GET", "/api/v1/geocoding/autocomplete?text=Berlin")]
    public async Task ProtectedEndpointsNeedALogin(string method, string path)
    {
        var response = await ClientFrom("10.0.0.2").SendAsync(Request(new HttpMethod(method), path, null, method == "POST" ? new { } : null), Ct);
        Assert.Equal(HttpStatusCode.Unauthorized, response.StatusCode);
    }

    [Fact]
    public async Task ForgedOrExpiredTokensAreRejected()
    {
        var (client, anna, _, _) = await SetUpAsync();
        var user = new User { Id = Guid.NewGuid(), Username = "anna" };
        string Signed(string key, int minutes) => new TokenService(Microsoft.Extensions.Options.Options.Create(new JwtOptions
        {
            Key = key, Issuer = "WhatsThere.Api", Audience = "WhatsThere.App", AccessTokenMinutes = minutes
        })).GenerateAccessToken(user).Token;

        // Issued 40 minutes ago with the right key, valid for 30.
        string Expired() => new System.IdentityModel.Tokens.Jwt.JwtSecurityTokenHandler().WriteToken(new System.IdentityModel.Tokens.Jwt.JwtSecurityToken(
            issuer: "WhatsThere.Api", audience: "WhatsThere.App",
            claims: [new System.Security.Claims.Claim("sub", user.Id.ToString())],
            notBefore: DateTime.UtcNow.AddMinutes(-40), expires: DateTime.UtcNow.AddMinutes(-10),
            signingCredentials: new Microsoft.IdentityModel.Tokens.SigningCredentials(
                new Microsoft.IdentityModel.Tokens.SymmetricSecurityKey(System.Text.Encoding.UTF8.GetBytes(JwtKey)),
                Microsoft.IdentityModel.Tokens.SecurityAlgorithms.HmacSha256)));
        var parts = anna.Split('.');
        var header = Convert.ToBase64String("""{"alg":"none","typ":"JWT"}"""u8.ToArray()).TrimEnd('=').Replace('+', '-').Replace('/', '_');
        var forged = new[]
        {
            anna[..^2] + (anna[^2] == 'A' ? "BB" : "AA"),          // signature changed
            $"{header}.{parts[1]}.",                                 // "alg": "none"
            Signed("a-completely-different-key-of-enough-length!!", 30), // someone else's key
            Expired()                                                // right key, but expired
        };
        foreach (var token in forged)
            Assert.Equal(HttpStatusCode.Unauthorized, (await client.SendAsync(Request(HttpMethod.Get, "/api/v1/me", token), Ct)).StatusCode);
        Assert.Equal(HttpStatusCode.OK, (await client.SendAsync(Request(HttpMethod.Get, "/api/v1/me", anna), Ct)).StatusCode);
    }

    [Fact]
    public async Task OnlyAdminsReachTheAdminEndpoints()
    {
        var (client, anna, mallory, _) = await SetUpAsync();
        foreach (var path in new[] { "/api/v1/admin/users", "/api/v1/admin/households", "/api/v1/admin/failed-logins" })
        {
            Assert.Equal(HttpStatusCode.Forbidden, (await client.SendAsync(Request(HttpMethod.Get, path, mallory), Ct)).StatusCode);
            Assert.Equal(HttpStatusCode.OK, (await client.SendAsync(Request(HttpMethod.Get, path, anna), Ct)).StatusCode);
        }
        var makeAdmin = await client.SendAsync(Request(HttpMethod.Post, "/api/v1/admin/users", mallory,
            new { username = "eve", password = "password123", isAdmin = true }), Ct);
        Assert.Equal(HttpStatusCode.Forbidden, makeAdmin.StatusCode);
    }

    [Fact]
    public async Task AdminsCanGiveAndTakeTheRoleButNotTheirOwn()
    {
        var (client, anna, mallory, _) = await SetUpAsync();
        async Task<Guid> IdOf(string token) =>
            (await (await client.SendAsync(Request(HttpMethod.Get, "/api/v1/me", token), Ct)).Content.ReadFromJsonAsync<JsonElement>(Ct))
                .GetProperty("id").GetGuid();
        var annaId = await IdOf(anna);
        var malloryId = await IdOf(mallory);
        Task<HttpResponseMessage> SetAdmin(string token, Guid user, bool isAdmin) =>
            client.SendAsync(Request(HttpMethod.Put, $"/api/v1/admin/users/{user}/admin", token, new { isAdmin }), Ct);
        Task<HttpResponseMessage> ListUsers(string token) => client.SendAsync(Request(HttpMethod.Get, "/api/v1/admin/users", token), Ct);

        // Not an admin: cannot promote anyone, least of all yourself.
        Assert.Equal(HttpStatusCode.Forbidden, (await SetAdmin(mallory, malloryId, true)).StatusCode);
        // Promoted: the same token reaches the admin endpoints at once.
        Assert.Equal(HttpStatusCode.NoContent, (await SetAdmin(anna, malloryId, true)).StatusCode);
        Assert.Equal(HttpStatusCode.OK, (await ListUsers(mallory)).StatusCode);
        // Nobody changes their own role, so the last admin cannot lock everyone out.
        Assert.Equal(HttpStatusCode.BadRequest, (await SetAdmin(anna, annaId, false)).StatusCode);
        // Demoted: locked out with the next request, not when the token expires.
        Assert.Equal(HttpStatusCode.NoContent, (await SetAdmin(anna, malloryId, false)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await ListUsers(mallory)).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await SetAdmin(anna, Guid.NewGuid(), true)).StatusCode);
    }

    [Fact]
    public async Task APanelNeverBecomesAnAdmin()
    {
        var fresh = ClientFrom("10.0.0.3");
        object Panel(string? inviteCode) => new { username = "Panel-ABC234", password = "password123", inviteCode, isPanel = true };
        // Not even as the first user of a fresh server.
        Assert.Equal(HttpStatusCode.BadRequest, (await fresh.PostAsJsonAsync("/api/v1/auth/register", Panel(null), Ct)).StatusCode);

        var (client, anna, _, household) = await SetUpAsync();
        var invite = await (await client.SendAsync(Request(HttpMethod.Post, $"/api/v1/households/{household}/invites", anna, new { }), Ct))
            .Content.ReadFromJsonAsync<JsonElement>(Ct);
        var panel = await TokenAsync(client, "/api/v1/auth/register", Panel(invite.GetProperty("code").GetString()));
        var users = await (await client.SendAsync(Request(HttpMethod.Get, "/api/v1/admin/users", anna), Ct)).Content.ReadFromJsonAsync<JsonElement>(Ct);
        var listed = users.EnumerateArray().Single(u => u.GetProperty("isPanel").GetBoolean());
        Assert.Equal("Panel-ABC234", listed.GetProperty("username").GetString());

        var promoted = await client.SendAsync(Request(HttpMethod.Put, $"/api/v1/admin/users/{listed.GetProperty("id").GetGuid()}/admin", anna, new { isAdmin = true }), Ct);
        Assert.Equal(HttpStatusCode.BadRequest, promoted.StatusCode);
        Assert.Equal("panel_cannot_be_admin", (await promoted.Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("code").GetString());
        Assert.Equal(HttpStatusCode.Forbidden, (await client.SendAsync(Request(HttpMethod.Get, "/api/v1/admin/users", panel), Ct)).StatusCode);
    }

    [Fact]
    public async Task OnlyPanelsGetTheFirmware()
    {
        var (client, anna, _, household) = await SetUpAsync();
        var invite = await (await client.SendAsync(Request(HttpMethod.Post, $"/api/v1/households/{household}/invites", anna, new { }), Ct))
            .Content.ReadFromJsonAsync<JsonElement>(Ct);
        var panel = await TokenAsync(client, "/api/v1/auth/register",
            new { username = "Panel-ABC234", password = "password123", inviteCode = invite.GetProperty("code").GetString(), isPanel = true });
        Task<HttpResponseMessage> Get(HttpClient c, string token) => c.SendAsync(Request(HttpMethod.Get, "/api/v1/panel/firmware", token), Ct);

        Assert.Equal(HttpStatusCode.Forbidden, (await Get(client, anna)).StatusCode);
        // A server built without one.
        Assert.Equal(HttpStatusCode.NotFound, (await Get(client, panel)).StatusCode);

        var file = Path.GetTempFileName();
        try
        {
            await File.WriteAllBytesAsync(file, [0xE9, 1, 2, 3], Ct);
            var withFirmware = _factory.WithWebHostBuilder(b => b.UseSetting("Panel:Firmware", file)).CreateClient();
            Assert.Equal(HttpStatusCode.Forbidden, (await Get(withFirmware, anna)).StatusCode);
            Assert.Equal([0xE9, 1, 2, 3], await (await Get(withFirmware, panel)).Content.ReadAsByteArrayAsync(Ct));
        }
        finally
        {
            File.Delete(file);
        }
    }

    [Fact]
    public async Task GuessingTheCurrentPasswordIsLimited()
    {
        var client = ClientFrom("203.0.113.9");
        var anna = await TokenAsync(client, "/api/v1/auth/register",
            new { username = "anna", password = "password123", householdName = "Home", listName = "List" });
        var statuses = new List<HttpStatusCode>();
        for (var i = 0; i < 11; i++)
            statuses.Add((await client.SendAsync(Request(HttpMethod.Post, "/api/v1/me/password", anna,
                new { currentPassword = $"guess-{i}", newPassword = "new-password-1" }), Ct)).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, statuses[0]);
        Assert.Equal(HttpStatusCode.TooManyRequests, statuses[^1]);
    }

    [Fact]
    public async Task ErrorsCarryACodeTheAppsTranslate()
    {
        var client = ClientFrom("10.0.0.8");
        var anna = await TokenAsync(client, "/api/v1/auth/register", new { username = "anna", password = "password123", householdName = "Home", listName = "List" });
        var wrong = await client.SendAsync(Request(HttpMethod.Post, "/api/v1/me/password", anna,
            new { currentPassword = "not-my-password", newPassword = "new-password-1" }), Ct);
        Assert.Equal("current_password_wrong", (await wrong.Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("code").GetString());
        var me = await (await client.SendAsync(Request(HttpMethod.Get, "/api/v1/me", anna), Ct)).Content.ReadFromJsonAsync<JsonElement>(Ct);
        var invite = await (await client.SendAsync(Request(HttpMethod.Post,
            $"/api/v1/households/{me.GetProperty("households")[0].GetProperty("id").GetGuid()}/invites", anna, new { expiresInHours = 1 }), Ct)).Content.ReadFromJsonAsync<JsonElement>(Ct);
        var taken = await client.PostAsJsonAsync("/api/v1/auth/register",
            new { username = "anna", password = "password123", inviteCode = invite.GetProperty("code").GetString() }, Ct);
        Assert.Equal(HttpStatusCode.Conflict, taken.StatusCode);
        Assert.Equal("username_taken", (await taken.Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("code").GetString());
    }

    [Theory]
    [InlineData(5000, HttpStatusCode.OK)]
    [InlineData(5001, HttpStatusCode.BadRequest)]
    public async Task OneSyncRequestCannotBlockTheServerForLong(int ops, HttpStatusCode expected)
    {
        var (client, anna, _, household) = await SetUpAsync();
        var pantryItemOps = Enumerable.Range(0, ops).Select(i => new
        {
            opId = Guid.NewGuid(), id = Guid.NewGuid(), fields = new[] { "householdId", "name" }, householdId = household, name = $"Item {i}", quantityDelta = 1
        });
        var response = await client.SendAsync(Request(HttpMethod.Post, "/api/v1/sync", anna, new { cursor = 0, pantryItemOps }), Ct);
        Assert.Equal(expected, response.StatusCode);
        if (expected == HttpStatusCode.OK)
            Assert.Equal(ops, (await response.Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("pantryItems").GetArrayLength());
    }

    // Requests that really overlap: each has its own connection to the database file.
    [Fact]
    public async Task ParallelGuessesDoNotSlipPastTheLock()
    {
        await SetUpAsync();
        var statuses = await Task.WhenAll(Enumerable.Range(1, 15).Select(async i =>
            (await ClientFrom($"203.0.113.{i}").PostAsJsonAsync("/api/v1/auth/login", new { username = "anna", password = "wrong" }, Ct)).StatusCode));
        Assert.Equal(FailedLogins.MaxFailures, statuses.Count(s => s == HttpStatusCode.Unauthorized));
        Assert.Equal(15 - FailedLogins.MaxFailures, statuses.Count(s => s == HttpStatusCode.TooManyRequests));
    }

    [Fact]
    public async Task ParallelRefreshesLeaveOneLiveToken()
    {
        var (client, _, _, _) = await SetUpAsync();
        var login = await (await client.PostAsJsonAsync("/api/v1/auth/login", new { username = "anna", password = "password123" }, Ct)).Content.ReadFromJsonAsync<JsonElement>(Ct);
        using var scope = _factory.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<WhatsThere.Api.Data.AppDbContext>();
        var before = db.RefreshTokens.Count(t => !t.IsRevoked);

        await Task.WhenAll(Enumerable.Range(0, 8).Select(_ =>
            client.PostAsJsonAsync("/api/v1/auth/refresh", new { refreshToken = login.GetProperty("refreshToken").GetString() }, Ct)));

        Assert.Equal(before, db.RefreshTokens.Count(t => !t.IsRevoked));
    }

    [Fact]
    public async Task GuessingTheCurrentPasswordFromManyAddressesIsLimited()
    {
        var (_, anna, _, _) = await SetUpAsync();
        async Task<HttpStatusCode> Change(int i, string current) => (await ClientFrom($"203.0.113.{i}").SendAsync(
            Request(HttpMethod.Post, "/api/v1/me/password", anna, new { currentPassword = current, newPassword = "new-password123" }), Ct)).StatusCode;

        for (var i = 1; i <= FailedLogins.MaxFailures; i++) Assert.Equal(HttpStatusCode.BadRequest, await Change(i, "wrong-guess"));
        Assert.Equal(HttpStatusCode.TooManyRequests, await Change(99, "password123"));
    }

    [Fact]
    public async Task RemovedMembersLoseTheirSharedListsAndInvites()
    {
        var (client, anna, mallory, household) = await SetUpAsync();
        async Task<JsonElement> Json(HttpRequestMessage request)
        {
            var response = await client.SendAsync(request, Ct);
            Assert.True(response.IsSuccessStatusCode, await response.Content.ReadAsStringAsync(Ct));
            return await response.Content.ReadFromJsonAsync<JsonElement>(Ct);
        }
        async Task<string> Invite(string token) =>
            (await Json(Request(HttpMethod.Post, $"/api/v1/households/{household}/invites", token, new { expiresInHours = 720 }))).GetProperty("code").GetString()!;

        await Json(Request(HttpMethod.Post, "/api/v1/households/join", mallory, new { code = await Invite(anna) }));
        var saved = await Invite(mallory);
        var malloryId = (await Json(Request(HttpMethod.Get, "/api/v1/me", mallory))).GetProperty("id").GetGuid();
        var listId = Guid.NewGuid();
        using (var scope = _factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<WhatsThere.Api.Data.AppDbContext>();
            db.ShoppingLists.Add(new ShoppingList { Id = listId, Name = "Hers", OwnerUserId = malloryId, HouseholdId = household });
            await db.SaveChangesAsync(Ct);
        }

        Assert.Equal(HttpStatusCode.NoContent,
            (await client.SendAsync(Request(HttpMethod.Delete, $"/api/v1/households/{household}/members/{malloryId}", anna), Ct)).StatusCode);

        Assert.Equal(HttpStatusCode.BadRequest,
            (await client.SendAsync(Request(HttpMethod.Post, "/api/v1/households/join", mallory, new { code = saved }), Ct)).StatusCode);
        async Task<bool> Sees(string token) => (await Json(Request(HttpMethod.Post, "/api/v1/sync", token, new { cursor = 0 })))
            .GetProperty("shoppingListIds").EnumerateArray().Any(id => id.GetGuid() == listId);
        Assert.False(await Sees(mallory));
        Assert.True(await Sees(anna)); // stays with the household
    }

    [Theory]
    [InlineData("2001:db8:1:2::1", "2001:db8:1:2:ffff::9", true)]
    [InlineData("2001:db8:1:2::1", "2001:db8:1:3::1", false)]
    [InlineData("::ffff:203.0.113.1", "203.0.113.1", true)]
    [InlineData("203.0.113.1", "203.0.113.2", false)]
    public void AnIPv6NetworkCountsAsOneClient(string a, string b, bool same) =>
        Assert.Equal(same, ClientAddress.RateLimitKey(IPAddress.Parse(a)) == ClientAddress.RateLimitKey(IPAddress.Parse(b)));

    [Fact]
    public async Task SigningOutEverywhereEndsEverySessionAtOnce()
    {
        var client = ClientFrom("10.0.0.7");
        await TokenAsync(client, "/api/v1/auth/register", new { username = "anna", password = "password123", householdName = "Home", listName = "List" });
        async Task<(string Access, string Refresh)> SignIn()
        {
            var body = await (await client.PostAsJsonAsync("/api/v1/auth/login", new { username = "anna", password = "password123" }, Ct))
                .Content.ReadFromJsonAsync<JsonElement>(Ct);
            return (body.GetProperty("accessToken").GetString()!, body.GetProperty("refreshToken").GetString()!);
        }
        var phone = await SignIn();
        var laptop = await SignIn();
        await Task.Delay(1100, Ct); // tokens count by whole seconds, as their "not before" does
        Task<HttpStatusCode> Me(string token) =>
            client.SendAsync(Request(HttpMethod.Get, "/api/v1/me", token), Ct).ContinueWith(t => t.Result.StatusCode);

        Assert.Equal(HttpStatusCode.NoContent, (await client.SendAsync(Request(HttpMethod.Post, "/api/v1/me/sign-out-everywhere", phone.Access), Ct)).StatusCode);

        // Not only the refresh tokens: the other device's access token stops working right away.
        Assert.Equal(HttpStatusCode.Unauthorized, await Me(phone.Access));
        Assert.Equal(HttpStatusCode.Unauthorized, await Me(laptop.Access));
        Assert.Equal(HttpStatusCode.Unauthorized, (await client.PostAsJsonAsync("/api/v1/auth/refresh", new { refreshToken = laptop.Refresh }, Ct)).StatusCode);
        // Signing in again works at once.
        Assert.Equal(HttpStatusCode.OK, await Me((await SignIn()).Access));
    }

    [Fact]
    public async Task OtherPeoplesHouseholdsAreOffLimits()
    {
        var (client, anna, mallory, annas) = await SetUpAsync();
        var annaId = (await (await client.SendAsync(Request(HttpMethod.Get, "/api/v1/me", anna), Ct)).Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("id").GetString();
        var attempts = new[]
        {
            Request(HttpMethod.Patch, $"/api/v1/households/{annas}", mallory, new { name = "Taken over" }),
            Request(HttpMethod.Post, $"/api/v1/households/{annas}/invites", mallory, new { }),
            Request(HttpMethod.Delete, $"/api/v1/households/{annas}/members/{annaId}", mallory),
            Request(HttpMethod.Put, $"/api/v1/households/{annas}/restock-list", mallory, new { listId = (Guid?)null })
        };
        foreach (var attempt in attempts)
        {
            var status = (await client.SendAsync(attempt, Ct)).StatusCode;
            Assert.True(status is HttpStatusCode.Forbidden or HttpStatusCode.NotFound, $"{attempt.Method} {attempt.RequestUri}: {status}");
        }
        var me = await (await client.SendAsync(Request(HttpMethod.Get, "/api/v1/me", anna), Ct)).Content.ReadFromJsonAsync<JsonElement>(Ct);
        Assert.Equal("Anna's home", me.GetProperty("households")[0].GetProperty("name").GetString());
        Assert.Single(me.GetProperty("households")[0].GetProperty("members").EnumerateArray());
    }

    [Fact]
    public async Task DeletedUsersCannotKeepUsingTheirToken()
    {
        var (client, anna, mallory, _) = await SetUpAsync();
        var malloryId = (await (await client.SendAsync(Request(HttpMethod.Get, "/api/v1/me", mallory), Ct)).Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("id").GetString();
        Assert.Equal(HttpStatusCode.NoContent, (await client.SendAsync(Request(HttpMethod.Delete, $"/api/v1/admin/users/{malloryId}", anna), Ct)).StatusCode);

        foreach (var request in new[] { Request(HttpMethod.Get, "/api/v1/me", mallory), Request(HttpMethod.Post, "/api/v1/sync", mallory, new { cursor = 0 }) })
        {
            var status = (await client.SendAsync(request, Ct)).StatusCode;
            Assert.True(status is HttpStatusCode.Unauthorized or HttpStatusCode.Forbidden or HttpStatusCode.NotFound, $"{request.RequestUri}: {status}");
        }
    }

    [Fact]
    public async Task ForgedForwardedForDoesNotDodgeTheLoginLimit()
    {
        // From the internet: X-Forwarded-For is ignored, so after 10 attempts this address is limited.
        var direct = ClientFrom("203.0.113.5");
        var responses = new List<HttpResponseMessage>();
        for (var i = 0; i < 11; i++)
        {
            var request = Request(HttpMethod.Post, "/api/v1/auth/login", null, new { username = $"guess{i}", password = "wrong-password" });
            request.Headers.Add("X-Forwarded-For", $"198.51.100.{i}");
            responses.Add(await direct.SendAsync(request, Ct));
        }
        Assert.Equal(HttpStatusCode.TooManyRequests, responses[^1].StatusCode);
        // The app shows when to try again.
        Assert.InRange(responses[^1].Headers.RetryAfter?.Delta?.TotalSeconds ?? -1, 1, 60);

        // Through a proxy on the private network: each forwarded client has its own limit.
        var proxy = ClientFrom("172.17.0.1");
        for (var i = 0; i < 11; i++)
        {
            var request = Request(HttpMethod.Post, "/api/v1/auth/login", null, new { username = $"other{i}", password = "wrong-password" });
            request.Headers.Add("X-Forwarded-For", $"198.51.100.{100 + i}");
            Assert.Equal(HttpStatusCode.Unauthorized, (await proxy.SendAsync(request, Ct)).StatusCode);
        }
    }

    private static readonly byte[] Jpeg = [0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00];

    private static HttpRequestMessage Upload(Guid household, string token, byte[] data, string type = "image/jpeg")
    {
        var request = Request(HttpMethod.Post, $"/api/v1/households/{household}/photos", token);
        request.Content = new ByteArrayContent(data);
        request.Content.Headers.ContentType = new MediaTypeHeaderValue(type);
        return request;
    }

    private static async Task<JsonElement> SyncAsync(HttpClient client, string token, object pantryOp) =>
        await (await client.SendAsync(Request(HttpMethod.Post, "/api/v1/sync", token, new { cursor = 0, pantryItemOps = new[] { pantryOp } }), Ct))
            .Content.ReadFromJsonAsync<JsonElement>(Ct);

    [Fact]
    public async Task PhotosAreForTheirHouseholdOnly()
    {
        var (client, anna, mallory, household) = await SetUpAsync();
        Assert.Equal(HttpStatusCode.NotFound, (await client.SendAsync(Upload(household, mallory, Jpeg), Ct)).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await client.SendAsync(Upload(household, anna, "<svg/>"u8.ToArray(), "image/svg+xml"), Ct)).StatusCode);

        var uploaded = await client.SendAsync(Upload(household, anna, Jpeg), Ct);
        Assert.Equal(HttpStatusCode.Created, uploaded.StatusCode);
        var url = (await uploaded.Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("url").GetString()!;

        var shown = await client.SendAsync(Request(HttpMethod.Get, url, anna), Ct);
        Assert.Equal("image/jpeg", shown.Content.Headers.ContentType?.MediaType);
        Assert.Equal(Jpeg, await shown.Content.ReadAsByteArrayAsync(Ct));
        Assert.Equal(HttpStatusCode.NotFound, (await client.SendAsync(Request(HttpMethod.Get, url, mallory), Ct)).StatusCode);
        Assert.Equal(HttpStatusCode.Unauthorized, (await client.SendAsync(Request(HttpMethod.Get, url, null), Ct)).StatusCode);

        // Mallory cannot borrow it for an item of her own household by its URL.
        var me = await (await client.SendAsync(Request(HttpMethod.Get, "/api/v1/me", mallory), Ct)).Content.ReadFromJsonAsync<JsonElement>(Ct);
        var malloryHousehold = me.GetProperty("households")[0].GetProperty("id").GetGuid();
        var borrowed = await SyncAsync(client, mallory, new { opId = Guid.NewGuid(), id = Guid.NewGuid(), householdId = malloryHousehold,
            name = "Stolen", imageUrl = url, fields = new[] { "householdId", "name", "imageUrl" } });
        Assert.Equal(1, borrowed.GetProperty("rejectedOpIds").GetArrayLength());

        // On Anna's item it sticks; removing it from the item deletes the photo.
        var item = Guid.NewGuid();
        var added = await SyncAsync(client, anna, new { opId = Guid.NewGuid(), id = item, householdId = household,
            name = "Screws M4", imageUrl = url, fields = new[] { "householdId", "name", "imageUrl" } });
        Assert.Equal(0, added.GetProperty("rejectedOpIds").GetArrayLength());
        Assert.Contains(added.GetProperty("pantryItems").EnumerateArray(), p => p.GetProperty("imageUrl").GetString() == url);
        await SyncAsync(client, anna, new { opId = Guid.NewGuid(), id = item, imageUrl = (string?)null, fields = new[] { "imageUrl" } });
        Assert.Equal(HttpStatusCode.NotFound, (await client.SendAsync(Request(HttpMethod.Get, url, anna), Ct)).StatusCode);
    }
}
