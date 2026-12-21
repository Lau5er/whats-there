using System.IdentityModel.Tokens.Jwt;
using System.Text;
using JetBrains.Annotations;
using Microsoft.Extensions.Options;
using Microsoft.IdentityModel.Tokens;
using WhatsThere.Api.Models;
using WhatsThere.Api.Options;
using WhatsThere.Api.Services;

namespace WhatsThere.Api.Tests.Services;

[TestSubject(typeof(TokenService))]
public class TokenServiceTest
{
    private const string SigningKey = "a-test-signing-key-that-is-at-least-32-bytes-long";
    private const string Issuer = "whats-there-tests";
    private const string Audience = "whats-there-test-clients";

    [Fact]
    public void GenerateAccessToken_ReturnsSignedTokenWithExpectedClaimsAndExpiration()
    {
        // Arrange
        var service = CreateService();
        var user = new User
        {
            Id = Guid.NewGuid(),
            Username = "test-user"
        };
        var beforeGeneration = DateTime.UtcNow;
        var handler = new JwtSecurityTokenHandler { MapInboundClaims = false };
        var validationParameters = new TokenValidationParameters
        {
            ValidateIssuer = true,
            ValidIssuer = Issuer,
            ValidateAudience = true,
            ValidAudience = Audience,
            ValidateIssuerSigningKey = true,
            IssuerSigningKey = new SymmetricSecurityKey(Encoding.UTF8.GetBytes(SigningKey)),
            ValidateLifetime = true,
            ClockSkew = TimeSpan.Zero
        };

        // Act
        var (token, expiresAt) = service.GenerateAccessToken(user);
        var afterGeneration = DateTime.UtcNow;
        var principal = handler.ValidateToken(
            token,
            validationParameters,
            out var validatedToken);

        // Assert
        Assert.False(string.IsNullOrWhiteSpace(token));
        Assert.InRange(
            expiresAt,
            beforeGeneration.AddMinutes(15),
            afterGeneration.AddMinutes(15));
        Assert.Equal(user.Id.ToString(), principal.FindFirst(JwtRegisteredClaimNames.Sub)?.Value);
        Assert.Equal(user.Username, principal.FindFirst(JwtRegisteredClaimNames.Name)?.Value);
        Assert.True(Guid.TryParse(
            principal.FindFirst(JwtRegisteredClaimNames.Jti)?.Value,
            out _));
        Assert.Equal(Issuer, ((JwtSecurityToken)validatedToken).Issuer);
        Assert.Contains(Audience, ((JwtSecurityToken)validatedToken).Audiences);
        Assert.True(Math.Abs((expiresAt - validatedToken.ValidTo).TotalSeconds) < 1);
    }

    [Fact]
    public void GenerateRefreshToken_ReturnsBase64Encoded64ByteValue()
    {
        // Arrange
        var service = CreateService();

        // Act
        var token = service.GenerateRefreshToken();

        // Assert
        Assert.Equal(64, Convert.FromBase64String(token).Length);
    }

    [Fact]
    public void GenerateRefreshToken_ReturnsDifferentValues()
    {
        // Arrange
        var service = CreateService();

        // Act
        var firstToken = service.GenerateRefreshToken();
        var secondToken = service.GenerateRefreshToken();

        // Assert
        Assert.NotEqual(firstToken, secondToken);
    }

    [Fact]
    public void HashToken_ReturnsLowercaseSha256Hash()
    {
        // Arrange
        var service = CreateService();

        // Act
        var hash = service.HashToken("hello");

        // Assert
        Assert.Equal("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", hash);
    }

    [Fact]
    public void HashToken_ReturnsSameHashForSameTokenAndDifferentHashForDifferentToken()
    {
        // Arrange
        var service = CreateService();

        // Act
        var hash = service.HashToken("refresh-token");
        var sameTokenHash = service.HashToken("refresh-token");
        var differentTokenHash = service.HashToken("another-refresh-token");

        // Assert
        Assert.Equal(hash, sameTokenHash);
        Assert.NotEqual(hash, differentTokenHash);
    }

    private static TokenService CreateService() =>
        new(Microsoft.Extensions.Options.Options.Create(new JwtOptions
        {
            Key = SigningKey,
            Issuer = Issuer,
            Audience = Audience,
            AccessTokenMinutes = 15
        }));
}