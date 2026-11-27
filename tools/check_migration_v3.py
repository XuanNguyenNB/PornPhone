"""Checks the v2 -> v3 auto-migration on real SQLite: build a v2 db with data from 2.json, run the generated
migration SQL, then compare every table's columns with what 3.json (and so Room's validation) expects."""
import json, re, sqlite3, sys, pathlib
root = pathlib.Path(__file__).resolve().parent.parent
schemas = root / "app/schemas/com.xuannguyen.phonewarranty.data.AppDatabase"
mig = next(root.glob("app/build/**/AppDatabase_AutoMigration_2_3_Impl.kt"))

def load(v):
    return json.loads((schemas / f"{v}.json").read_text())["database"]

def cols(conn, t):
    return [(r[1], r[2], r[3], r[5]) for r in conn.execute(f"PRAGMA table_info(`{t}`)")]

v2, v3 = load(2), load(3)
db = sqlite3.connect(":memory:")
for e in v2["entities"]:
    db.execute(e["createSql"].replace("${TABLE_NAME}", e["tableName"]))
db.execute("INSERT INTO CashEntry(id, day, at, amount, method, kind, note) VALUES (1, 20000, 1, 500000, 'Tiền mặt', 'Bán hàng', '')")
db.execute("INSERT INTO DayClose(day, expectedCash, countedCash, closedAt, note) VALUES (20000, 1, 1, 1, '')")
for sql in re.findall(r'execSQL\("(.*)"\)', mig.read_text()):
    db.execute(sql.replace('\\"', '"'))

ref = sqlite3.connect(":memory:")
for e in v3["entities"]:
    ref.execute(e["createSql"].replace("${TABLE_NAME}", e["tableName"]))
bad = [e["tableName"] for e in v3["entities"] if cols(db, e["tableName"]) != cols(ref, e["tableName"])]
assert not bad, f"columns differ: {bad}"
assert db.execute("SELECT amount, byUser FROM CashEntry").fetchone() == (500000, None)
assert db.execute("SELECT COUNT(*) FROM DayClose").fetchone() == (1,)
print("v2 -> v3 migration OK:", len(v3["entities"]), "tables match, data kept")
