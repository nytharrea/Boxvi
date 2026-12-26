"""Check a local TorBox OpenAPI snapshot. No credentials or live account calls."""
import argparse
import json
import hashlib
from urllib.parse import quote
import re
from pathlib import Path

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("schema", type=Path, help="JSON from https://api.torbox.app/openapi.json")
parser.add_argument("--atlas", type=Path, help="Optional Markdown atlas")
parser.add_argument("--report", type=Path, help="Write a Markdown coverage matrix")
args = parser.parse_args()
spec = json.loads(args.schema.read_text())
schemas = spec["components"]["schemas"]
ops = {verb.upper() + " " + path: operation for path, group in spec["paths"].items()
       for verb, operation in group.items() if verb in {"get", "post", "delete", "patch", "put", "head", "options"}}
if args.atlas:
    atlas = set(re.findall(r"^### `([A-Z]+ /[^`]*)`", args.atlas.read_text(), re.M))
    if atlas != ops.keys():
        raise SystemExit("Atlas and OpenAPI differ: " + str(sorted(atlas ^ ops.keys())))

used = {}
def check(route, feature, params="", media="", fields="", verb="GET"):
    op = f"{verb} /v1/api/{route}"
    endpoint = ops[op]
    if endpoint.get("deprecated"):
        raise ValueError(f"Deprecated operation in use: {op}")
    params = set(params.split())
    query = {p["name"]: p for p in endpoint.get("parameters", []) if p["in"] == "query"}
    required = {key for key, p in query.items() if p.get("required")}
    if not required <= params <= query.keys():
        raise ValueError(f"Query mismatch for {op}")
    if media:
        ref = endpoint["requestBody"]["content"][media]["schema"]["$ref"]
        model = schemas[ref.rsplit("/", 1)[1]]
        names = set(fields.split())
        if not set(model.get("required", [])) <= names <= model["properties"].keys():
            raise ValueError(f"Body mismatch for {op}")
    used[op] = feature

check("downloads/mylist", "Combined library", "limit offset files")
check("user/me", "Account and preferences", "settings")
check("notifications/mynotifications", "Notifications")
check("integration/jobs", "Cloud job list")
check("rss/getfeeds", "RSS feed list")
fields = json.loads(Path("core/src/settings.json").read_text())
settings = schemas["BaseSettingsModel"]["properties"]
if len(fields) != len(settings) or {f["key"] for f in fields} != settings.keys():
    raise ValueError("Settings inventory changed")
for field in fields:
    schema = settings[field["key"]]
    if field["kind"] not in {v.get("type") for v in schema.get("anyOf", [schema])}:
        raise ValueError("Setting type changed for " + field["key"])
check("user/settings/editsettings", "Save account settings", media="application/json",
      fields=" ".join(settings), verb="PUT")
for group, key, create, field, control in [
    ("torrents", "torrent_id", "createtorrent", "magnet", "controltorrent"),
    ("usenet", "usenet_id", "createusenetdownload", "link", "controlusenetdownload"),
    ("webdl", "web_id", "createwebdownload", "link", None),
]:
    check(group + "/myitem", "Files", "id files")
    check(group + "/requestdl", "Playback and saving", f"token {key} file_id redirect")
    media = "application/x-www-form-urlencoded" if group == "webdl" else "multipart/form-data"
    check(group + "/" + create, "Add transfer", media=media, fields=field, verb="POST")
    if control:
        check(group + "/" + control, "Reannounce or resume" if group == "torrents" else "Pause or resume",
              media="application/json", fields="operation " + key, verb="POST")


# The 11 GET responses are directly consumed by Rust. Resolve local references,
# nullable file arrays and the two shapes allowed for an RSS result.
def resolve(schema):
    if "$ref" in schema:
        return schemas[schema["$ref"].rsplit("/", 1)[1]]
    return schema

def data_schema(route):
    operation = ops[f"GET /v1/api/{route}"]
    body = operation["responses"]["200"]["content"]["application/json"]["schema"]
    envelope = resolve(body)["properties"]
    if "success" not in envelope:
        raise ValueError(f"Missing success flag for {route}")
    return resolve(envelope["data"])

def expect_fields(route, model, names):
    properties = resolve(model)["properties"]
    missing = set(names.split()) - properties.keys()
    if missing:
        raise ValueError(f"Missing response fields for {route}: {sorted(missing)}")
    return properties

for route, names in [
    ("downloads/mylist", "download_type id created_at name download_state active progress size airlocked download_speed"),
    ("notifications/mynotifications", "title message"),
    ("integration/jobs", "file_name integration status"),
]:
    expect_fields(route, data_schema(route)["items"], names)
expect_fields("user/me", data_schema("user/me"), "email premium_expires_at settings")
rss = data_schema("rss/getfeeds")
for model in rss.get("oneOf", [rss]):
    expect_fields("rss/getfeeds", model.get("items", model), "name status last_checked")
for group in ("torrents", "usenet", "webdl"):
    detail = group + "/myitem"
    files = expect_fields(detail, data_schema(detail), "files")["files"]
    arrays = [s for s in files.get("anyOf", [files]) if s.get("type") == "array"]
    if not arrays:
        raise ValueError(f"Expected files array for {detail}")
    for array in arrays:
        expect_fields(detail, array["items"], "id name short_name size")
    if data_schema(group + "/requestdl").get("type") != "string":
        raise ValueError(f"Expected download URL for {group}")

retired = {k for k, op in ops.items() if op.get("deprecated")}
status = (f"{len(ops)} operations on {len(spec['paths'])} paths. "
          f"Boxvi uses {len(used)} operations. {len(ops)-len(used)-len(retired)} active operations "
          f"are outside the current feature set. {len(retired)} are deprecated. "
          f"All {len(fields)} account setting keys and base types match. Checked fields used in 11 GET responses.")
print(status)
if args.report:
    lines = [
        "# TorBox API coverage", "", status, "",
        "[Boxvi için eksik işlemler ve öncelikler](TORBOX-ONCELIKLER-TR.md)", "",
        f"OpenAPI SHA-256 `{hashlib.sha256(args.schema.read_bytes()).hexdigest()}`", "",
        "This is a static comparison against the [TorBox OpenAPI document](https://api.torbox.app/openapi.json). "
        "The table maps the requests in `core/src/lib.rs` and `core/src/services.rs`. "
        "A listed operation can have additional options that Boxvi does not expose.", "",
        "The checker compares a maintained request inventory with the schema. It verifies methods, "
        "required query names, submitted field names, content types and selected HTTP 200 response fields. It does not send credentials "
        "or prove live account behavior. The Usenet request model lists pause and resume, "
        "while its summary describes deletion only. Confirm those controls on a test account.", "",
        "Use `python3 scripts/audit-api.py openapi.json --report docs/TORBOX-API.md` from the project root. "
        "Add `--atlas path/to/atlas.md` to compare all method and path headings.", "",
        "| Method and path | Boxvi feature |", "|---|---|",
    ]
    for op in sorted(ops, key=lambda k: k.split()[1:]):
        label = used.get(op, "Deprecated" if op in retired else "Unused")
        item = ops[op]
        tag = quote(item.get("tags", ["default"])[0], safe="")
        link = f"https://api.torbox.app/docs#/{tag}/{item['operationId']}"
        lines.append(f"| [`{op}`]({link}) | {label} |")
    args.report.write_text("\n".join(lines)+"\n")
