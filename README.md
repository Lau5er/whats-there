# What's There?

## Local setup

### 0. Dependencies

With Nix, `nix develop` provides the .NET 10 SDK, JDK 25 and `dotnet-ef`
(Android SDK is taken from Android Studio at `~/Android/Sdk`).
Note: `nix develop` fails if the project path contains an apostrophe.

Without Nix, install the .NET 10 SDK and Android Studio.

### 1. Configure the Geoapify API key

Use your own Geoapify API key in both the Android app and backend. 

**Android frontend:** create `frontend/secrets.properties` with:

```properties
GEOAPIFY_MAP_API_KEY=YOUR_GEOAPIFY_API_KEY
```

Gradle reads this value when building the app. Rebuild the app after changing the key.

**Backend:** store the key with .NET User Secrets:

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

## Notes

- `frontend/secrets.properties` is ignored by Git.
- The test login is for local development/demo use only.
