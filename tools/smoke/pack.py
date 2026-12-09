"""Packs the smoke test results (small JPEG screenshots and text) into the job log as base64."""
import base64
import io
import os
import sys
import tarfile

src = sys.argv[1]
buf = io.BytesIO()
try:
    from PIL import Image
except Exception:
    Image = None
with tarfile.open(fileobj=buf, mode='w:gz') as tar:
    for name in sorted(os.listdir(src)):
        path = os.path.join(src, name)
        if not os.path.isfile(path):
            continue
        data = None
        arc = name
        if name.endswith('.png') and Image is not None:
            try:
                im = Image.open(path).convert('RGB')
                w = 1200
                if im.width > w:
                    im = im.resize((w, round(im.height * w / im.width)))
                out = io.BytesIO()
                im.save(out, 'JPEG', quality=72)
                data = out.getvalue()
                arc = name[:-4] + '.jpg'
            except Exception:
                data = None
        if data is None:
            if os.path.getsize(path) > 1_500_000:
                continue
            with open(path, 'rb') as f:
                data = f.read()
        info = tarfile.TarInfo(arc)
        info.size = len(data)
        tar.addfile(info, io.BytesIO(data))
b = base64.b64encode(buf.getvalue()).decode()
print('SMOKE-PACK-BEGIN', len(buf.getvalue()))
for i in range(0, len(b), 3000):
    print('B64:' + b[i:i + 3000])
print('SMOKE-PACK-END')
