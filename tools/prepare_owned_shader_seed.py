"""Derive and stage a private shader seed from the builder's supported disc only.

Usage: python -I tools/prepare_owned_shader_seed.py GAME_ROOT IMAGE OUTPUT ASSETS
The decompressed IMAGE is produced by rexglue codegen --dump-image. Both output
folders must remain ignored build products; no existing APK/cache is an input.
"""
import hashlib
from pathlib import Path
import shutil
import struct
import subprocess
import sys
import tempfile


XEX_SHA256 = '52d3c11378fa041e086dabfd79994e7eaa63e47f28e5c98878c71573823d5afb'
FILES = ('5351081B.psmeta', '5351081B.xsh')


def sha256(path):
    digest = hashlib.sha256()
    with path.open('rb') as source:
        for block in iter(lambda: source.read(1 << 20), b''):
            digest.update(block)
    return digest.hexdigest()


def validate(folder):
    xsh = (folder / FILES[1]).read_bytes()
    meta = (folder / FILES[0]).read_bytes()
    if len(xsh) <= 8 or xsh[:8] != struct.pack('<I', 0x48534558) + struct.pack('>I', 0x20201219):
        raise ValueError('Scanner produced an empty or invalid shader storage file')
    if len(meta) < 20 or meta[:4] != b'XEPM' or len(meta) != 8 + 12 * struct.unpack_from('<I', meta, 4)[0]:
        raise ValueError('Scanner produced empty or invalid pixel metadata')


def main():
    if len(sys.argv) != 5:
        raise SystemExit(__doc__)
    root, image, output, assets = map(lambda value: Path(value).resolve(), sys.argv[1:])
    scanner = Path(__file__).with_name('lr_shader_scan.py')
    if sha256(root / 'default.xex') != XEX_SHA256:
        raise ValueError('Unsupported default.xex; use the documented USA base without a title update')
    if not image.is_file() or image.stat().st_size < 1024:
        raise ValueError('Missing decompressed executable image; rerun codegen with --dump-image')
    identity = hashlib.sha256((XEX_SHA256 + sha256(image) + sha256(scanner)).encode('ascii')).hexdigest()
    output.mkdir(parents=True, exist_ok=True)
    stamp = output / '.inputs.sha256'
    cached = stamp.is_file() and stamp.read_text().strip() == identity and all((output / name).is_file() for name in FILES)
    if cached:
        validate(output)
    else:
        with tempfile.TemporaryDirectory(prefix='scan-', dir=output) as temporary:
            staging = Path(temporary)
            subprocess.run([sys.executable, '-I', str(scanner), str(root), str(staging), '--image', str(image)], check=True)
            validate(staging)
            for name in (*FILES, 'shaders.csv', 'scan_report.txt'):
                (staging / name).replace(output / name)
        stamp.write_text(identity + '\n', encoding='ascii')
    assets.mkdir(parents=True, exist_ok=True)
    for name in FILES:
        temporary = assets / (name + '.seed')
        shutil.copyfile(output / name, temporary)
        temporary.replace(assets / name)
    # Offline extraction cannot generate runtime render-state combinations. Do
    # not retain an unrelated runtime capture from an earlier private build.
    (assets / '5351081B.fbo.vk.xpso').unlink(missing_ok=True)
    xsh = assets / FILES[1]
    temporary = assets / 'stamp.txt.seed'
    temporary.write_text(f'{sha256(xsh)[:16]} {xsh.stat().st_size}\n', encoding='ascii')
    temporary.replace(assets / 'stamp.txt')
    print(f'Private shader seed staged from own game: {xsh.stat().st_size} shader bytes; runtime pipelines compile on device.')


if __name__ == '__main__':
    main()
