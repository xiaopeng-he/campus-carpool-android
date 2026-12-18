"""Loopback-only backend for the two-emulator carpool demo."""

import argparse
import base64
import hashlib
import hmac
import json
import sqlite3
import time
import uuid
from contextlib import closing
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path


ACCOUNTS = {
    "Basic " + base64.b64encode(f"{name}:campus123".encode()).decode(): name
    for name in ("demo_a", "demo_b")
}
PLACES = {
    "fengtai", "liuliqiao", "west", "garden", "books", "mall", "museum",
    "fangshan-tianjie", "summer-palace", "palace-museum",
}
DAY = 86_400_000
BEIJING_OFFSET = 8 * 3_600_000
RIDE_QUERY = """SELECT r.id, r.ownerId, r.originId, r.placeId, r.departureAt,
    r.latestDepartureAt, r.meetingPoint, r.capacity, r.groupSize, r.cancelled,
    r.window, r.air, r.luggage, r.note,
    (SELECT COUNT(*) FROM applications WHERE rideId=r.id AND status='CONFIRMED') AS confirmed
    FROM rides r"""
SCHEMA = """
CREATE TABLE IF NOT EXISTS rides (
    id INTEGER PRIMARY KEY,
    ownerId TEXT NOT NULL, originId TEXT NOT NULL, placeId TEXT NOT NULL,
    departureAt INTEGER NOT NULL, latestDepartureAt INTEGER NOT NULL,
    meetingPoint TEXT NOT NULL, capacity INTEGER NOT NULL CHECK(capacity BETWEEN 1 AND 3),
    groupSize INTEGER NOT NULL, window TEXT NOT NULL, air TEXT NOT NULL, luggage TEXT NOT NULL,
    note TEXT NOT NULL, requestId TEXT NOT NULL, cancelled INTEGER NOT NULL DEFAULT 0,
    UNIQUE(ownerId, requestId)
);
CREATE TABLE IF NOT EXISTS applications (
    id INTEGER PRIMARY KEY, rideId INTEGER NOT NULL REFERENCES rides(id),
    applicantId TEXT NOT NULL, createdAt INTEGER NOT NULL, status TEXT NOT NULL,
    UNIQUE(rideId, applicantId)
);
CREATE TABLE IF NOT EXISTS group_messages (
    id INTEGER PRIMARY KEY, rideId INTEGER NOT NULL REFERENCES rides(id) ON DELETE CASCADE,
    senderId TEXT NOT NULL, kind TEXT NOT NULL, text TEXT, latitude REAL, longitude REAL,
    createdAt INTEGER NOT NULL, photo BLOB, digest TEXT
);
CREATE INDEX IF NOT EXISTS group_history ON group_messages(rideId,id);
"""


class Rejected(Exception):
    pass


def require(valid, message):
    if not valid:
        raise Rejected(message)


def get_ride(db, ride_id):
    row = db.execute(RIDE_QUERY + " WHERE r.id=?", (ride_id,)).fetchone()
    require(row is not None, "拼车帖子不存在。")
    return dict(row)


def get_application(db, application_id):
    row = db.execute("SELECT * FROM applications WHERE id=?", (application_id,)).fetchone()
    require(row is not None, "报名记录不存在。")
    return row


def require_upcoming(ride, now):
    require(not ride["cancelled"], "这条拼车已取消。")
    require(ride["latestDepartureAt"] > now, "这条拼车已到最晚出发时间。")


def require_owner(ride, account):
    require(ride["ownerId"] == account, "只有发起人可以管理这条拼车。")


