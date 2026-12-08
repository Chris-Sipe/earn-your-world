"""Create the two Modrinth projects as drafts, with icon, description and gallery.

    $env:MODRINTH_TOKEN = "<personal access token with 'Create projects' and 'Write projects'>"
    python scripts/create_listing.py            # creates both drafts
    python scripts/create_listing.py --dry-run  # prints what would be sent

Nothing becomes public: drafts are only visible to you until you press "Submit for review" on the project page.
The project ids it prints go into the repository variables MODRINTH_ID and MODRINTH_LITE_ID.
"""
import json, os, pathlib, sys, urllib.error, urllib.parse, urllib.request, uuid

ROOT = pathlib.Path(__file__).resolve().parent.parent
API = "https://api.modrinth.com/v2"
REPO = "https://github.com/Chris-Sipe/earn-your-world"
DRY = "--dry-run" in sys.argv


def section(path, start, end=None):
    text = (ROOT / path).read_text(encoding="utf-8")
    text = text[text.index(start) + len(start):]
    return (text[:text.index(end)] if end else text).strip()


def field(path, name):
    for line in (ROOT / path).read_text(encoding="utf-8").splitlines():
        if line.startswith(f"**{name}"):
            return line.split(":**", 1)[1].strip()
    raise SystemExit(f"{path} has no {name} line")


def call(method, url, body=None, content_type=None):
    if DRY:
        print(method, url, f"({len(body or b'')} bytes)")
        return {"id": "dry-run"}
    request = urllib.request.Request(url, data=body, method=method, headers={
        "Authorization": os.environ["MODRINTH_TOKEN"],
        "User-Agent": "earn-your-world-listing-script",
        **({"Content-Type": content_type} if content_type else {}),
    })
    try:
        with urllib.request.urlopen(request) as response:
            raw = response.read()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as error:
        raise SystemExit(f"{method} {url} failed: {error.code} {error.read().decode(errors='replace')}")


def create(data, gallery):
    boundary = uuid.uuid4().hex
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"data\"\r\n"
            f"Content-Type: application/json\r\n\r\n{json.dumps(data)}\r\n--{boundary}--\r\n").encode()
    project = call("POST", f"{API}/project", body, f"multipart/form-data; boundary={boundary}")
    pid = project["id"]
    call("PATCH", f"{API}/project/{pid}/icon?ext=png", (ROOT / "docs/icon-512.png").read_bytes(), "image/png")
    for order, (file, title, featured) in enumerate(gallery):
        query = urllib.parse.urlencode({"ext": file.rsplit(".", 1)[1], "featured": str(featured).lower(),
                                        "title": title, "ordering": order})
        kind = "image/gif" if file.endswith(".gif") else "image/png"
        call("POST", f"{API}/project/{pid}/gallery?{query}", (ROOT / "docs" / file).read_bytes(), kind)
    print(f"{data['title']}: id {pid}  https://modrinth.com/project/{data['slug']}")
    return pid


if not DRY and not os.environ.get("MODRINTH_TOKEN"):
    raise SystemExit("Set MODRINTH_TOKEN first (see the top of this file).")

common = {"project_type": "mod", "license_id": "MIT", "is_draft": True, "initial_versions": [],
          "source_url": REPO, "issues_url": REPO + "/issues"}

mod = create({**common,
    "slug": "earn-your-world", "title": "Earn Your World",
    "description": field("docs/launch/modrinth.md", "Summary"),
    "body": section("docs/launch/modrinth.md", "## Description", "## Gallery captions"),
    "categories": ["adventure", "game-mechanics", "worldgen"],
    "client_side": "optional", "server_side": "required",
}, [
    ("growth.gif", "The world growing from one column to a 151 block square", True),
    ("screenshots/start.png", "Where every world begins", False),
    ("screenshots/side-31.png", "Thirty advancements in", False),
    ("screenshots/side-151.png", "A 151 block world, with the caves and ores your seed always had", False),
    ("screenshots/nether.png", "The Nether grows with you", False),
])

lite = create({**common,
    "slug": "earn-your-world-lite", "title": "Earn Your World Lite",
    "description": field("docs/launch/lite-datapack.md", "Summary"),
    "body": section("docs/launch/lite-datapack.md", "## Description"),
    "categories": ["adventure", "game-mechanics"],
    "client_side": "unsupported", "server_side": "required",
}, [])

print(f"\nNext:\n  gh variable set MODRINTH_ID --body {mod}\n  gh variable set MODRINTH_LITE_ID --body {lite}")
