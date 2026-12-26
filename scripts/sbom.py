"""Build one deterministic CycloneDX inventory for both Android packages."""
import json, os, subprocess, sys, tomllib, uuid
from pathlib import Path
from xml.etree import ElementTree as ET

version = sys.argv[1].removeprefix('v')
components = {}
def add(purl, name, ver, licenses, group=None):
    item = dict(type="library", name=name, version=ver, purl=purl)
    item["bom-ref"] = purl
    if group:
        item["group"] = group
    if licenses:
        item["licenses"] = [{"license":{"name":n}} for n in sorted(set(licenses))]
    components[purl] = item
    return item

lock = tomllib.loads(Path("core/Cargo.lock").read_text())
hashes = {(p["name"],p["version"]):p["checksum"] for p in lock["package"] if "checksum" in p}
for abi in ["aarch64","armv7","x86_64"]:
    data = json.loads(subprocess.check_output(["cargo","metadata","--locked","--format-version","1",
        "--filter-platform",abi+"-linux-android"+("eabi" if abi=="armv7" else "")],cwd="core"))
    for pkg in data["packages"]:
        if pkg["id"] == data["resolve"]["root"]:
            continue
        name, ver = pkg["name"],pkg["version"]
        item = add(f"pkg:cargo/{name}@{ver}",name,ver,[pkg["license"]] if pkg["license"] else [])
        if pkg["source"] is None:
            continue
        item["hashes"] = [{"alg":"SHA-256","content":hashes[name,ver]}]

cache = Path(os.getenv("GRADLE_USER_HOME",Path.home()/".gradle"))/"caches/modules-2/files-2.1"
for module in ["mobile","tv"]:
    rows = Path(module,"build/inventory.tsv").read_text().splitlines()
    if not rows:
        raise ValueError("No release dependencies")
    for line in rows:
        group,name,ver = line.split("\t")
        licenses = []
        for pom in sorted((cache/group/name/ver).glob("*/*.pom")):
            licenses.extend(n.text.strip() for n in ET.parse(pom).findall("./{*}licenses/{*}license/{*}name") if n.text)
        add(f"pkg:maven/{group}/{name}@{ver}",name,ver,licenses,group)
bom = {"bomFormat":"CycloneDX","specVersion":"1.5","version":1,
       "metadata":{"component":{"type":"application","name":"Boxvi","version":version,"licenses":[{"license":{"id":"GPL-3.0-only"}}]}},
       "components":[components[k] for k in sorted(components)]}
# actions/attest identifies CycloneDX by its serial number. Keep rebuilds reproducible.
canonical = json.dumps(bom, sort_keys=True, separators=(",", ":"))
bom["serialNumber"] = uuid.uuid5(uuid.NAMESPACE_URL, "https://github.com/nytharrea/Boxvi/sbom/" + canonical).urn
Path("unsigned").mkdir(exist_ok=True)
Path("unsigned/SBOM.json").write_text(json.dumps(bom,indent=2,sort_keys=True)+"\n")
print("CycloneDX components:",len(components))
