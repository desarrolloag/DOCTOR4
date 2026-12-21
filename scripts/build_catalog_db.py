#!/usr/bin/env python3
"""
build_catalog_db.py
Genera catalog_prebuilt.db (SQLite FTS5) a partir de catalog_unified.csv.
Requisitos: ninguno (solo librería estándar de Python).
Uso: python scripts/build_catalog_db.py
"""

import csv
import os
import re
import sqlite3
import sys
import unicodedata

BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CSV_PATH = os.path.join(BASE_DIR, "catalog_unified.csv")
OUTPUT_DB = os.path.join(
    BASE_DIR, "app", "src", "main", "assets", "knowledge", "catalog_prebuilt.db"
)


def normalize(text: str) -> str:
    if not text:
        return ""
    text = unicodedata.normalize("NFD", str(text))
    text = "".join(c for c in text if unicodedata.category(c) != "Mn")
    return text.upper().strip()


def clean_part_code(text: str) -> str:
    if not text:
        return ""
    return re.sub(r"[^A-Z0-9\-]", "", str(text).upper().strip())


def main():
    if not os.path.exists(CSV_PATH):
        print(f"[ERROR] No se encontró: {CSV_PATH}")
        print("Primero ejecuta: scripts/export_catalog_simple.ps1")
        sys.exit(1)

    # Crear directorio de salida si no existe
    output_dir = os.path.dirname(OUTPUT_DB)
    os.makedirs(output_dir, exist_ok=True)

    products = []
    # Usar utf-8-sig para manejar el BOM que agrega PowerShell
    with open(CSV_PATH, encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f)
        print(f"[INFO] Columnas detectadas: {reader.fieldnames}")
        for row in reader:
            num_parte = (row.get("num_parte") or "").strip()
            if not num_parte:
                continue
            products.append({
                "num_parte": num_parte,
                "codigo_norm": clean_part_code(num_parte),
                "parte": (row.get("parte") or num_parte).strip(),
                "ces": (row.get("ces") or row.get("parte") or num_parte).strip(),
                "categoria": (row.get("categoria") or "").strip(),
                "subcategoria": (row.get("subcategoria") or "").strip(),
                "marca": (row.get("marca") or "").strip(),
                "tags": (row.get("tags") or "").strip(),
                "url_producto": (row.get("url_producto") or "").strip(),
                "fuente": (row.get("fuente") or "").strip(),
            })

    # Deduplicar
    seen = set()
    unique = []
    for p in products:
        if p["num_parte"] not in seen:
            seen.add(p["num_parte"])
            unique.append(p)

    print(f"[INFO] Productos únicos del CSV: {len(unique)}")

    if len(unique) == 0:
        print("[ERROR] No se pudieron leer productos del CSV. Verifica el archivo.")
        sys.exit(1)

    if os.path.exists(OUTPUT_DB):
        os.remove(OUTPUT_DB)

    conn = sqlite3.connect(OUTPUT_DB)
    cur = conn.cursor()

    cur.execute("""
        CREATE TABLE products (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            num_parte TEXT NOT NULL,
            codigo_norm TEXT NOT NULL,
            parte TEXT NOT NULL,
            ces TEXT NOT NULL,
            categoria TEXT,
            subcategoria TEXT,
            marca TEXT,
            tags TEXT,
            url_producto TEXT,
            fuente TEXT
        )
    """)

    cur.execute("""
        CREATE VIRTUAL TABLE products_fts USING fts5(
            num_parte, parte, ces, categoria, subcategoria, marca, tags,
            content='products', content_rowid='id'
        )
    """)

    for i, p in enumerate(unique, start=1):
        cur.execute(
            """INSERT INTO products
               (num_parte, codigo_norm, parte, ces, categoria, subcategoria, marca, tags, url_producto, fuente)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            (
                p["num_parte"], p["codigo_norm"], p["parte"], p["ces"],
                p["categoria"], p["subcategoria"], p["marca"], p["tags"],
                p["url_producto"], p["fuente"],
            ),
        )
        cur.execute(
            """INSERT INTO products_fts(rowid, num_parte, parte, ces, categoria, subcategoria, marca, tags)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
            (i, p["num_parte"], p["parte"], p["ces"], p["categoria"],
             p["subcategoria"], p["marca"], p["tags"]),
        )

    cur.execute("CREATE INDEX idx_products_codigo_norm ON products(codigo_norm)")
    cur.execute("CREATE INDEX idx_products_num_parte ON products(num_parte)")
    cur.execute("CREATE INDEX idx_products_marca ON products(marca)")

    conn.commit()
    conn.close()
    print(f"[OK] DB generada: {OUTPUT_DB}")
    print(f"[OK] {len(unique)} productos indexados")


if __name__ == "__main__":
    main()
