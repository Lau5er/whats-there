using System.Text;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.EntityFrameworkCore;
using Microsoft.IdentityModel.Tokens;
using WhatsThere.Api.Data;
using WhatsThere.Api.Models;
using WhatsThere.Api.Options;
using WhatsThere.Api.Services;
using WhatsThere.Api.Services.Products;

var builder = WebApplication.CreateBuilder(args);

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
    db.Database.Migrate();
}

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
            db.Users.Add(new User
            {
                Id = Guid.NewGuid(),
                Username = seedUsername,
                PasswordHash = BCrypt.Net.BCrypt.HashPassword(seedPassword),
                CreatedAt = DateTime.UtcNow
            });
        }
        else
        {
            seedUser.PasswordHash = BCrypt.Net.BCrypt.HashPassword(seedPassword);
        }
        db.SaveChanges();
    }
}

if (!app.Environment.IsDevelopment())
{
    app.UseHttpsRedirection();
}
app.UseAuthentication();
app.UseAuthorization();
app.MapControllers();

app.Run();