def publish(db, account, body, now):
    request_id = str(uuid.UUID(body["requestId"]))
    row = db.execute("SELECT id FROM rides WHERE ownerId=? AND requestId=?",
                     (account, request_id)).fetchone()
    if row:
        return row["id"]
    origin, destination = body["originId"], body["placeId"]
    require(origin in PLACES and destination in PLACES and origin != destination,
            "请选择不同的出发地和目的地。")
    earliest, latest = body["departureAt"], body["latestDepartureAt"]
    require(type(earliest) is int and type(latest) is int and earliest > now,
            "请选择未来的出发时间。")
    require(earliest <= latest and (earliest + BEIJING_OFFSET) // DAY == (latest + BEIJING_OFFSET) // DAY,
            "最早和最晚出发时间须在同一天，且最晚时间不能早于最早时间。")
    meeting, note = body["meetingPoint"].strip(), body["note"].strip()
    require(1 <= len(meeting) <= 60, "请输入 1 至 60 字的集合点。")
    require(len(note) <= 80, "同行备注最多 80 字。")
    group, occupied = body["people"], body["occupied"]
    require(type(group) is int and type(occupied) is int and 1 <= group <= occupied < 4,
            "占座数须不少于同行人数，并至少留一个座位。")
    window, air, luggage = body["window"], body["air"], body["luggage"]
    require(window in {"DISCUSS", "OPEN", "CLOSED"} and air in {"DISCUSS", "ON", "OFF"}
            and luggage in {"DISCUSS", "BACKPACK", "SUITCASE", "MULTIPLE"}, "同行偏好无效。")
    return db.execute("""INSERT INTO rides
        (ownerId,originId,placeId,departureAt,latestDepartureAt,meetingPoint,capacity,
        groupSize,window,air,luggage,note,requestId) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)""",
        (account, origin, destination, earliest, latest, meeting, 4 - occupied,
         group, window, air, luggage, note, request_id)).lastrowid


def apply(db, account, ride_id, now):
    ride = get_ride(db, ride_id)
    require(ride["ownerId"] != account, "你是这条拼车的发起人。")
    existing = db.execute("SELECT * FROM applications WHERE rideId=? AND applicantId=?",
                          (ride_id, account)).fetchone()
    if existing and existing["status"] in ("PENDING", "CONFIRMED"):
        return existing["id"]
    require(existing is None, "你已经申请过这条拼车。")
    require_upcoming(ride, now)
    require(ride["confirmed"] < ride["capacity"], "这条拼车已满员。")
    return db.execute("INSERT INTO applications(rideId,applicantId,createdAt,status) VALUES(?,?,?,'PENDING')",
                      (ride_id, account, now)).lastrowid


def confirm(db, account, application_id, now):
    application = get_application(db, application_id)
    ride = get_ride(db, application["rideId"])
    require_owner(ride, account)
    require(not ride["cancelled"], "这条拼车已取消。")
    if application["status"] == "CONFIRMED":
        return
    require_upcoming(ride, now)
    require(application["status"] == "PENDING", "这条申请已结束。")
    require(ride["confirmed"] < ride["capacity"], "这条拼车已满员。")
    db.execute("UPDATE applications SET status='CONFIRMED' WHERE id=?", (application_id,))
    if ride["confirmed"] + 1 == ride["capacity"]:
        db.execute("UPDATE applications SET status='NOT_SELECTED' WHERE rideId=? AND status='PENDING'",
                   (ride["id"],))


def cancel(db, account, ride_id, now):
    ride = get_ride(db, ride_id)
    require_owner(ride, account)
    if not ride["cancelled"]:
        require_upcoming(ride, now)
        db.execute("UPDATE rides SET cancelled=1 WHERE id=?", (ride_id,))


def withdraw(db, account, application_id):
    application = get_application(db, application_id)
    require(application["applicantId"] == account, "只能撤回自己的申请。")
    require(not get_ride(db, application["rideId"])["cancelled"], "这条拼车已取消。")
    if application["status"] != "WITHDRAWN":
        require(application["status"] == "PENDING", "只能撤回待确认的申请。")
        db.execute("UPDATE applications SET status='WITHDRAWN' WHERE id=?", (application_id,))


def rows(db, sql, params):
    return [dict(row) for row in db.execute(sql, params)]


