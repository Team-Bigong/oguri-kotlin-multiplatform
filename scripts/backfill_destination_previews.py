#!/usr/bin/env python3
"""Generate missing destination previews. The default mode only counts candidates."""

import argparse
from io import BytesIO
import os
import re
import sys
from urllib.parse import quote, unquote, urlsplit
from uuid import uuid4

MAX_EDGE = 640
MAX_BYTES = 100 * 1024
MIN_WIDTH = 160


def source_object(image_url, bucket):
    url = urlsplit(image_url)
    prefix = f"/v0/b/{bucket}/o/"
    if url.scheme != "https" or url.netloc != "firebasestorage.googleapis.com" or not url.path.startswith(prefix):
        raise ValueError("등록된 Firebase 버킷의 사진 URL이 아닙니다.")
    object_name = unquote(url.path[len(prefix):])
    segments = object_name.split("/")
    if len(segments) < 4 or segments[0] != "places" or not all(
        re.fullmatch(r"[a-z0-9]+(?:-[a-z0-9]+)*", slug) for slug in segments[1:3]
    ) or any(segment in ("", ".", "..") for segment in segments):
        raise ValueError("도시별 사진 경로를 확인할 수 없습니다.")
    return object_name, "/".join(segments[:3])


def encode_preview(binary):
    from PIL import Image, ImageOps

    with Image.open(BytesIO(binary)) as source:
        image = ImageOps.exif_transpose(source).convert("RGB")
    image.thumbnail((MAX_EDGE, MAX_EDGE), Image.Resampling.LANCZOS)

    while True:
        minimum, maximum = 45, 92
        best = None
        while minimum <= maximum:
            quality = (minimum + maximum) // 2
            output = BytesIO()
            image.save(output, format="JPEG", quality=quality, optimize=True)
            if output.tell() <= MAX_BYTES:
                best = output.getvalue()
                minimum = quality + 1
            else:
                maximum = quality - 1
        if best is not None:
            return best
        if image.width <= MIN_WIDTH:
            raise ValueError("사진을 100 KiB 이하로 압축할 수 없습니다.")
        width = max(MIN_WIDTH, int(image.width * 0.9))
        image = image.resize(
            (width, max(1, round(image.height * width / image.width))), Image.Resampling.LANCZOS
        )


def ensure_preview(bucket, image_id, object_name, city_path):
    from google.api_core.exceptions import NotFound, PreconditionFailed

    original = bucket.get_blob(object_name)
    if original is None:
        raise ValueError("Firebase에서 원본 사진을 찾을 수 없습니다.")
    preview = bucket.blob(f"{city_path}/photos/legacy-{image_id}-{original.generation}/preview.jpg")
    try:
        preview.reload()
    except NotFound:
        binary = encode_preview(original.download_as_bytes(if_generation_match=original.generation))
        preview.metadata = {"firebaseStorageDownloadTokens": str(uuid4())}
        try:
            preview.upload_from_string(binary, content_type="image/jpeg", if_generation_match=0)
        except PreconditionFailed:
            preview.reload()
    token = (preview.metadata or {}).get("firebaseStorageDownloadTokens")
    if not token:
        raise ValueError("미리보기 파일의 다운로드 토큰을 확인할 수 없습니다.")
    return (
        f"https://firebasestorage.googleapis.com/v0/b/{bucket.name}/o/"
        f"{quote(preview.name, safe='')}?alt=media&token={quote(token.split(',')[0], safe='')}"
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bucket", required=True, help="Firebase Storage bucket name")
    parser.add_argument("--apply", action="store_true", help="Upload previews and write their URLs to PostgreSQL")
    args = parser.parse_args()
    database_url = os.environ.get("DATABASE_URL")
    if not database_url:
        parser.error("DATABASE_URL(PostgreSQL 연결 문자열)을 설정해 주세요.")

    import psycopg

    with psycopg.connect(database_url, autocommit=True) as database:
        rows = database.execute(
            "SELECT id, image_url FROM destination_images WHERE preview_url IS NULL ORDER BY id"
        ).fetchall()
        print(f"미리보기가 없는 사진 {len(rows)}장")
        if not args.apply or not rows:
            return 0

        from google.cloud import storage

        bucket = storage.Client().bucket(args.bucket)
        updated = skipped = failed = 0
        for image_id, image_url in rows:
            try:
                object_name, city_path = source_object(image_url, bucket.name)
                preview_url = ensure_preview(bucket, image_id, object_name, city_path)
                result = database.execute(
                    """UPDATE destination_images SET preview_url = %s
                       WHERE id = %s AND image_url = %s AND preview_url IS NULL""",
                    (preview_url, image_id, image_url),
                )
                if result.rowcount:
                    updated += 1
                else:
                    skipped += 1
            except Exception as error:
                # Service errors may include connection data or a URL with a download token.
                print(f"사진 ID {image_id} 처리 실패 ({type(error).__name__})", file=sys.stderr)
                failed += 1

        print(f"DB 반영 {updated}장, 동시 변경으로 건너뜀 {skipped}장, 실패 {failed}장")
        return int(failed > 0)


if __name__ == "__main__":
    sys.exit(main())
