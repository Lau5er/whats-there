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

var isCli = args is ["create-user", ..] or ["backup", ..];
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
    options.AddPolicy("auth", context => RateLimitPartition.GetFixedWindowLimiter(
        context.Connection.RemoteIpAddress?.ToString() ?? "unknown",
        _ => new FixedWindowRateLimiterOptions { PermitLimit = 10, Window = TimeSpan.FromMinutes(1) }));
});

// Behind a reverse proxy the client IP and scheme come from X-Forwarded-* headers. Every proxy is
// trusted: compose only publishes the API on 127.0.0.1, so the proxy is the only way in.
builder.Services.Configure<ForwardedHeadersOptions>(options =>
{
    options.ForwardedHeaders = ForwardedHeaders.XForwardedFor | ForwardedHeaders.XForwardedProto;
    options.KnownIPNetworks.Clear();
    options.KnownProxies.Clear();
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
    return args[0] == "backup"
        ? await Cli.BackupAsync(app.Services, args[1..])
        : await Cli.CreateUserAsync(app.Services, args[1..]);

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
app.UseRateLimiter();
app.UseAuthentication();
app.UseAuthorization();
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