def group_action(db, account, action, body, now):
    ride = get_ride(db, body["id"])
    rid = ride["id"]
    members = [ride["ownerId"]] + [row[0] for row in db.execute(
        "SELECT applicantId FROM applications WHERE rideId=? AND status='CONFIRMED' ORDER BY id", (rid,))]
    require(account in members, "只有发起人和已确认的同行者可以进入小群。")
    if action == "group":
        history = rows(db, """SELECT id,senderId,kind,text,latitude,longitude,createdAt,digest
            FROM group_messages WHERE rideId=? ORDER BY id""", (rid,))
        return {"ride": ride, "members": members, "messages": history}
    if action == "group-photo":
        row = db.execute("SELECT photo FROM group_messages WHERE rideId=? AND id=? AND kind='PHOTO'",
                         (rid, body["messageId"])).fetchone()
        require(row is not None, "照片不存在。")
        return base64.b64encode(row[0]).decode("ascii")

    require(not ride["cancelled"], "拼车已取消，只能查看历史消息。")
    kind = body["kind"]
    text = body.get("text", "").strip() or None
    require(not text or len(text) <= 200, "文字不能超过 200 字。")
    lat = lon = photo = digest = None
    if kind == "TEXT":
        require(text, "请输入消息。")
    elif kind == "LOCATION":
        lat, lon = body["latitude"], body["longitude"]
        require(type(lat) in (float, int) and type(lon) in (float, int)
                and abs(lat) <= 90 and abs(lon) <= 180, "位置无效。")
    elif kind == "PHOTO":
        photo = base64.b64decode(body["photo"], validate=True)
        require(photo.startswith(b"\xff\xd8\xff") and photo.endswith(b"\xff\xd9")
                and len(photo) <= 4 * 1024 * 1024, "请选择 4 MB 以内的照片。")
        digest = hashlib.sha256(photo).hexdigest()
    else:
        raise Rejected("消息类型无效。")
    return db.execute("""INSERT INTO group_messages
        (rideId,senderId,kind,text,latitude,longitude,createdAt,photo,digest) VALUES(?,?,?,?,?,?,?,?,?)""",
        (rid, account, kind, text, lat, lon, now, photo, digest)).lastrowid


def dispatch(db, account, action, body):
    now = time.time_ns() // 1_000_000
    if action in {"group", "group-photo", "group-send"}:
        return group_action(db, account, action, body, now)
    if action == "list":
        return rows(db, RIDE_QUERY + " WHERE r.cancelled=0 AND r.latestDepartureAt>? ORDER BY r.departureAt,r.id", (now,))
    if action == "my-rides":
        return rows(db, RIDE_QUERY + " WHERE r.ownerId=? ORDER BY r.departureAt,r.id", (account,))
    if action == "ride":
        return get_ride(db, body["id"])
    if action == "my-application":
        row = db.execute("SELECT * FROM applications WHERE rideId=? AND applicantId=?",
                         (body["id"], account)).fetchone()
        return dict(row) if row else None
    if action == "my-applications":
        applications = rows(db, "SELECT * FROM applications WHERE applicantId=? ORDER BY createdAt DESC,id DESC", (account,))
        return [{"ride": get_ride(db, item["rideId"]), "application": item} for item in applications]
    if action == "ride-applications":
        require_owner(get_ride(db, body["id"]), account)
        return rows(db, "SELECT * FROM applications WHERE rideId=? ORDER BY createdAt,id", (body["id"],))
    if action == "updates":
        return rows(db, """SELECT a.*,r.placeId,r.departureAt,r.cancelled FROM applications a
            JOIN rides r ON r.id=a.rideId
            WHERE r.latestDepartureAt>? AND (
                (a.applicantId=? AND ((r.cancelled=0 AND a.status IN ('CONFIRMED','NOT_SELECTED'))
                 OR (r.cancelled=1 AND a.status IN ('PENDING','CONFIRMED'))))
                OR (r.ownerId=? AND r.cancelled=0 AND a.status='WITHDRAWN'))
            ORDER BY r.cancelled DESC,r.departureAt,a.id DESC""", (now, account, account))
    if action == "pending":
        return dict(db.execute("""SELECT r.id, SUM(a.status='PENDING') FROM rides r
            JOIN applications a ON a.rideId=r.id
            WHERE r.ownerId=? AND r.cancelled=0 AND r.latestDepartureAt>?
            GROUP BY r.id,r.capacity HAVING SUM(a.status='PENDING')>0 AND SUM(a.status='CONFIRMED')<r.capacity""",
            (account, now)))
    if action == "publish":
        return publish(db, account, body, now)
    if action == "apply":
        return apply(db, account, body["id"], now)
    if action == "confirm":
        return confirm(db, account, body["id"], now)
    if action == "cancel":
        return cancel(db, account, body["id"], now)
    if action == "withdraw":
        return withdraw(db, account, body["id"])
    raise Rejected("操作不存在。")


