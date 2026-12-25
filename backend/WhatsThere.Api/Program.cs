using System.Globalization;
using System.Text;
using System.Threading.RateLimiting;
using Microsoft.AspNetCore.HttpOverrides;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.EntityFrameworkCore;
using Microsoft.IdentityModel.Tokens;
using WhatsThere.Api;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Options;
using WhatsThere.Api.Services;
using WhatsThere.Api.Services.Products;
using WhatsThere.Api.Services.Sync;

var isCli = args is ["create-user", ..] or ["backup", ..] or ["unlock-user", ..];
var builder = WebApplication.CreateBuilder(isCli ? [] : args);

// Add services to the container.
// Learn more about configuring OpenAPI at https://aka.ms/aspnet/openapi
builder.Services.AddOpenApi();
builder.Services.AddHttpClient();

var jwtSection = builder.Configuration.GetSection(JwtOptions.SectionName);
var jwtOptions = jwtSection.Get<JwtOptions>() ?? new JwtOptions();
if (string.IsNullOrWhiteSpace(jwtOptions.Key) || jwtOptions.Key.Length < 32)
    throw new InvalidOperationException("Jwt:Key must be set and at least 32 characters long.");

if (string.IsNullOrWhiteSpace(builder.Configuration["OpenFoodFacts:UserAgent"]))
    throw new InvalidOperationException(
        "OpenFoodFacts:UserAgent must be set with your own contact, e.g. \"WhatsThere/1.0 (you@example.com)\".");

builder.Services.Configure<JwtOptions>(jwtSection);
builder.Services.Configure<OpenFoodFactsOptions>(
    builder.Configuration.GetSection(OpenFoodFactsOptions.SectionName));
builder.Services.Configure<GeoapifyOptions>(
    builder.Configuration.GetSection(GeoapifyOptions.SectionName));

builder.Services.AddDbContext<AppDbContext>(options =>
    options.UseSqlite(builder.Configuration.GetConnectionString("DefaultConnection")));

builder.Services.AddScoped<TokenService>();
builder.Services.AddScoped<SyncService>();
builder.Services.AddScoped<IProductLookupStrategy, CachedProductLookupStrategy>();
builder.Services.AddScoped<IProductLookupStrategy, OpenFoodFactsProductLookupStrategy>();

builder.Services.AddAuthentication(JwtBearerDefaults.AuthenticationScheme)
    .AddJwtBearer(options =>
    {
        // A valid signature is not enough: the user may have been deleted since the token was issued.
        options.Events = new Microsoft.AspNetCore.Authentication.JwtBearer.JwtBearerEvents
        {
            OnTokenValidated = async context =>
            {
                var userId = context.Principal?.GetUserId();
                var db = context.HttpContext.RequestServices.GetRequiredService<AppDbContext>();
                var user = userId is null ? null : await db.Users.AsNoTracking().Where(u => u.Id == userId)
                    .Select(u => new { u.SignedOutEverywhereAt }).SingleOrDefaultAsync(context.HttpContext.RequestAborted);
                if (user is null)
                    context.Fail("The user no longer exists.");
                else if (user.SignedOutEverywhereAt is { } signedOut && context.SecurityToken.ValidFrom < signedOut)
                    context.Fail("Signed out everywhere after this token was issued.");
            }
        };
        options.TokenValidationParameters = new TokenValidationParameters
        {
            ValidateIssuer = true,
            ValidIssuer = jwtOptions.Issuer,
            ValidateAudience = true,
            ValidAudience = jwtOptions.Audience,
            ValidateLifetime = true,
            ValidateIssuerSigningKey = true,
            IssuerSigningKey = new SymmetricSecurityKey(Encoding.UTF8.GetBytes(jwtOptions.Key)),
            ClockSkew = TimeSpan.FromSeconds(30)
        };
    });

builder.Services.AddAuthorization();

// Login, registration and invite codes: slow down password and code guessing per client IP.
builder.Services.AddRateLimiter(options =>
{
    options.RejectionStatusCode = StatusCodes.Status429TooManyRequests;
    options.OnRejected = (context, _) =>
    {
        if (context.Lease.TryGetMetadata(MetadataName.RetryAfter, out var retryAfter))
            context.HttpContext.Response.Headers.RetryAfter = ((int)Math.Ceiling(retryAfter.TotalSeconds)).ToString(CultureInfo.InvariantCulture);
        return ValueTask.CompletedTask;
    };
    options.AddPolicy("auth", context => RateLimitPartition.GetFixedWindowLimiter(
        context.Connection.RemoteIpAddress?.ToString() ?? "unknown",
        _ => new FixedWindowRateLimiterOptions { PermitLimit = 10, Window = TimeSpan.FromMinutes(1) }));
});

