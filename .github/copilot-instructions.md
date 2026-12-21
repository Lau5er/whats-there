# Copilot instructions

## Build, test, and lint

Run backend commands from `backend/`:

```bash
dotnet build WhatsThere.sln
```

The backend tests use xUnit v3 with its in-process runner. Build first, then run all tests or select a class/method directly:

```bash
dotnet WhatsThere.Api.Tests/bin/Debug/net10.0/WhatsThere.Api.Tests.dll
dotnet WhatsThere.Api.Tests/bin/Debug/net10.0/WhatsThere.Api.Tests.dll -class WhatsThere.Api.Tests.Controllers.SyncControllerTest
dotnet WhatsThere.Api.Tests/bin/Debug/net10.0/WhatsThere.Api.Tests.dll -method WhatsThere.Api.Tests.Controllers.SyncControllerTest.Sync_CreatesIncomingShoppingAndPantryItems
```

Run Android commands from `frontend/`:

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:testDebugUnitTest --tests 'de.lau5er.whatsthere.ExampleUnitTest'
./gradlew :app:connectedDebugAndroidTest
./gradlew :app:lintDebug
```

`connectedDebugAndroidTest` requires a connected device or emulator. Android API/model generation can be run with `./gradlew :app:openApiGenerate`; `preBuild` already depends on that task.

## Architecture

- The Android app is an offline-first Kotlin/Jetpack Compose client. Room entities and DAOs are the local source of truth; repositories coordinate local data with Retrofit APIs, and WorkManager schedules background synchronization. `SyncRepository` applies server responses while preserving client-only fields such as local display data.
- The ASP.NET Core API is in `backend/WhatsThere.Api` and is included with its xUnit project in `backend/WhatsThere.sln`. EF Core persists to SQLite. Authentication issues JWT access tokens and rotating refresh tokens; product lookup checks the local product cache before calling Open Food Facts.
- `backend/WhatsThere.Api/openapi.yaml` defines the server API contract. The backend project's `GenerateApiControllers` MSBuild target runs NSwag before compilation and writes `Generated/OpenApiGenerated.cs`; concrete controllers inherit the generated base classes.
- The sync endpoint merges client changes and returns server changes after the client's last successful sync. Shopping and pantry entries are user-owned; store chains and locations are represented separately, and items may refer to a chain. Conflict resolution uses the incoming UTC `updatedAt` timestamp; deletes are soft deletes represented by `isDeleted` and `deletedAt`.
- Development startup applies EF migrations and can seed a development user. OpenAPI mapping is enabled in Development. Open Food Facts settings are bound from the `OpenFoodFacts` configuration section; keep environment-specific endpoint/auth settings in configuration rather than hard-coding them in controller logic.

## Repository-specific conventions

- Edit the OpenAPI YAML, not `Generated/OpenApiGenerated.cs`. Its DTOs and controller base signatures are generated build outputs; implement behavior in the concrete controllers.
- Keep wire timestamps as `DateTimeOffset` and convert to/from UTC `DateTime` for EF entities, following the sync controller's conversion helpers.
- EF model changes belong in the entity/configuration and a corresponding migration. Controller tests use a dedicated SQLite in-memory connection (`Data Source=:memory:`), not the application's SQLite file.
- The Android OpenAPI Gradle task reads `../backend/WhatsThere.Api/openapi.yaml` relative to the frontend root project. Regenerate Android API/model code with `./gradlew :app:openApiGenerate` after contract changes.
- Android UI and data layers are in package `de.lau5er.whatsthere`; keep network DTO handling in the repositories rather than coupling UI composables directly to HTTP calls.
