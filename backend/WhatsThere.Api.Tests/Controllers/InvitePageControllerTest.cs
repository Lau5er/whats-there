using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Extensions.Configuration;
using WhatsThere.Api.Controllers;

namespace WhatsThere.Api.Tests.Controllers;

public sealed class InvitePageControllerTest
{
    private static InvitePageController Controller(string language = "en")
    {
        var http = new DefaultHttpContext();
        http.Request.Scheme = "https";
        http.Request.Host = new HostString("pantry.example.com");
        http.Request.Headers.AcceptLanguage = language;
        return new InvitePageController(new ConfigurationBuilder().Build())
        {
            ControllerContext = new ControllerContext { HttpContext = http }
        };
    }

    [Fact]
    public void PageOpensTheAppWithServerAndCode()
    {
        var page = Controller().Invite("K7QM-2XPA-9TDF");

        Assert.Equal(200, page.StatusCode);
        Assert.Contains("intent://invite?server=https%3A%2F%2Fpantry.example.com&amp;code=K7QM-2XPA-9TDF", page.Content);
        Assert.Contains("package=de.lau5er.whatsthere", page.Content);
        Assert.Contains("K7QM-2XPA-9TDF", page.Content);
    }

    [Fact]
    public void PageSpeaksGermanForGermanBrowsers() =>
        Assert.Contains("In der App öffnen", System.Net.WebUtility.HtmlDecode(Controller("de-DE,de;q=0.9").Invite("ABCD-EFGH").Content));

    [Theory]
    [InlineData("<script>")]
    [InlineData("a")]
    public void RejectsCodesThatCannotBeInvites(string code) =>
        Assert.Equal(404, Controller().Invite(code).StatusCode);
}
