#!/usr/bin/env python3
"""Talks to the Modrinth API for the Modrinth workflow.

  modrinth.py description README.md
      Replaces the project's description with the file's contents.
  modrinth.py publish VERSION CHANNEL CHANGELOG_FILE JAR...
      Uploads one Modrinth version per jar. The jar's Minecraft version is read from its name
      (reizo-fabric-<minecraft>-<version>.jar).

Needs MODRINTH_TOKEN and MODRINTH_PROJECT (the project's slug or id) in the environment.
"""
import json
import os
import re
import sys
import urllib.error
import urllib.request
import uuid

API = "https://api.modrinth.com/v2"
API_V3 = "https://api.modrinth.com/v3"
# Reizo only runs in the player's game. Modrinth keeps this per version (API v3 only).
ENVIRONMENT = "client_only"
TOKEN = os.environ["MODRINTH_TOKEN"]
PROJECT = os.environ["MODRINTH_PROJECT"]
USER_AGENT = "reizo-release-workflow"
# Mods Reizo needs, by Modrinth slug. A slug Modrinth doesn't know is skipped with a warning.
REQUIRED = ["fabric-api", "fabric-language-kotlin", "oneconfig", "polycompose"]
# Shown on the page but never installed by launchers.
OPTIONAL = ["oneclient-modpack"]


def call(method, path, body=None, content_type="application/json", api=API):
    data = json.dumps(body).encode() if content_type == "application/json" and body is not None else body
    request = urllib.request.Request(api + path, data=data, method=method)
    request.add_header("Authorization", TOKEN)
    request.add_header("User-Agent", USER_AGENT)
    if data is not None:
        request.add_header("Content-Type", content_type)
    try:
        with urllib.request.urlopen(request) as response:
            text = response.read().decode()
            return json.loads(text) if text else None
    except urllib.error.HTTPError as error:
        sys.exit(f"{method} {path} failed: {error.code} {error.read().decode()}")


def project_id(slug):
    # Authenticated, so the project itself is found while it is still a draft or under review.
    request = urllib.request.Request(
        f"{API}/project/{slug}", headers={"User-Agent": USER_AGENT, "Authorization": TOKEN}
    )
    try:
        with urllib.request.urlopen(request) as response:
            return json.load(response)["id"]
    except urllib.error.HTTPError:
        print(f"::warning::{slug} is not on Modrinth, so it is not listed as a dependency")
        return None


def set_environment(version_id):
    # Needs the token's "Write versions" scope. Without it the upload still goes on, with a warning.
    try:
        call("PATCH", f"/version/{version_id}", {"environment": ENVIRONMENT}, api=API_V3)
    except SystemExit as error:
        print(f"::warning::Could not mark {version_id} as {ENVIRONMENT}: {error}")


def description(path):
    with open(path, encoding="utf-8") as file:
        call("PATCH", f"/project/{PROJECT}", {"body": file.read()})
    print("Description updated")


def publish(version, channel, changelog_path, jars):
    with open(changelog_path, encoding="utf-8") as file:
        changelog = file.read().strip()
    target = project_id(PROJECT) or sys.exit(f"Project {PROJECT} not found")
    dependencies = [
        {"project_id": pid, "dependency_type": "required"}
        for pid in (project_id(slug) for slug in REQUIRED)
        if pid
    ] + [
        {"project_id": pid, "dependency_type": "optional"}
        for pid in (project_id(slug) for slug in OPTIONAL)
        if pid
    ]
    existing = {v["version_number"]: v["id"] for v in call("GET", f"/project/{target}/version")}
    for jar in jars:
        name = os.path.basename(jar)
        match = re.fullmatch(r"reizo-fabric-(.+)-" + re.escape(version) + r"\.jar", name)
        if not match:
            sys.exit(f"Can't read the Minecraft version from {name}")
        minecraft = match.group(1)
        number = f"{version}_{minecraft}"
        if number in existing:
            set_environment(existing[number])
            print(f"{number} is already on Modrinth, skipped")
            continue
        data = {
            "project_id": target,
            "name": f"v{version} for {minecraft}",
            "version_number": number,
            "changelog": changelog,
            "dependencies": dependencies,
            "game_versions": [minecraft],
            "version_type": channel,
            "loaders": ["fabric"],
            "featured": channel == "release",
            "file_parts": ["file"],
            "primary_file": "file",
        }
        boundary = uuid.uuid4().hex
        with open(jar, "rb") as file:
            content = file.read()
        body = b"".join([
            f"--{boundary}\r\nContent-Disposition: form-data; name=\"data\"\r\n"
            f"Content-Type: application/json\r\n\r\n{json.dumps(data)}\r\n".encode(),
            f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"{name}\"\r\n"
            f"Content-Type: application/java-archive\r\n\r\n".encode(),
            content,
            f"\r\n--{boundary}--\r\n".encode(),
        ])
        created = call("POST", "/version", body, f"multipart/form-data; boundary={boundary}")
        set_environment(created["id"])
        print(f"Published {data['version_number']}")


if __name__ == "__main__":
    command, *args = sys.argv[1:]
    if command == "description":
        description(*args)
    elif command == "publish":
        publish(args[0], args[1], args[2], args[3:])
    else:
        sys.exit(f"Unknown command {command}")
