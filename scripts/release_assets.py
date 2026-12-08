#!/usr/bin/env python3
"""Package a signed release and its app-readable update metadata."""
import argparse
import hashlib
import json
import re
import shutil
from pathlib import Path


def build_assets(apk, metadata, tag, repository, output):
    apk, output = Path(apk), Path(output)
    if metadata.get('applicationId') != 'app.conpocket':
        raise ValueError('Unexpected Android application ID')
    elements = metadata.get('elements', [])
    if len(elements) != 1:
        raise ValueError('Publish one universal APK per release')
    entry = elements[0]
    version, code = entry.get('versionName', ''), entry.get('versionCode')
    if not isinstance(version, str) or not re.fullmatch(r'[0-9]+(?:\.[0-9]+){1,3}(?:-[A-Za-z0-9.-]+)?', version):
        raise ValueError('Invalid release version name')
    if type(code) is not int or code <= 0 or tag != 'v' + version:
        raise ValueError('Tag must match the APK version and its positive versionCode')
    if not re.fullmatch(r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+', repository):
        raise ValueError('Invalid repository name')
    if entry.get('outputFile') != apk.name or 'unsigned' in apk.name or not apk.is_file() or apk.stat().st_size == 0:
        raise ValueError('A signed nonempty APK matching output-metadata.json is required')
    output.mkdir(parents=True, exist_ok=True)
    name = 'EmoticonPocket-' + version + '.apk'
    target = output / name
    if apk.resolve() != target.resolve():
        shutil.copy2(apk, target)
    sha256 = hashlib.sha256(target.read_bytes()).hexdigest()
    release = 'https://github.com/' + repository + '/releases/'
    manifest = {'versionCode': code, 'versionName': version, 'packageName': 'app.conpocket',
                'apkUrl': release + 'download/' + tag + '/' + name,
                'sha256': sha256, 'size': target.stat().st_size, 'releaseUrl': release + 'tag/' + tag}
    (output / 'update.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    (output / 'checksums.txt').write_text(sha256 + '  ' + name + '\n', encoding='utf-8')
    return manifest


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, default=Path('app/build/outputs/apk/release/app-release.apk'))
    parser.add_argument('--metadata', type=Path, default=Path('app/build/outputs/apk/release/output-metadata.json'))
    parser.add_argument('--tag')
    parser.add_argument('--repository', default='leesh0829/EmoticonPocket')
    parser.add_argument('--output', type=Path, default=Path('dist/release'))
    args = parser.parse_args()
    metadata = json.loads(args.metadata.read_text())
    tag = args.tag or 'v' + metadata['elements'][0]['versionName']
    print(json.dumps(build_assets(args.apk, metadata, tag, args.repository, args.output), ensure_ascii=False))
