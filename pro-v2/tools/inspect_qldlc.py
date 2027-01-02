#!/usr/bin/env python3
"""Inspect a local DLC archive before any installation or execution."""
import argparse
import hashlib
import json
import re
import zipfile
from pathlib import PurePosixPath

MAX_ARCHIVE = 8 * 1024 * 1024
MAX_EXPANDED = 16 * 1024 * 1024
MAX_FILES = 128
ID = re.compile(r'^[a-z][a-z0-9]*(?:\.[a-z][a-z0-9_]*)+$')
VERSION = re.compile(r'^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$')


def inspect(path):
    if path.stat().st_size > MAX_ARCHIVE:
        raise ValueError('archive exceeds inspection limit')
    digest = hashlib.sha256()
    with path.open('rb') as source:
        for chunk in iter(lambda: source.read(65536), b''):
            digest.update(chunk)
    with zipfile.ZipFile(path) as archive:
        entries = archive.infolist()
        if len(entries) > MAX_FILES:
            raise ValueError('too many archive entries')
        names = set()
        total = 0
        for entry in entries:
            name = entry.filename
            parts = PurePosixPath(name).parts
            if (not name or name.startswith('/') or '\\' in name or '\x00' in name
                    or any(part in ('.', '..') for part in name.split('/'))
                    or ':' in name or (entry.external_attr >> 16) & 0o170000 == 0o120000):
                raise ValueError('invalid archive path')
            normalized = '/'.join(parts).rstrip('/')
            if normalized in names:
                raise ValueError('duplicate archive path')
            names.add(normalized)
            if entry.flag_bits & 1:
                raise ValueError('encrypted archive entry')
            total += entry.file_size
            if total > MAX_EXPANDED:
                raise ValueError('expanded archive exceeds inspection limit')
        manifest_entry = archive.getinfo('manifest.json')
        if manifest_entry.file_size > 32768:
            raise ValueError('manifest too large')
        def unique_pairs(pairs):
            result = {}
            for key, value in pairs:
                if key in result:
                    raise ValueError('duplicate manifest key')
                result[key] = value
            return result
        manifest = json.loads(archive.read(manifest_entry), object_pairs_hook=unique_pairs)
        if not isinstance(manifest, dict):
            raise ValueError('manifest must be an object')
        if not isinstance(manifest.get('id'), str) or not ID.fullmatch(manifest['id']):
            raise ValueError('invalid extension id')
        if not isinstance(manifest.get('version'), str) or not VERSION.fullmatch(manifest['version']):
            raise ValueError('invalid version')
        error = archive.testzip()
        if error:
            raise ValueError('archive CRC failure')
    return {'id': manifest['id'], 'version': manifest['version'], 'sha256': digest.hexdigest(),
            'files': len(entries), 'expandedBytes': total}


if __name__ == '__main__':
    import pathlib
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=pathlib.Path)
    args = parser.parse_args()
    try:
        print(json.dumps(inspect(args.archive), ensure_ascii=False, indent=2))
    except (ValueError, OSError, KeyError, zipfile.BadZipFile) as error:
        parser.exit(1, 'Inspection failed: ' + str(error) + '\n')
