"""Сквозной тест только для отдельного локального Compose. Зависимость — requests."""
import hashlib
import json
import os
import secrets
import sys
import time
import uuid
from pathlib import Path
import requests

BASE = "http://127.0.0.1:18080/api/"
REPORT = {}
DEMO = Path("services/media-service/src/main/resources/demo")
PASSWORD = secrets.token_hex(14)


class Client:
    def __init__(self):
        self.http = requests.Session()
        self.token()

    def token(self):
        session = self.call("auth/session")
        self.http.headers["X-CSRF-TOKEN"] = session["csrf"]
        return session

    def call(self, path, method="GET", body=None, status=None, photo=None):
        files = {"file": ("sample.png", photo, "image/png")} if photo else None
        response = self.http.request(method, BASE + path, json=body, files=files, timeout=100)
        if status:
            assert response.status_code == status, (path, response.status_code, status)
        else:
            assert response.ok, (path, response.status_code, response.text[:200])
        if "json" in response.headers.get("content-type", "") and response.content:
            return response.json()
        return response.content

    def enter(self, admin=False):
        self.call("auth/login" if admin else "auth/register", "POST", {
            "login": "admin" if admin else "check-" + secrets.token_hex(5),
            "password": os.environ["APP_ADMIN_PASSWORD"] if admin else PASSWORD,
        })
        return self.token()["account"]

    def upload(self, path, photo):
        start = time.monotonic()
        result = self.call(path, "POST", photo=photo)
        print(path, round(time.monotonic() - start, 3), "s", flush=True)
        return result


