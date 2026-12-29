{
  description = "Pocket: your ytcut songs on your phone";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixpkgs-unstable";

  outputs =
    { self, nixpkgs }:
    let
      inherit (nixpkgs) lib;
      forSystems = systems: f: lib.genAttrs systems (system: f nixpkgs.legacyPackages.${system});
      systems = [
        "x86_64-linux"
        "aarch64-linux"
        "aarch64-darwin"
      ];
    in
    {
      # The command for the computer. The phone app is built with Gradle, in
      # the development shell.
      packages = forSystems systems (pkgs: rec {
        pocket = pkgs.rustPlatform.buildRustPackage {
          pname = "pocket";
          version = (lib.importTOML ./computer/Cargo.toml).package.version;
          src = ./computer;
          cargoLock.lockFile = ./computer/Cargo.lock;
          meta = {
            description = "Sends your ytcut songs to the Pocket app on your phone";
            homepage = "https://github.com/khoryz666/pocket";
            license = lib.licenses.mit;
            mainProgram = "pocket";
          };
        };
        default = pocket;
      });

      # For NixOS with Home Manager, or anything else that runs user services:
      #   imports = [ pocket.homeModules.default ];
      #   services.pocket.enable = true;
      homeModules.default =
        {
          config,
          pkgs,
          ...
        }:
        let
          package = self.packages.${pkgs.stdenv.hostPlatform.system}.pocket;
        in
        {
          options.services.pocket.enable = lib.mkEnableOption "sending ytcut songs to the phone in the background";
          config = lib.mkIf config.services.pocket.enable {
            home.packages = [ package ];
            systemd.user.services.pocket = {
              Unit.Description = "Send ytcut songs to the phone";
              Service = {
                ExecStart = "${lib.getExe package} --background";
                Restart = "on-failure";
                RestartSec = 30;
              };
              Install.WantedBy = [ "default.target" ];
            };
          };
        };

      # `nix develop`: Rust, the Android SDK, a JDK, and an emulator.
      devShells = forSystems [ "x86_64-linux" ] (
        { stdenv, ... }:
        let
          pkgs = import nixpkgs {
            inherit (stdenv.hostPlatform) system;
            config.allowUnfree = true;
            config.android_sdk.accept_license = true;
          };
          android = pkgs.androidenv.composeAndroidPackages {
            platformVersions = [ "35" ];
            buildToolsVersions = [ "36.0.0" ];
            includeEmulator = true;
            includeSystemImages = true;
            systemImageTypes = [ "google_apis" ];
            abiVersions = [ "x86_64" ];
          };
          sdk = "${android.androidsdk}/libexec/android-sdk";
        in
        {
          default = pkgs.mkShell {
            packages = [
              android.androidsdk
              pkgs.jdk21
              pkgs.cargo
              pkgs.rustc
              pkgs.rustfmt
              pkgs.clippy
            ];
            ANDROID_HOME = sdk;
            # Gradle downloads an aapt2 that does not run on NixOS.
            GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${sdk}/build-tools/36.0.0/aapt2";
          };
        }
      );

      formatter = forSystems systems (pkgs: pkgs.nixfmt);
    };
}
