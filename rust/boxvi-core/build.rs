fn main() {
    println!("cargo:rerun-if-changed=boxvi_core.lds");
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("android")
        && let Ok(manifest_dir) = std::env::var("CARGO_MANIFEST_DIR")
    {
        let script = std::path::Path::new(&manifest_dir).join("boxvi_core.lds");
        println!(
            "cargo:rustc-cdylib-link-arg=-Wl,--version-script={}",
            script.display()
        );
    }
}
