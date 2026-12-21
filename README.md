# What's There?

## Local setup

### 0. Dependencies

With Nix, `nix develop` provides the .NET 10 SDK, JDK 25 and `dotnet-ef`
(Android SDK is taken from Android Studio at `~/Android/Sdk`).
Note: `nix develop` fails if the project path contains an apostrophe.

Without Nix, install the .NET 10 SDK and Android Studio.

### 1. Configure the Geoapify API key

The key stays on the server: address search and map tiles go through the backend
(tiles are cached in `tile-cache/`), so the Android app contains no key.

```bash
dotnet user-secrets set "Geoapify:ApiKey" "YOUR_GEOAPIFY_API_KEY" \
  --project backend/WhatsThere.Api
```

### 2. Set your Open Food Facts contact

Open Food Facts asks API clients to identify themselves with a contact. Use your own:

```bash
dotnet user-secrets set "OpenFoodFacts:UserAgent" "WhatsThere/1.0 (you@example.com)" \
  --project backend/WhatsThere.Api
```

The backend refuses to start without it.

### 3. Start the backend

From the repository root:

```bash
dotnet run --project backend/WhatsThere.Api --launch-profile http
```

The HTTP profile listens on port `5114`.

### 4. Start the Android app

Start an Android emulator, open the `frontend` directory in Android Studio, and
run the `app` configuration. In the app's server setup screen, enter:

```text
http://10.0.2.2:5114
```

`10.0.2.2` is the Android emulator's address for reaching services on the host
computer. The backend must be running first.

Use the development login:

```text
Username: anna
Password: test1234
```

## Releasing the Android app

Release builds are minified with R8 and only talk to servers over HTTPS
(plain HTTP is allowed in debug builds only).

1. Create a signing key once and keep it safe; losing it means users must
   reinstall instead of updating:

   ```bash
   keytool -genkeypair -keystore release.jks -alias whatsthere \
     -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Add these repository secrets on GitHub: `KEYSTORE_BASE64`
   (`base64 -w0 release.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
3. Push a tag such as `v1.0.0`. The `Release` workflow builds the signed APK and
   attaches it to a GitHub release.

Locally, set `WHATSTHERE_KEYSTORE`, `WHATSTHERE_KEYSTORE_PASSWORD`,
`WHATSTHERE_KEY_ALIAS` and `WHATSTHERE_KEY_PASSWORD`, then run
`./gradlew assembleRelease` in `frontend/`.

The app is available in English and German.

## Notes

- The test login is for local development/demo use only.
