"""Pick components from the actual push/PR diff, including renames and merge commits."""
import json
import os
import subprocess
from pathlib import Path


def select(paths):
    workflow = {".github/workflows/build.yml", ".github/changes.py"}
    everything = bool(paths & workflow)
    clients = everything or ".github/release.sh" in paths
    both = everything or bool(paths & {"docker-compose.yml", "compose.registry.yml", ".github/publish-image.sh"})
    return {
        "backend": both or any(p.startswith("backend/") for p in paths),
        "frontend": both or any(p.startswith("frontend/") for p in paths),
        "android": clients or any(p.startswith("clients/android/") for p in paths),
        "windows": clients or any(p.startswith(("clients/windows/", "clients/windows-tests/")) for p in paths),
    }


def changed_paths():
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text(encoding="utf-8"))
    before = event.get("before") or event.get("pull_request", {}).get("base", {}).get("sha")
    if not before or before == "0" * 40:
        return {".github/workflows/build.yml"}
    diff = subprocess.check_output(
        ["git", "diff", "--no-renames", "--name-only", "-z", before, os.environ["GITHUB_SHA"], "--"]
    )
    return set(os.fsdecode(diff).split("\0"))


if __name__ == "__main__":
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        for component, changed in select(changed_paths()).items():
            print(f"{component}={str(changed).lower()}", file=output)
            print(component, "build" if changed else "unchanged")
