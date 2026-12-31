"""Destructive fault simulation only within the dedicated, disposable alamode-qa Compose project."""
import hashlib
import io
import json
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor

from functional import Client, DEMO
from fixture import group


def compose(*args):
    return subprocess.check_output(["docker", "compose", "-p", "alamode-qa", *args], text=True, timeout=160)


def db(query):
    return compose("exec", "-T", "db", "psql", "-U", "lookbook", "-XAt", "-v", "ON_ERROR_STOP=1",
                   "-c", query).strip()


def eventually(test, attempts=60):
    for _ in range(attempts):
        if test():
            return
        time.sleep(2)
    raise AssertionError("Ожидаемое состояние не достигнуто")


def split(client, data):
    return client.upload("previews/split", data)


def signature(items):
    return hashlib.sha256(json.dumps([{k: v for k, v in i.items() if k != "draft"} for i in items],
                                     sort_keys=True).encode()).hexdigest()


def require_qa():
    assert "alamode-qa-api-gateway-1" in compose("ps", "--format", "{{.Name}}")
    config = json.loads(compose("config", "--format", "json"))
    assert any(port["published"] == "18080" for port in config["services"]["nginx"]["ports"])
    for component in ("db", "minio"):
        assert any("/db/alamode-qa/v2/" in v["source"].replace(chr(92), "/")
                   for v in config["services"][component]["volumes"])


def check_saved_look_removal(user, owner):
    plan = dict(occasion="WALK", variant=0, demo=True, season="SUMMER", temperature=22)
    items = user.call("suggestions", "POST", plan)["items"]
    plan.pop("variant")
    look = user.call("looks", "POST", dict(plan, items=[item["id"] for item in items]))
    stored = f"SELECT count(*) FROM outfit.looks WHERE id={look['id']} AND owner_id={owner}"
    assert db(stored) == "1"
    removed = items[0]["id"]
    user.call(f"items/{removed}", "DELETE")
    eventually(lambda: db(stored) == "0")
    assert db(f"SELECT count(*) FROM outfit.inbox WHERE aggregate={removed}") == "1"
    assert user.call("looks?demo=true") == []
    print("Saved look invalidation OK")


def check():
    require_qa()
    user = Client()
    owner = user.enter()["id"]
    single = (DEMO / "02.png").read_bytes()
    output = io.BytesIO()
    group().save(output, "PNG")
    data = output.getvalue()
    one = split(user, single)
    pieces = split(user, data)
    assert len(one) == 1 and len(pieces) > 1
    print("Items detected", len(pieces))
    edit = dict(name="Повтор", kind="JEANS", color="BLUE", style="CASUAL",
                favorite=False, draft=one[0]["draft"], presentation="PHOTO")
    a = user.call("items", "POST", edit)
    assert a == user.call("items", "POST", edit)
    assert user.call("items?demo=false")["total"] == 1
    photo = "photos/" + a["photoId"]
    raw = user.call(photo)
    climate = user.call("config")["normal"]
    assert climate and climate["source"] == "NORMAL"
    lookup = "purchases/matches?product=knit&style=CASUAL&air=COLD"
    online = user.call(lookup)
    assert online["neural"] and online["query"] and online["marketplace"] == "Ozon"
    try:
        compose("stop", "ai-service", "weather-service")
        fallback = user.call(lookup)
        assert not fallback["neural"] and fallback["search"].startswith("https://www.ozon.ru/search/")
        print("Neural selection and search fallback without AI OK", flush=True)
        compose("restart", "media-service")
        compose("up", "--no-build", "-d", "--wait", "media-service")
        cached = user.call("config")["normal"]
        # At a local hour boundary the previous climate snapshot may already have expired.
        assert cached is None or cached == climate
        eventually(lambda: user.http.get("http://127.0.0.1:18080/api/" + photo, timeout=5).content == raw)
        for image, initial in [(single, one), (data, pieces)]:
            repeated = split(user, image)
            assert signature(initial) == signature(repeated)
            assert not ({p["draft"] for p in initial} & {p["draft"] for p in repeated})
        with ThreadPoolExecutor(max_workers=2) as pool:
            clients = [Client(), Client()]
            for client in clients:
                client.http.cookies.update(user.http.cookies)
                client.token()
            results = list(pool.map(lambda c: split(c, single), clients))
            assert results[0][0]["draft"] != results[1][0]["draft"]
        user.call("previews/split", "POST", photo=(DEMO / "07.png").read_bytes(), status=503)
        user.call("previews/split", "POST", photo=b"invalid", status=400)
        stranger = Client()
        stranger.enter()
        stranger.call("previews/split", "POST", photo=single, status=503)
        print("Exact, group, owner, concurrent, reboot, new image OK", flush=True)
        compose("stop", "media-service")
        user.call("items/" + str(a["id"]), "DELETE")
        assert user.call("items?demo=false")["total"] == 0
        assert int(db(f"SELECT count(*) FROM wardrobe.outbox WHERE payload::json->>'ownerId'='{owner}'")) >= 1
        compose("restart", "wardrobe-service")
        compose("up", "--no-build", "--no-deps", "-d", "--wait", "wardrobe-service")
        # A cold wardrobe cannot invent a temperature while the weather service is down.
        cold = user.call("config")
        assert cold["normal"] is None and cold["season"]
        print("Cold start without weather OK")
    finally:
        compose("up", "-d", "--no-build", "--wait", "wardrobe-service", "media-service", "weather-service", "ai-service")
    eventually(lambda: db(f"SELECT count(*) FROM wardrobe.outbox WHERE payload::json->>'ownerId'='{owner}'") == "0")
    eventually(lambda: user.call("config")["normal"] is not None)
    user.call(photo, status=404)
    assert db(f"SELECT count(*) FROM media.inbox WHERE aggregate={a['id']}") == "1"
    eventually(lambda: db(f"SELECT count(*) FROM media.stored_files WHERE owner_id={owner} AND object_key LIKE '%/photos/%'") == "0")
    print("Event delivery, restart and cleanup OK")
    check_saved_look_removal(user, owner)


if __name__ == "__main__":
    if "--isolated" not in sys.argv:
        raise SystemExit("Требуется --isolated и тестовый стенд alamode-qa")
    check()
