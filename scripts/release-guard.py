"""Run before release. Avoid printing secret values or source lines in CI."""
import re
from pathlib import Path
import sys

policy = Path("PRIVACY.md").read_bytes()
if not policy.strip() or policy != Path("common/res/raw/privacy.md").read_bytes():
    sys.exit("Sync the offline privacy policy with PRIVACY.md")

for source in [*Path('common/kotlin').glob('*.kt'),*Path('core/src').glob('*.rs'), *Path('core/domain/src').glob('*.rs')]:
    text = source.read_text()
    if source.suffix==".kt" and re.search(r'\b(org\.json|java\.net|javax\.net|okhttp3|ktor\.client|MessageDigest|JSONObject|JSONArray)\b|(?:https?://)',text):
        sys.exit("Move network, payload and checksum logic to Rust: "+source.name)
    if re.search(r'\b(Log\.[ewidv]|println|printStackTrace)\s*\(|\b(e?println|dbg)!',text):
        sys.exit("Unexpected logging in "+source.name)
for module in ['mobile','tv']:
    manifest=Path(module,'src/main/AndroidManifest.xml').read_text()
    assert 'android:allowBackup="false"' in manifest
    assert 'android:usesCleartextTraffic="false"' in manifest
    assert 'android:networkSecurityConfig="@xml/network"' in manifest
    assert Path(module,'gradle.lockfile').stat().st_size > 200
assert Path('gradle/verification-metadata.xml').stat().st_size>1000
pin=re.search(r'const SIGNER:\s*&str\s*=\s*"([0-9a-f]{64})"',Path('core/src/updater.rs').read_text()).group(1)
if len(sys.argv)>1 and sys.argv[1].lower().replace(':','').replace(' ','')!=pin:
    sys.exit("Android certificate and updater pin differ")

for document in ("README.md", "RELEASE.md"):
    section = Path(document).read_text().partition("### Signing certificate · SHA-256")[2]
    fingerprint = re.search(r"```text\n([0-9a-f]{64})\n```", section)
    if not fingerprint or fingerprint[1] != pin:
        sys.exit(f"Check the signing certificate fingerprint in {document}")
