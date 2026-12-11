#!/usr/bin/env python3
"""Create an unsigned WGT for Apps2Samsung to re-sign for the user's TV."""
from pathlib import Path
import hashlib
import json
import re
import zipfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent
APP = ROOT / 'app'
OUT = ROOT / 'dist'
OUT.mkdir(exist_ok=True)
config = ET.parse(APP / 'config.xml').getroot()
version = config.attrib['version']
assert re.fullmatch(r'\d+\.\d+\.\d+', version)
assert (APP / 'index.html').is_file()
files = sorted(p for p in APP.rglob('*') if p.is_file())
assert not any(p.name.startswith('signature') or p.name == 'author-signature.xml' for p in files)
package = OUT / f'Globe_IPTV_Samsung_Test_{version}.wgt'
with zipfile.ZipFile(package, 'w', zipfile.ZIP_DEFLATED) as archive:
    for path in files:
        archive.write(path, path.relative_to(APP).as_posix())
with zipfile.ZipFile(package) as archive:
    assert archive.testzip() is None
    assert 'config.xml' in archive.namelist()
receipt = {'file': package.name, 'bytes': package.stat().st_size,
           'sha256': hashlib.sha256(package.read_bytes()).hexdigest(),
           'signed': False, 'signing': 'Apps2Samsung re-signs for your own TV',
           'hardware_verified': False}
(OUT / 'package.json').write_text(json.dumps(receipt, indent=2) + '\n')
print(json.dumps(receipt, indent=2))
