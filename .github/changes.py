"""Pick components from the actual push/PR diff, including renames and merge commits."""
import json
import os
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path


def graph():
    """Вычисляем связи из самого реактора, включая транзитивных потребителей."""
    modules = {}
    ns = {"m": "http://maven.apache.org/POM/4.0.0"}
    for root in ("services", "service-dependencies"):
        for pom in Path(root).glob("*/pom.xml"):
            tree = ET.parse(pom)
            modules[pom.parent.name] = {
                node.findtext("m:artifactId", namespaces=ns)
                for node in tree.findall("m:dependencies/m:dependency", ns)
                if node.findtext("m:groupId", namespaces=ns) == "ru.lookbook"
            }
    return modules


def select(paths):
    workflow = {".github/workflows/build.yml", ".github/changes.py", ".github/test_changes.py"}
    everything = bool(paths & workflow)
    # Для полного выпуска клиентов есть отдельный ручной запуск.
    clients = ".github/release.sh" in paths
    images = everything or bool(paths & {"docker-compose.yml", "compose.registry.yml", ".github/publish-image.sh"})
    rebuild = images or bool(paths & {"pom.xml", "service-dependencies/pom.xml", ".dockerignore", "Dockerfile"})
    modules = graph()
    dirty = set()
    for path in paths:
        if path.startswith(("services/", "service-dependencies/")):
            # README модуля не входит в Docker-контекст. Ресурсы внутри src учитываются.
            if path.count("/") == 2 and path.endswith("/README.md"):
                continue
            name = path.split("/")[1]
            if name in {"build-rules", "service-parent"} or name not in modules:
                rebuild = True
            dirty.add(name)
        elif path.startswith(("deploy/", "tests/")):
            rebuild = True
    while True:
        targets = {name for name, deps in modules.items() if dirty & deps}
        if targets <= dirty:
            break
        dirty |= targets
    services = sorted(p.parent.name for p in Path("services").glob("*/pom.xml")
                      if rebuild or p.parent.name in dirty)
    return {
        "services": services,
        "backend": bool(services),
        "frontend": images or any(p.startswith("frontend/") for p in paths),
        "android": clients or any(p.startswith("clients/android/") for p in paths),
        "windows": clients or any(p.startswith(("clients/windows/", "clients/windows-tests/")) for p in paths),
    }


def changed_paths():
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text(encoding="utf-8"))
    before = event.get("before") or event.get("pull_request", {}).get("base", {}).get("sha")
    if not before or before == "0" * 40:
        return {".github/workflows/build.yml", ".github/release.sh"}
    diff = subprocess.check_output(
        ["git", "diff", "--no-renames", "--name-only", "-z", before, os.environ["GITHUB_SHA"], "--"]
    )
    return set(os.fsdecode(diff).split("\0"))


if __name__ == "__main__":
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        for component, changed in select(changed_paths()).items():
            print(f'{component}={json.dumps(changed, separators=(",", ":"))}', file=output)
            print(component, "build" if changed else "unchanged")
