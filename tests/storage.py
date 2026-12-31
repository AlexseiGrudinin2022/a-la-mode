"""Проверки на искусственно повреждённых данных только внутри отдельного проекта alamode-qa."""
import sys
import uuid
from functional import Client, DEMO
from resilience import db, compose, eventually, split, signature, require_qa


def test_storage():
    require_qa()
    user = Client()
    owner = user.enter()["id"]
    data = (DEMO / "02.png").read_bytes()
    first = split(user, data)
    query = f"SELECT object_key FROM media.photo_recipes WHERE owner_id={owner}"
    old_key = db(query)
    assert old_key
    db(f"UPDATE media.stored_files SET checksum='damaged' WHERE owner_id={owner} AND object_key=({query})")
    second = split(user, data)
    assert old_key != db(query) and signature(first) == signature(second)
    print("Повреждение контрольной суммы и новый анализ OK", flush=True)
    item = dict(name="Повтор", kind="JEANS", color="BLUE", style="CASUAL",
                favorite=False, draft=first[0]["draft"], presentation="PHOTO")
    batch = {"items": [item, dict(item, draft=second[0]["draft"])]}
    try:
        compose("stop", "minio")
        response = user.http.post("http://127.0.0.1:18080/api/items/batch", json=batch, timeout=100)
        assert response.status_code in (500, 503), response.status_code
        assert user.call("items?demo=false")["total"] == 0
    finally:
        compose("up", "--wait", "-d", "--no-build", "minio")
    result = user.call("items/batch", "POST", batch)
    assert len(result) == 2 and result == user.call("items/batch", "POST", batch)
    assert user.call("items?demo=false")["total"] == 2
    for row in result:
        user.call("items/" + str(row["id"]), "DELETE")
    db(f"UPDATE media.stored_files SET discard_after=now() WHERE owner_id={owner} AND discard_after IS NOT NULL")
    eventually(lambda: db(f"SELECT count(*) FROM media.stored_files WHERE owner_id={owner}") == "1")
    print("Отказ хранилища, отсутствие частичного набора, повтор и уборка OK", flush=True)
    item_id = int(result[0]["id"])
    photo = str(uuid.UUID(result[0]["photoId"]))
    event = str(uuid.UUID(db(f"SELECT id FROM media.inbox WHERE aggregate={item_id}")))
    db(f"""INSERT INTO wardrobe.outbox(id,target,aggregate,version,payload)
        SELECT '{event}','media-service',{item_id},1,json_build_object(
            'eventId','{event}', 'source','wardrobe-service', 'target','media-service',
            'type','GarmentDeleted','schemaVersion',1,'occurredAt',now(),'correlationId',gen_random_uuid(),
            'ownerId',{owner},'aggregateId',{item_id},'aggregateVersion',1,
            'payload',json_build_object('photoId','{photo}'))::text""")
    eventually(lambda: db(f"SELECT count(*) FROM wardrobe.outbox WHERE id='{event}'") == "0")
    assert db(f"SELECT count(*) FROM media.inbox WHERE aggregate={item_id}") == "1"
    print("Повторная доставка после потери подтверждения OK")


if __name__ == "__main__":
    if "--isolated" not in sys.argv:
        raise SystemExit("Требуется --isolated и тестовый стенд alamode-qa")
    test_storage()
