import json
import os
import re
import sqlite3
import time

INPUT_JSON = "/working_dir/c_826b776caf1e6547/user_uploaded_files/ttl=63d/user_uploaded/num partes.json"
PROJECT_DIR = "/working_dir/c_826b776caf1e6547/artifacts/file_generation/ttl=63d/intermediate/Doctor4RobotAssistant"
OUT_DB = os.path.join(PROJECT_DIR, "app/src/main/assets/knowledge/catalog_prebuilt.db")
OUT_CTX = os.path.join(PROJECT_DIR, "app/src/main/assets/knowledge/contexto_institucional.txt")
SRC_CTX = "/working_dir/c_826b776caf1e6547/user_uploaded_files/ttl=63d/user_uploaded/DOCUMENTO MAESTRO DE CONTEXTO INSTITUCIONAL.txt"

os.makedirs(os.path.dirname(OUT_DB), exist_ok=True)
if os.path.exists(OUT_DB):
    os.remove(OUT_DB)

def normalize_code(val: str) -> str:
    return re.sub(r"[^A-Z0-9]", "", val.upper())

t0 = time.time()
with open(INPUT_JSON, "r", encoding="utf-8", errors="replace") as f:
    data = json.load(f)

records = data.get("RECORDS", [])
valid_rows = []
for r in records:
    ces = str(r.get("CES", "")).strip()
    if not ces or ces.upper() == "MUESTRA":
        continue
    num_parte = str(r.get("NUM_PARTE", "")).strip()
    parte = str(r.get("PARTE", "")).strip()
    if not num_parte and not parte:
        continue
    valid_rows.append((num_parte, parte, normalize_code(num_parte), normalize_code(parte), ces))

conn = sqlite3.connect(OUT_DB)
cur = conn.cursor()
cur.execute("PRAGMA journal_mode = OFF")
cur.execute("PRAGMA synchronous = OFF")
cur.execute("PRAGMA page_size = 4096")

cur.execute("""
CREATE TABLE products (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    num_parte TEXT NOT NULL,
    parte TEXT NOT NULL,
    code_norm TEXT NOT NULL,
    parte_norm TEXT NOT NULL,
    ces TEXT NOT NULL
)
""")

cur.executemany(
    "INSERT INTO products (num_parte, parte, code_norm, parte_norm, ces) VALUES (?, ?, ?, ?, ?)",
    valid_rows
)

cur.execute("CREATE INDEX idx_products_code_norm ON products(code_norm)")
cur.execute("CREATE INDEX idx_products_parte_norm ON products(parte_norm)")

cur.execute("""
CREATE VIRTUAL TABLE products_fts USING fts5(
    num_parte,
    parte,
    ces,
    content='products',
    content_rowid='id',
    tokenize='unicode61 remove_diacritics 2'
)
""")
cur.execute("INSERT INTO products_fts(products_fts) VALUES('rebuild')")
conn.commit(); cur.execute("VACUUM")
conn.commit()

# Verify speed & accuracy
t_q = time.time()
res1 = cur.execute("SELECT num_parte, parte, ces FROM products WHERE code_norm = ?", ("16SD",)).fetchall()
res2 = cur.execute("""
    SELECT p.num_parte, p.parte, p.ces
    FROM products_fts f
    JOIN products p ON p.id = f.rowid
    WHERE products_fts MATCH 'capacitor* AND poliester*'
    ORDER BY bm25(products_fts, 10.0, 8.0, 1.0)
    LIMIT 5
""").fetchall()
q_ms = (time.time() - t_q) * 1000
conn.close()

# Copy institutional context
with open(SRC_CTX, "r", encoding="utf-8", errors="replace") as src, open(OUT_CTX, "w", encoding="utf-8") as dst:
    dst.write(src.read())

print(f"Built {OUT_DB} in {time.time() - t0:.2f}s")
print(f"Valid rows indexed: {len(valid_rows)}, DB size: {os.path.getsize(OUT_DB):,} bytes")
print(f"Sample exact query (16SD): {res1}")
print(f"Sample FTS5 query (capacitor* AND poliester*): {len(res2)} hits in {q_ms:.2f}ms")