// Behind a reverse proxy the client IP and scheme come from X-Forwarded-* headers. Only proxies on
// private networks are believed (host, Docker networks, LAN): a client reaching the port directly from
// the internet could otherwise send any X-Forwarded-For and dodge the per-IP login limit.
builder.Services.Configure<ForwardedHeadersOptions>(options =>
{
    options.ForwardedHeaders = ForwardedHeaders.XForwardedFor | ForwardedHeaders.XForwardedProto;
    options.KnownIPNetworks.Clear();
    options.KnownProxies.Clear();
    foreach (var network in new[] { "127.0.0.0/8", "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "::1/128", "fc00::/7" })
        options.KnownIPNetworks.Add(System.Net.IPNetwork.Parse(network));
});
builder.Services.AddControllers().AddJsonOptions(options =>
{
    options.JsonSerializerOptions.Converters.Add(
        new System.Text.Json.Serialization.JsonStringEnumConverter(
            System.Text.Json.JsonNamingPolicy.CamelCase
        )
    );
});

var app = builder.Build();

using (var scope = app.Services.CreateScope())
{
    var db = scope.ServiceProvider.GetRequiredService<AppDbContext>();
    EnsureDataFolderWritable(db.Database.GetConnectionString()!);
    db.Database.Migrate();
}

if (isCli)
    return args[0] switch
    {
        "backup" => await Cli.BackupAsync(app.Services, args[1..]),
        "unlock-user" => await Cli.UnlockUserAsync(app.Services, args[1..]),
        _ => await Cli.CreateUserAsync(app.Services, args[1..])
    };

// Configure the HTTP request pipeline.
if (app.Environment.IsDevelopment())
{
    app.MapOpenApi();

    using var scope = app.Services.CreateScope();
    var db = scope.ServiceProvider.GetRequiredService<AppDbContext>();
    var seedUsername = app.Configuration["Seed:Username"];
    var seedPassword = app.Configuration["Seed:Password"];
    if (!string.IsNullOrEmpty(seedUsername) && !string.IsNullOrEmpty(seedPassword))
    {
        // Dev only: the seeded user's password always matches Seed:Password.
        var seedUser = db.Users.FirstOrDefault(u => u.Username == seedUsername);
        if (seedUser is null)
        {
            using var tx = db.Database.BeginTransaction();
            seedUser = Users.Add(db, seedUsername, seedPassword, isAdmin: true);
            var household = new Household { Id = Guid.NewGuid(), Name = "Demo", CreatedAt = seedUser.CreatedAt };
            db.Households.Add(household);
            await Invites.AddMemberAsync(db, household.Id, seedUser.Id, seedUser.CreatedAt, default);
            db.SaveChanges();
            tx.Commit();
        }
        else
        {
            seedUser.PasswordHash = BCrypt.Net.BCrypt.HashPassword(seedPassword);
            seedUser.IsAdmin = true;
        }
        db.SaveChanges();
    }
}

app.UseForwardedHeaders();
if (!app.Environment.IsDevelopment()) app.UseHsts(); // only sent over HTTPS
// The web app keeps its login in the browser, so keep other sites' scripts, frames and sniffing out.
// The web app needs WebAssembly ('wasm-unsafe-eval'), a worker for SQLite and product images from Open Food Facts;
// Compose sets inline styles (harmless: styles cannot run code) and decodes images in a blob: worker made by
// its own script. Scripts only ever come from this origin.
app.Use(async (context, next) =>
{
    var headers = context.Response.Headers;
    headers.XContentTypeOptions = "nosniff";
    headers.XFrameOptions = "DENY";
    headers["Referrer-Policy"] = "no-referrer";
    headers["Permissions-Policy"] = "camera=(self), geolocation=(self), microphone=()";
    headers.ContentSecurityPolicy =
        "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; worker-src 'self' blob:; style-src 'self' 'unsafe-inline'; " +
        "img-src 'self' data: blob: https://images.openfoodfacts.org https://static.openfoodfacts.org; " +
        "connect-src 'self' https://images.openfoodfacts.org https://static.openfoodfacts.org; media-src 'self' blob:; " +
        "object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'";
    await next();
});
app.UseRateLimiter();
app.UseAuthentication();
app.UseAuthorization();
// The web app (wwwroot, put there by the release build; absent in a plain source build). Always
// revalidated, so a new server version is picked up on the next visit.
app.UseDefaultFiles();
var webContentTypes = new Microsoft.AspNetCore.StaticFiles.FileExtensionContentTypeProvider();
webContentTypes.Mappings[".wasm"] = "application/wasm";
webContentTypes.Mappings[".webmanifest"] = "application/manifest+json";
webContentTypes.Mappings[".cvr"] = "text/plain; charset=utf-8"; // Compose string resources
app.UseStaticFiles(new StaticFileOptions
{
    ContentTypeProvider = webContentTypes,
    OnPrepareResponse = ctx => ctx.Context.Response.Headers.CacheControl = "no-cache"
});
app.MapControllers();

app.Run();
return 0;

// A bind-mounted data folder owned by another user would otherwise fail with "unable to open database file".
static void EnsureDataFolderWritable(string connectionString)
{
    var dataSource = new Microsoft.Data.Sqlite.SqliteConnectionStringBuilder(connectionString).DataSource;
    var folder = Path.GetDirectoryName(Path.GetFullPath(dataSource))!;
    try
    {
        Directory.CreateDirectory(folder);
        var probe = Path.Combine(folder, $".write-test-{Guid.NewGuid():N}");
        File.WriteAllText(probe, "");
        File.Delete(probe);
    }
    catch (UnauthorizedAccessException)
    {
        throw new InvalidOperationException(
            $"The data folder '{folder}' is not writable. Give the container's user write access " +
            "(in Docker: set PUID/PGID in .env to the owner of the folder, or chown the folder).");
    }
}

// For the HTTP tests (WebApplicationFactory<Program>).
public partial class Program;