class Handler(BaseHTTPRequestHandler):
    # Keep the socket open while the emulator proxy drains larger photo responses.
    protocol_version = "HTTP/1.1"

    def setup(self):
        super().setup()
        self.connection.settimeout(8)

    def reply(self, status, payload):
        raw = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        if status >= 400:
            self.close_connection = True
        self.send_response(status)
        if self.close_connection:
            self.send_header("Connection", "close")
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self):
        if self.path == "/health":
            self.reply(200, {"service": "campus-carpool-shared-demo"})
        else:
            self.reply(404, {"error": "接口不存在。"})

    def do_POST(self):
        authorization = self.headers.get("Authorization", "").encode("utf-8")
        account = next((name for token, name in ACCOUNTS.items()
                        if hmac.compare_digest(authorization, token.encode("ascii"))), None)
        if account is None:
            self.reply(401, {"error": "请使用演示账号登录。"})
            return
        try:
            require(self.path.startswith("/api/"), "接口不存在。")
            size = int(self.headers.get("Content-Length", "0"))
            limit = 6 * 1024 * 1024 if self.path == "/api/group-send" else 8192
            require(0 < size <= limit, "请求内容无效。")
            body = json.loads(self.rfile.read(size))
            require(isinstance(body, dict), "请求内容无效。")
            action = self.path.removeprefix("/api/")
            if "id" in body:
                require(type(body["id"]) is int and 0 < body["id"] < 2**63, "记录编号无效。")
            with closing(sqlite3.connect(self.server.database, timeout=4)) as db, db:
                db.row_factory = sqlite3.Row
                db.execute("PRAGMA foreign_keys=ON")
                writes = action in {"publish", "apply", "confirm", "cancel", "withdraw", "group-send"}
                db.execute("BEGIN IMMEDIATE" if writes else "BEGIN")
                result = dispatch(db, account, action, body)
        except Rejected as error:
            self.reply(409, {"error": str(error)})
        except (AttributeError, KeyError, TypeError, ValueError, OverflowError):
            self.reply(400, {"error": "请求内容无效。"})
        except sqlite3.Error as error:
            self.log_error("Database unavailable: %s", error)
            self.reply(503, {"error": "暂时无法读写拼车数据，请重试。"})
        else:
            self.reply(200, {"result": result})

    def log_message(self, message, *args):
        # Foreground reminder polling should not fill the console.
        if len(args) < 2 or not str(args[1]).startswith("2"):
            super().log_message(message, *args)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--database", type=Path, default=Path("build/shared-carpool.sqlite3"))
    args = parser.parse_args()
    args.database.parent.mkdir(parents=True, exist_ok=True)
    with closing(sqlite3.connect(args.database)) as db:
        db.execute("PRAGMA journal_mode=WAL")
        db.executescript(SCHEMA)
    with ThreadingHTTPServer(("127.0.0.1", args.port), Handler) as server:
        server.database = args.database.resolve()
        print(f"Campus carpool backend: http://127.0.0.1:{args.port}/health", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
