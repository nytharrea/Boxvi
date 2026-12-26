#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD
ndk="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/30.0.16248370}"
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -x "$bin/llvm-readelf"
cd core
cargo test --workspace --locked
cargo build --locked --features cli
target/debug/bindings generate --library target/debug/libboxvi.so --language kotlin --out-dir "$root/generated/kotlin" --no-format
for pair in aarch64-linux-android:arm64-v8a armv7-linux-androideabi:armeabi-v7a x86_64-linux-android:x86_64; do
    target=${pair%:*}
    abi=${pair#*:}
    rustup target list --installed | grep -Fx "$target" >/dev/null || rustup target add "$target"
    triple=${target/armv7-/armv7a-}
    key=${target//-/_}
    export "CC_$key=$bin/${triple}26-clang"
    export "CXX_$key=$bin/${triple}26-clang++"
    export "AR_$key=$bin/llvm-ar"
    export "CARGO_TARGET_${key^^}_LINKER=$bin/${triple}26-clang"
    RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384" cargo build --lib --release --locked --target "$target"
    out="$root/generated/jni/$abi"
    mkdir -p "$out"
    "$bin/llvm-strip" -o "$out/libboxvi.so" "target/$target/release/libboxvi.so"
    "$bin/llvm-readelf" -lW "$out/libboxvi.so" | awk '/ LOAD / {if ($NF=="0x1000") exit 1}'
done
