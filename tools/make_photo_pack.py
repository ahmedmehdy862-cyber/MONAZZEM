#!/usr/bin/env python3
"""Build a MONAZZEM photo pack zip and its feed manifest entry.

A photo pack is a zip of flattened image files (jpg/jpeg/png/webp only) that the
app downloads on demand from B2, verifies by size + sha256, and unzips safely.
This script only builds the zip and prints the manifest JSON; uploading to B2
and publishing the feed are separate, approval-gated steps.

Usage:
  python3 tools/make_photo_pack.py --id makkah_01 --name-ar "مكة المكرمة" \
      --author "Name" --license "CC0" --source-url "https://..." \
      --images ./photos/makkah --out ./dist
"""
import argparse
import hashlib
import json
import sys
import zipfile
from pathlib import Path

ALLOWED_EXT = {".jpg", ".jpeg", ".png", ".webp"}
MAX_PACK_BYTES = 40 * 1024 * 1024  # matches PhotoPacks.MAX_PACK_BYTES in the app


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--id", required=True, help="pack id: [a-z0-9_]{2,40}")
    ap.add_argument("--name-ar", required=True, help="Arabic display name")
    ap.add_argument("--author", required=True)
    ap.add_argument("--license", required=True, help="e.g. CC0, CC BY, CC BY-SA, public domain")
    ap.add_argument("--source-url", required=True, help="https page where the photos came from")
    ap.add_argument("--images", required=True, type=Path, help="folder of source images")
    ap.add_argument("--out", required=True, type=Path, help="output folder for the zip")
    args = ap.parse_args()

    import re
    if not re.fullmatch(r"[a-z0-9_]{2,40}", args.id):
        sys.exit("bad --id: must match [a-z0-9_]{2,40}")
    if not args.source_url.startswith("https://"):
        sys.exit("--source-url must start with https://")

    images = sorted(p for p in args.images.iterdir() if p.suffix.lower() in ALLOWED_EXT)
    if not images:
        sys.exit(f"no images ({'/'.join(sorted(ALLOWED_EXT))}) found in {args.images}")
    names = [p.name for p in images]
    if len(set(names)) != len(names):
        sys.exit("duplicate file names after flattening")

    args.out.mkdir(parents=True, exist_ok=True)
    zip_path = args.out / f"{args.id}.zip"
    attribution = args.images / "ATTRIBUTION.txt"
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for p in images:
            z.write(p, p.name)  # flattened: basename only, like the app expects
        if attribution.is_file():
            # Optional per-image credit lines. The app's extractor skips
            # non-image entries, so this rides along harmlessly.
            z.write(attribution, "ATTRIBUTION.txt")

    size = zip_path.stat().st_size
    if size > MAX_PACK_BYTES:
        zip_path.unlink()
        sys.exit(f"pack too big: {size} bytes > {MAX_PACK_BYTES} (shrink or split the photos)")

    sha = hashlib.sha256(zip_path.read_bytes()).hexdigest()
    entry = {
        "id": args.id,
        "nameAr": args.name_ar,
        "sizeBytes": size,
        "url": f"https://f005.backblazeb2.com/BUCKET_NAME/{args.id}.zip",
        "sha256": sha,
        "author": args.author,
        "license": args.license,
        "sourceUrl": args.source_url,
    }
    print(f"built {zip_path} ({size} bytes, {len(images)} images)")
    print("\nmanifest entry (fill in the real B2 public URL after upload):")
    print(json.dumps(entry, ensure_ascii=False, indent=2))
    print("\nnext steps, all approval-gated:")
    print("1. upload the zip to the B2 bucket and make it public")
    print("2. put the real URL in the entry above")
    print("3. add the entry to the photoPacks.packs array in update-site/release.json")
    print("4. publish the feed only on Ahmed's final approval")
    return 0


if __name__ == "__main__":
    sys.exit(main())
