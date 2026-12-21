{
  description = "What's There? – pantry & shopping list (ASP.NET Core backend + Android app)";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

  outputs = { self, nixpkgs }:
    let
      systems = [ "x86_64-linux" "aarch64-linux" "x86_64-darwin" "aarch64-darwin" ];
      forAll = f: nixpkgs.lib.genAttrs systems (system: f nixpkgs.legacyPackages.${system});
    in
    {
      devShells = forAll (pkgs: {
        default = pkgs.mkShell {
          packages = with pkgs; [
            dotnet-sdk_10
            jdk25 # matches frontend/gradle/gradle-daemon-jvm.properties
            sqlite
          ];

          DOTNET_CLI_TELEMETRY_OPTOUT = "1";
          DOTNET_ROOT = "${pkgs.dotnet-sdk_10}/share/dotnet";

          # shortcut: Android SDK comes from Android Studio (~/Android/Sdk), not Nix; switch to androidenv if Studio-free builds are needed.
          shellHook = ''
            export JAVA_HOME=${pkgs.jdk25}
            if [ -z "''${ANDROID_HOME:-}" ] && [ -d "$HOME/Android/Sdk" ]; then
              export ANDROID_HOME="$HOME/Android/Sdk"
            fi
            (cd "$(git rev-parse --show-toplevel 2>/dev/null || pwd)/backend" && dotnet tool restore >/dev/null 2>&1) || true
          '';
        };
      });
    };
}
