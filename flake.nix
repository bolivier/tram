{
  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
    flake-utils.url = "github:numtide/flake-utils";
  };

  outputs = { nixpkgs, flake-utils, ... }:
    flake-utils.lib.eachDefaultSystem (system:
      let
        pkgs = nixpkgs.legacyPackages.${system};
      in
      {
        devShells.default = pkgs.mkShell {
          packages = with pkgs; [
            jdk21
            clojure
            babashka
            clj-kondo
            zprint
            nodejs
            chromium
          ];

          shellHook = ''
            export CHROME_PATH=${pkgs.chromium}/bin/chromium
            export PLAYWRIGHT_NODEJS_PATH=${pkgs.nodejs}/bin/node
            export PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1
          '';
        };
      });
}
