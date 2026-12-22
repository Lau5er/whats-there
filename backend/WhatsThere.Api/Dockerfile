# Build on the runner's own architecture (fast, no emulation); the output is portable .NET plus
# SQLite native libraries for all platforms, so it runs on amd64 and arm64 alike.
FROM --platform=$BUILDPLATFORM mcr.microsoft.com/dotnet/sdk:10.0 AS build
WORKDIR /src
# The release tag (e.g. 1.2.0); shown to the app on its About page.
ARG VERSION=0.0.0-dev
COPY WhatsThere.Api.csproj ./
RUN dotnet restore
COPY . .
RUN dotnet publish -c Release -o /app /p:UseAppHost=false /p:Version=$VERSION

FROM mcr.microsoft.com/dotnet/aspnet:10.0
WORKDIR /app
COPY --from=build /app .
COPY THIRD-PARTY-NOTICES.md /app/
# Database, backups and tile cache live in /data (a volume), owned by the non-root app user.
RUN mkdir /data && chown "$APP_UID" /data
USER $APP_UID
# The aspnet image already listens on port 8080 (ASPNETCORE_HTTP_PORTS).
ENV ConnectionStrings__DefaultConnection="Data Source=/data/whatsthere.db" \
    Geoapify__TileCacheDir=/data/tile-cache
VOLUME /data
EXPOSE 8080
ENTRYPOINT ["dotnet", "WhatsThere.Api.dll"]
