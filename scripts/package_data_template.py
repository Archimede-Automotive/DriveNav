from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
root = Path(__file__).resolve().parents[1]
source = root / 'data-template' / 'DriveNav'
output = root / 'DriveNav-data-template.zip'
with ZipFile(output, 'w', ZIP_DEFLATED) as z:
    for p in sorted(source.rglob('*')):
        if p.is_file():
            z.write(p, p.relative_to(source.parent))
print(output)
