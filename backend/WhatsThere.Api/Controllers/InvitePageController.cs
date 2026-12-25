using System.Net;
using System.Text.RegularExpressions;
using Microsoft.AspNetCore.Mvc;

namespace WhatsThere.Api.Controllers;

// The page behind an invite link (https://<server>/invite/<code>). It only echoes the code from the
// link: a button opens the app with server and code filled in, or Chrome falls back to the download page.
// Not in openapi.yaml: it is a browser page, not part of the API.
[ApiController]
public sealed partial class InvitePageController(IConfiguration configuration, IWebHostEnvironment environment) : ControllerBase
{
    private const string AppPackage = "de.lau5er.whatsthere";

    [GeneratedRegex("^[A-Za-z0-9-]{4,20}$")]
    private static partial Regex CodePattern();

    [HttpGet("invite/{code}")]
    public ContentResult Invite(string code)
    {
        if (!CodePattern().IsMatch(code))
            return new ContentResult { StatusCode = 404, Content = "Not found", ContentType = "text/plain" };

        var server = $"{Request.Scheme}://{Request.Host}{Request.PathBase}";
        var download = configuration["App:DownloadUrl"] ?? "https://github.com/lau5er/whats-there/releases/latest";
        var intent = $"intent://invite?server={Uri.EscapeDataString(server)}&code={Uri.EscapeDataString(code)}" +
                     $"#Intent;scheme=whatsthere;package={AppPackage};S.browser_fallback_url={Uri.EscapeDataString(download)};end";
        var german = Request.Headers.AcceptLanguage.ToString().StartsWith("de", StringComparison.OrdinalIgnoreCase);
        string T(string en, string de) => WebUtility.HtmlEncode(german ? de : en);
        string E(string s) => WebUtility.HtmlEncode(s);
        // When this server also hosts the web app, the invite works in the browser too.
        var webApp = environment.WebRootFileProvider.GetFileInfo("index.html").Exists
            ? $"""<a class="button secondary" href="{E($"{server}/?invite={Uri.EscapeDataString(code)}")}">{T("Open in the browser", "Im Browser öffnen")}</a>"""
            : "";

        var html = $$"""
            <!doctype html>
            <html lang="{{(german ? "de" : "en")}}">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <meta name="robots" content="noindex">
            <title>What's There?</title>
            <style>
              body { font-family: system-ui, sans-serif; margin: 0; padding: 2rem 1.5rem; background: #F5F7F7; color: #1A1C1C; }
              main { max-width: 26rem; margin: 0 auto; }
              h1 { font-size: 1.5rem; margin: 0 0 .5rem; }
              .button { display: block; text-align: center; padding: 1rem; margin: 1.5rem 0; border-radius: 2rem;
                        background: #008577; color: #fff; font-weight: 600; text-decoration: none; }
              .secondary { background: transparent; color: #00695E; border: 2px solid #008577; margin-top: -0.5rem; }
              .code { font-size: 1.4rem; font-weight: 700; letter-spacing: .05em; }
              .muted { color: #5B6261; }
              a { color: #00695E; }
              @media (prefers-color-scheme: dark) {
                body { background: #121414; color: #E0E3E2; }
                .button { background: #4DD0C4; color: #00201E; }
                .secondary { background: transparent; color: #80E6DB; border-color: #4DD0C4; }
                .muted { color: #BEC9C7; } a { color: #80E6DB; }
              }
            </style>
            </head>
            <body><main>
              <h1>{{T("You're invited to What's There?", "Du bist zu What's There? eingeladen")}}</h1>
              <p class="muted">{{T("Join a household to share its pantry and shopping lists.", "Tritt einem Haushalt bei und teile Vorrat und Einkaufslisten.")}}</p>
              <a class="button" href="{{E(intent)}}">{{T("Open in the app", "In der App öffnen")}}</a>
              {{webApp}}
              <p>{{T("No app yet?", "Noch keine App?")}} <a href="{{E(download)}}">{{T("Download it here", "Hier herunterladen")}}</a>,
                 {{T("then open this link again.", "dann diesen Link erneut öffnen.")}}</p>
              <p class="muted">{{T("Or enter by hand:", "Oder von Hand eingeben:")}}<br>
                 {{T("Server", "Server")}}: {{E(server)}}<br>
                 {{T("Invite code", "Einladungscode")}}: <span class="code">{{E(code)}}</span></p>
            </main></body>
            </html>
            """;
        // Its own policy: inline styles, nothing else (the default one is made for the web app).
        Response.Headers.ContentSecurityPolicy = "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'";
        return new ContentResult { Content = html, ContentType = "text/html; charset=utf-8", StatusCode = 200 };
    }
}
