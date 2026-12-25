{
  description = "Sayab development shell";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-26.11";

  outputs = { nixpkgs, ... }:
    let
      system = "x86_64-linux";
      pkgs = nixpkgs.legacyPackages.${system};
    in
    {
      devShells.${system}.default = pkgs.mkShell {
        packages = [ pkgs.jdk25 pkgs.gradle_9 ];

        JAVA_HOME = pkgs.jdk25.home;

        # Keep Gradle downloads inside the repository (ignored by git).
        shellHook = ''
          export GRADLE_USER_HOME="$PWD/.gradle/home"
        '';
      };
    };
}
