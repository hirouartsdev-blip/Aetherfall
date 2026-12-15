"""Restore only authorized native texture structure; never touch a game profile.

ImageGen supplies the artwork. No resizing or atlas registration is attempted.
Protected rectangles use pixel coordinates [x0, y0, x1, y1), with no defaults.
"""
from pathlib import Path
import argparse
import hashlib
import json

import numpy as np
from PIL import Image


def restore(original_path, candidate_path, output_path, protected_rects=(), cutoff=26):
    original_path, candidate_path, output_path = map(Path, (original_path, candidate_path, output_path))
    if output_path.resolve() in {original_path.resolve(), candidate_path.resolve()}:
        raise ValueError('Output must not overwrite either input.')
    if output_path.exists():
        raise FileExistsError(f'Output already exists: {output_path}')
    if not 1 <= cutoff <= 255:
        raise ValueError('Cutoff must be from 1 through 255.')
    with Image.open(original_path) as image:
        original = np.array(image.convert('RGBA'))
    with Image.open(candidate_path) as image:
        art = np.array(image.convert('RGBA'))
    if original.shape != art.shape:
        raise ValueError('Native dimensions differ; resampling is deliberately unsupported.')
    height, width, _ = original.shape
    rectangles = []
    for rectangle in protected_rects:
        if len(rectangle) != 4 or not all(type(v) is int for v in rectangle):
            raise ValueError('A protected rectangle requires four integer pixel coordinates.')
        x0, y0, x1, y1 = rectangle
        if not (0 <= x0 < x1 <= width and 0 <= y0 < y1 <= height):
            raise ValueError(f'Protected rectangle lies outside the texture: {rectangle}')
        rectangles.append(list(rectangle))
    visible = original[:, :, 3] > 0
    lost = visible & (art[:, :, 3] < cutoff)
    art[lost, :3] = original[lost, :3]
    art[~visible, :3] = original[~visible, :3]
    for x0, y0, x1, y1 in rectangles:
        art[y0:y1, x0:x1, :3] = original[y0:y1, x0:x1, :3]
    art[:, :, 3] = original[:, :, 3]
    output_path.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(art).save(output_path, format='PNG')
    with Image.open(output_path) as image:
        actual = np.array(image.convert('RGBA'))
    if not np.array_equal(actual[:, :, 3], original[:, :, 3]):
        raise RuntimeError('Written alpha does not match the original.')
    for x0, y0, x1, y1 in rectangles:
        if not np.array_equal(actual[y0:y1, x0:x1], original[y0:y1, x0:x1]):
            raise RuntimeError('A protected rectangle changed during export.')
    return {
        'original': str(original_path.resolve()), 'candidate': str(candidate_path.resolve()),
        'output': str(output_path.resolve()), 'size': [width, height], 'alpha_identical': True,
        'protected_rects_xyxy_half_open': rectangles, 'fallback_alpha_cutoff': cutoff,
        'source_rgb_fallback_pixels': int(lost.sum()), 'runtime_tested': False,
        'sha256': hashlib.sha256(output_path.read_bytes()).hexdigest(),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--original', required=True, type=Path)
    parser.add_argument('--candidate', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--protect-rect', nargs=4, type=int, action='append', default=[],
                        metavar=('X0', 'Y0', 'X1', 'Y1'))
    parser.add_argument('--fallback-alpha-cutoff', type=int, default=26)
    parser.add_argument('--receipt', type=Path)
    args = parser.parse_args()
    if args.receipt and args.receipt.exists():
        raise FileExistsError(f'Receipt already exists: {args.receipt}')
    if args.receipt and args.receipt.resolve() in {args.original.resolve(), args.candidate.resolve(), args.output.resolve()}:
        raise ValueError('Receipt must not overwrite an image.')
    report = restore(args.original, args.candidate, args.output,
                     args.protect_rect, args.fallback_alpha_cutoff)
    if args.receipt:
        args.receipt.parent.mkdir(parents=True, exist_ok=True)
        args.receipt.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(report, ensure_ascii=True, indent=2))


if __name__ == '__main__':
    main()
