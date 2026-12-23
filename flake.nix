{
  description = "Sayab development shell";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-26.11";

  outputs = { nixpkgs, ... }:
    let
      system = "x86_64-linux";
      pkgs = nixpkgs.legacyPackages.${system};

      # Native libraries required by the JavaFX binaries from Maven Central.
      javafxLibs = with pkgs; [
        cairo
        fontconfig
        freetype
        gdk-pixbuf
        glib
        gtk3
        libGL
        libx11
        libxtst
        libxxf86vm
        pango
        stdenv.cc.cc.lib
      ];
    in
    {
      devShells.${system}.default = pkgs.mkShell {
        packages = [ pkgs.jdk25 pkgs.gradle_9 ];

        JAVA_HOME = pkgs.jdk25.home;
        LD_LIBRARY_PATH = pkgs.lib.makeLibraryPath javafxLibs;

        # Keep Gradle downloads inside the repository (ignored by git).
        shellHook = ''
          export GRADLE_USER_HOME="$PWD/.gradle/home"
        '';
      };
    };
}
