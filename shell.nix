{ pkgs ? import <nixpkgs> {
    config.allowUnfree = true;
    config.android_sdk.accept_license = true;
  }
}:

let
  androidComposition = pkgs.androidenv.composeAndroidPackages {
    buildToolsVersions = [ "34.0.0" ];
    platformVersions = [ "34" ];
    abiVersions = [ "x86_64" "arm64-v8a" ];
  };
in
pkgs.mkShell {
  buildInputs = [
    pkgs.gradle
    pkgs.jdk17
    androidComposition.androidsdk
  ];

  shellHook = ''
    export ANDROID_HOME="${androidComposition.androidsdk}/libexec/android-sdk"
    export JAVA_HOME="${pkgs.jdk17.home}"
    echo "Android development environment loaded."
  '';
}
