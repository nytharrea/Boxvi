"""Check every native load segment and uncompressed library in a release APK."""
import os
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

def check_elf(file):
    headers = subprocess.check_output(["readelf", "-lW", file], text=True)
    loads = [line.split() for line in headers.splitlines() if line.strip().startswith("LOAD ")]
    if not loads or any(int(row[-1], 16) < 16384 or (int(row[1],16)-int(row[2],16)) % 16384 for row in loads):
        raise ValueError("ELF segments are not aligned to 16 KB")

def verify(apk, package, version, code):
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/37.0.0"
    subprocess.run([tools/"zipalign", "-c", "-P", "16", "4", apk],check=True)
    info = subprocess.check_output([tools/"aapt","dump","badging",apk],text=True)
    for field, expected in (("name",package),("versionName",version),("versionCode",code)):
        if f"{field}='{expected}'" not in info.splitlines()[0]:
            raise ValueError("Unexpected "+field)
    if "application-debuggable" in info:
        raise ValueError("Debug build")
    with tempfile.TemporaryDirectory() as tmp, zipfile.ZipFile(apk) as z:
        # AAPT2 may shorten resource paths. Check the packaged bytes, not the source filename.
        license_text = Path("LICENSE").read_bytes()
        if not any(item.filename.startswith("res/") and item.file_size == len(license_text)
                   and z.read(item) == license_text for item in z.infolist()):
            raise ValueError("The APK must include the GPL text")
        policy = Path("PRIVACY.md").read_bytes()
        if not policy or not any(item.filename.startswith("res/") and item.file_size == len(policy)
                                 and z.read(item) == policy for item in z.infolist()):
            raise ValueError("Missing or outdated privacy policy in APK")
        libs = [x for x in z.infolist() if x.filename.endswith(".so")]
        for abi in ("arm64-v8a","armeabi-v7a","x86_64"):
            for name in ("boxvi","jnidispatch"):
                z.getinfo(f"lib/{abi}/lib{name}.so")
        for lib in libs:
            print("Checking",lib.filename,flush=True)
            if lib.compress_type != zipfile.ZIP_STORED:
                raise ValueError("Native library is compressed")
            file = Path(tmp)/"current.so"
            file.write_bytes(z.read(lib))
            check_elf(file)
            if lib.filename.endswith("/libboxvi.so"):
                symbols = subprocess.check_output(["readelf", "-Ws", file], text=True)
                for entry in ("constructor_boxviapp_new", "method_boxviapp_save", "method_boxviapp_dispatch", "method_boxviapp_execute", "method_updateflow_verify"):
                    if "uniffi_boxvi_fn_" + entry not in symbols:
                        raise ValueError("Missing Rust runtime export: " + entry)

if __name__ == "__main__":
    verify(*sys.argv[1:])
