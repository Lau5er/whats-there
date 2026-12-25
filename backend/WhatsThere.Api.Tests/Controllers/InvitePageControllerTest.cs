using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.FileProviders;
using WhatsThere.Api.Controllers;

namespace WhatsThere.Api.Tests.Controllers;

public sealed class InvitePageControllerTest
{
    private sealed class Web(IFileProvider webRoot) : IWebHostEnvironment
    {
        public IFileProvider WebRootFileProvider { get; set; } = webRoot;
        public string WebRootPath { get; set; } = "";
        public string ApplicationName { get; set; } = "test";
        public IFileProvider ContentRootFileProvider { get; set; } = new NullFileProvider();
        public string ContentRootPath { get; set; } = "";
        public string EnvironmentName { get; set; } = "Test";
    }

    private static InvitePageController Controller(string language = "en", IFileProvider? webRoot = null)
    {
        var http = new DefaultHttpContext();
        http.Request.Scheme = "https";
        http.Request.Host = new HostString("pantry.example.com");
        http.Request.Headers.AcceptLanguage = language;
        return new InvitePageController(new ConfigurationBuilder().Build(), new Web(webRoot ?? new NullFileProvider()))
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
    public void OffersTheWebAppOnlyWhenTheServerHostsIt()
    {
        Assert.DoesNotContain("?invite=", Controller().Invite("ABCD-EFGH").Content);

        var dir = Directory.CreateTempSubdirectory();
        try
        {
            File.WriteAllText(Path.Combine(dir.FullName, "index.html"), "<html></html>");
            using var webRoot = new PhysicalFileProvider(dir.FullName);
            Assert.Contains("https://pantry.example.com/?invite=ABCD-EFGH", Controller(webRoot: webRoot).Invite("ABCD-EFGH").Content);
        }
        finally
        {
            dir.Delete(recursive: true);
        }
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