def compare():
    admin, user, other = Client(), Client(), Client()
    user.call("config", status=401)
    assert admin.enter(True)["role"] == "ADMIN"
    user.call("openapi", status=401)
    for private in ("gateway-schema", "v3/api-docs", "swagger-ui/index.html", "internal/v1/settings"):
        response = user.http.get(BASE[:-4] + private, timeout=10)
        assert response.status_code == 404, private
    schema = admin.call("openapi")
    assert "/api/items" in schema["paths"] and all(p.startswith("/api/") for p in schema["paths"])
    account = user.enter()
    other.enter()
    assert account["role"] == "VISITOR"
    user.call("openapi", status=403)
    user.call("admin/settings", status=403)
    path = "admin/users/" + str(account["id"]) + "/role"
    for role, status in [("ADMIN", 200), ("VISITOR", 403)]:
        admin.call(path, "PUT", {"role": role})
        user.call("admin/users", status=status)
        user.call("openapi", status=status)
    assert user.http.post(BASE + "items", headers={"X-CSRF-TOKEN": "invalid"}, timeout=10).status_code == 403
    REPORT["accounts"] = "registration, CSRF, live roles, restrictions"
    settings = admin.call("admin/settings")["settings"]
    admin.call("admin/settings", "PUT", settings)
    admin.call("admin/settings", "PUT", settings, 409)
    conf = user.call("config")
    personal = {"inherited": False, "version": conf["folderVersion"], "categories": conf["categories"]}
    folders = user.call("categories", "PUT", personal)
    assert not folders["inherited"]
    user.call("categories", "PUT", personal, 409)
    REPORT["events"] = [item["id"] for item in conf["occasions"]]
    demo = user.call("items?demo=true")
    assert demo["total"] == 12
    page = user.call("items?demo=true&page=1&size=3")
    assert page["total"] == demo["total"] and page["items"] == demo["items"][3:6]
    REPORT["demo"] = sorted(x["kind"] for x in demo["items"])
    weather = user.call("weather", "POST", {"city": "Москва", "offline": True, "offset": 180})
    assert weather["temperature"] is not None
    REPORT["offline"] = True
    plan = {"occasion": "WALK", "variant": 0, "demo": True, "season": "SUMMER", "temperature": 22}
    suggestion = user.call("suggestions", "POST", plan)
    assert suggestion["items"] and not suggestion["missing"]
    ids = [x["id"] for x in suggestion["items"]]
    png = user.call("collages?items=" + ",".join(map(str, ids)))
    assert png.startswith(b"\x89PNG")
    REPORT["collage"] = hashlib.sha256(png).hexdigest()
    look = user.call("looks", "POST", {k: v for k, v in dict(plan, items=ids).items() if k != "variant"})
    assert user.call("looks?demo=true")[0]["id"] == look["id"]
    user.call("looks/" + str(look["id"]), "DELETE")
    plan["demo"] = False
    missing = user.call("suggestions", "POST", plan)
    assert not missing["items"] and missing["suggestions"]
    need = missing["suggestions"][0]
    assert "url" not in need and need["search"].startswith("https://www.ozon.ru/search/")
    assert all("url" not in rule and "keywords" in rule for rule in settings["offers"])
    user.call("purchases/matches?product=unknown", status=400)
    user.call("purchases/matches?product=knit&store=unconfigured", status=400)
    order = {"product": need["id"], "demo": False, "bought": False,
             "style": need["style"], "air": need["air"]}
    purchase = user.call("purchases", "PUT", order)
    assert purchase["product"]["style"] == need["style"] and purchase["product"]["air"] == need["air"]
    assert user.call("purchases", "PUT", dict(order, bought=True))["bought"]
    assert other.call("purchases?demo=false") == []
    user.call("purchases/" + str(purchase["id"]), "DELETE")
    REPORT["looks"] = "generation, save, delete, purchases"
    # Перекрывающиеся ботинки составляют одну пару, в том числе при повторе из MinIO.
    pair = (DEMO / "10.png").read_bytes()
    boots, = user.upload("previews/split", pair)
    replay, = user.upload("previews/split", pair)
    assert boots["kind"] == "BOOTS" and replay["image"] == boots["image"]
    assert replay["draft"] != boots["draft"]
    data = (DEMO / "02.png").read_bytes()
    preview, = user.upload("previews/split", data)
    repeat, = user.upload("previews/split", data)
    assert preview["image"] == repeat["image"] and preview["draft"] != repeat["draft"]
    REPORT["preview"] = [preview["kind"], preview["color"], hashlib.sha256(preview["image"].encode()).hexdigest()]
    edit = dict(name="Джинсы", kind="JEANS", color="BLUE", style="CASUAL", favorite=False,
                draft=preview["draft"], presentation="PHOTO")
    other.call("items", "POST", edit, 410)
    user.call("items/batch", "POST", {"items": [edit, dict(edit, draft=str(uuid.uuid4()))]}, 410)
    assert user.call("items?demo=false")["total"] == 0
    a, b = user.call("items/batch", "POST", {"items": [edit, dict(edit, draft=repeat["draft"])]})
    garment, photo = "items/" + str(a["id"]), "photos/" + a["photoId"]
    category = next(c for c in folders["categories"] if "JEANS" in c["kinds"])
    assigned = user.call(garment, "PUT", dict(edit, draft=None, categoryId=category["id"]))
    assert assigned["categoryId"] == category["id"]
    remaining = [c for c in folders["categories"] if c != category]
    user.call("categories", "PUT", dict(folders, categories=remaining))
    assert all(not item.get("categoryId") for item in user.call("items?demo=false")["items"])
    assert user.call(garment + "/favorite?value=true", "PUT")["favorite"]
    literal = "O'Neil & <b>джинсы</b>"
    assert user.call(garment, "PUT", dict(edit, draft=None, name=literal))["name"] == literal
    assert any(row["name"] == literal for row in user.call("items?demo=false")["items"])
    other.call(garment, "PUT", dict(edit, draft=None), status=404)
    old = user.call(photo + "?view=PHOTO")
    other.http.headers.update({"X-Owner": str(account["id"]), "X-Role": "ADMIN"})
    other.call("admin/users", status=403)
    other.call(photo, status=404)
    draft = user.upload("previews/retouch", (DEMO / "03.png").read_bytes())
    user.call(garment, "PUT", dict(edit, draft=draft["draft"]))
    assert [v["number"] for v in user.call(photo + "/versions")] == [2, 1]
    assert user.call(photo + "/versions/1") == old and user.call(photo + "/versions/2") != old
    other.call(photo + "/versions/1", status=404)
    user.call(garment, "DELETE")
    user.call("items/" + str(b["id"]), "DELETE")
    assert user.call("items?demo=false")["total"] == 0
    user.call(photo, status=404)
    REPORT["items"] = "batch rollback, favorite, history, owner, delete"
    user.call("auth/logout", "POST")
    user.call("config", status=401)
    return REPORT


if __name__ == "__main__":
    if "--isolated" not in sys.argv:
        raise SystemExit("Требуется --isolated и пустой тестовый стенд на 18080")
    print(json.dumps(compare(), sort_keys=True, ensure_ascii=False))
