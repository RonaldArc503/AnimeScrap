"""Read-only query/load contract against seeded LOCAL Firestore; never contacts a real project.

Run with firebase emulators:exec --project demo-anime-dubbed --only firestore
and a local emulator config. JVM tests cover the app's cache/backoff/merge behavior.
"""
import concurrent.futures
import json
import os
import threading
import time
import urllib.request

HOST = os.environ.get("FIRESTORE_EMULATOR_HOST", "")
if not HOST.startswith(("127.0.0.1:", "localhost:")):
    raise SystemExit("Refusing to run without a local FIRESTORE_EMULATOR_HOST")
PROJECT = "demo-anime-dubbed"
BASE = f"http://{HOST}/v1/projects/{PROJECT}/databases/(default)/documents"
PAGE_SIZE = 24
CLIENTS = 256


def request(url, payload, method="POST"):
    body = json.dumps(payload).encode()
    req = urllib.request.Request(url, body, {"Content-Type": "application/json"}, method=method)
    with urllib.request.urlopen(req, timeout=45) as response:
        return json.load(response)


def encode(value):
    if isinstance(value, bool):
        return {"booleanValue": value}
    return {"stringValue": str(value)}


def seed(index):
    title = f"Synthetic {index:03}"
    dub = index < 40
    for key, slug in [(f"canon_synthetic_{index:03}", f"canon_synthetic_{index:03}"),
                      (f"synthetic_{index:03}", f"synthetic-{index:03}")]:
        fields = {"title": title, "slug": slug, "hasDub": dub, "source": "animeav1"}
        request(f"{BASE}/catalogo_audio/{key}", {"fields": {k: encode(v) for k, v in fields.items()}}, "PATCH")
    request(f"{BASE}/catalogo_metadata/canon_synthetic_{index:03}",
            {"fields": {"poster": encode(f"https://images.test/{index}.jpg")}}, "PATCH")


def run_query(collection, where, limit=24, after=None):
    query = {"from": [{"collectionId": collection}], "where": where,
             "orderBy": [{"field": {"fieldPath": "__name__"}, "direction": "ASCENDING"}], "limit": limit}
    if after is not None:
        query["startAt"] = {"values": [{"referenceValue": f"projects/{PROJECT}/databases/(default)/documents/{collection}/{after}"}],
                            "before": False}
    rows = request(f"{BASE}:runQuery", {"structuredQuery": query})
    return [row["document"] for row in rows if "document" in row]


def field_filter(field, operation, value):
    return {"fieldFilter": {"field": {"fieldPath": field}, "op": operation, "value": value}}


barrier = threading.Barrier(CLIENTS)


def cold_client(index):
    barrier.wait(timeout=30)
    first = run_query("catalogo_audio", field_filter("hasDub", "EQUAL", {"booleanValue": True}))
    assert len(first) == PAGE_SIZE
    assert all(doc["fields"]["hasDub"]["booleanValue"] for doc in first)
    titles = [doc["fields"]["title"]["stringValue"] for doc in first[:10]]
    aliases = run_query("catalogo_audio", field_filter("title", "IN", {"arrayValue": {"values": [encode(t) for t in titles]}}))
    assert len(aliases) <= PAGE_SIZE
    assert all(doc["fields"]["title"]["stringValue"] in titles for doc in aliases)
    ids = [doc["name"] for doc in first[:10]]
    # Metadata uses the same document IDs, not a lookup request per anime.
    metadata_ids = [name.replace("/catalogo_audio/", "/catalogo_metadata/") for name in ids]
    metadata = run_query("catalogo_metadata", field_filter("__name__", "IN", {
        "arrayValue": {"values": [{"referenceValue": name} for name in metadata_ids]}}), 10)
    assert len(metadata) == 10
    return len(first) + len(aliases) + len(metadata)


with concurrent.futures.ThreadPoolExecutor(max_workers=16) as workers:
    list(workers.map(seed, range(48)))

# Check cursor boundaries and false records before the concurrent cold read.
first = run_query("catalogo_audio", field_filter("hasDub", "EQUAL", {"booleanValue": True}))
next_page = run_query("catalogo_audio", field_filter("hasDub", "EQUAL", {"booleanValue": True}), after=first[-1]["name"].split("/")[-1])
assert not ({doc["name"] for doc in first} & {doc["name"] for doc in next_page})
assert all(doc["fields"]["hasDub"]["booleanValue"] for doc in next_page)

started = time.monotonic()
with concurrent.futures.ThreadPoolExecutor(max_workers=CLIENTS) as workers:
    reads = list(workers.map(cold_client, range(CLIENTS)))
print(json.dumps({"environment": "local Firestore emulator", "clients": CLIENTS, "completed": len(reads),
                  "query_requests": len(reads) * 3, "returned_documents": sum(reads),
                  "max_documents_per_client": max(reads), "seconds": round(time.monotonic() - started, 3),
                  "production_load_test": False}))
