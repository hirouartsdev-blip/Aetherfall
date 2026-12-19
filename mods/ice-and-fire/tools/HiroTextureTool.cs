// Hiro dragon variant texture tool. Loaded from PowerShell with Add-Type (see tools/hiro-variants.ps1).
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Imaging;
using System.Runtime.InteropServices;

public static class HiroTextureTool
{
    public sealed class Stop
    {
        public double At; public int R, G, B;
        public Stop(double at, int r, int g, int b) { At = at; R = r; G = g; B = b; }
    }

    static Bitmap Load(string path)
    {
        var bytes = System.IO.File.ReadAllBytes(path);
        using (var ms = new System.IO.MemoryStream(bytes))
        using (var tmp = new Bitmap(ms))
            return new Bitmap(tmp);
    }

    static int[] Read(Bitmap bmp)
    {
        var rect = new Rectangle(0, 0, bmp.Width, bmp.Height);
        var data = bmp.LockBits(rect, ImageLockMode.ReadOnly, PixelFormat.Format32bppArgb);
        var px = new int[bmp.Width * bmp.Height];
        Marshal.Copy(data.Scan0, px, 0, px.Length);
        bmp.UnlockBits(data);
        return px;
    }

    static Bitmap Write(int[] px, int w, int h)
    {
        var bmp = new Bitmap(w, h, PixelFormat.Format32bppArgb);
        var data = bmp.LockBits(new Rectangle(0, 0, w, h), ImageLockMode.WriteOnly, PixelFormat.Format32bppArgb);
        Marshal.Copy(px, 0, data.Scan0, px.Length);
        bmp.UnlockBits(data);
        return bmp;
    }

    static double Lum(int c)
    {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0;
    }

    static int Grad(Stop[] stops, double t)
    {
        if (t <= stops[0].At) return Rgb(stops[0].R, stops[0].G, stops[0].B);
        for (int i = 1; i < stops.Length; i++)
        {
            if (t <= stops[i].At)
            {
                var a = stops[i - 1]; var b = stops[i];
                double k = (t - a.At) / Math.Max(1e-6, b.At - a.At);
                return Rgb((int)(a.R + (b.R - a.R) * k), (int)(a.G + (b.G - a.G) * k), (int)(a.B + (b.B - a.B) * k));
            }
        }
        var l = stops[stops.Length - 1];
        return Rgb(l.R, l.G, l.B);
    }

    static int Rgb(int r, int g, int b)
    {
        r = Math.Max(0, Math.Min(255, r)); g = Math.Max(0, Math.Min(255, g)); b = Math.Max(0, Math.Min(255, b));
        return (r << 16) | (g << 8) | b;
    }

    // Hash noise, stable per pixel (cells keep pixel-art blocks readable at higher resolutions).
    static double Noise(int x, int y, int seed)
    {
        unchecked
        {
            uint h = (uint)(x * 374761393 + y * 668265263 + seed * 144269504);
            h = (h ^ (h >> 13)) * 1274126177u;
            h ^= h >> 16;
            return (h & 0xFFFFFF) / (double)0xFFFFFF;
        }
    }

    /// <summary>
    /// Recolours a texture: luminance is normalised over the opaque pixels (so dark and bright originals both use the
    /// whole palette), contrast-shaped, then mapped through the gradient. Speckles add scale detail.
    /// Pixels whose saturation is low and luminance high (teeth, claws, horn tips) can be kept with keepBone.
    /// </summary>
    public static void Recolor(string src, string dst, Stop[] stops, double contrast, int speckleRgb, double speckleDensity,
                               int seed, bool keepBone, int cell)
    {
        using (var bmp = Load(src))
        {
            int w = bmp.Width, h = bmp.Height;
            var px = Read(bmp);
            double min = 1, max = 0;
            foreach (var c in px)
            {
                if (((c >> 24) & 255) < 8) continue;
                double l = Lum(c); if (l < min) min = l; if (l > max) max = l;
            }
            double span = Math.Max(0.05, max - min);
            if (cell < 1) cell = Math.Max(1, w / 256);
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                {
                    int i = y * w + x, c = px[i], a = (c >> 24) & 255;
                    if (a < 8) continue;
                    int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                    int mx = Math.Max(r, Math.Max(g, b)), mn = Math.Min(r, Math.Min(g, b));
                    double sat = mx == 0 ? 0 : (mx - mn) / (double)mx;
                    double l = (Lum(c) - min) / span;
                    if (keepBone && sat < 0.22 && l > 0.62) continue;
                    l = Math.Pow(l, contrast);
                    int outc = Grad(stops, l);
                    if (speckleDensity > 0 && Noise(x / cell, y / cell, seed) < speckleDensity * (1 - l * 0.5))
                        outc = Blend(outc, speckleRgb, 0.55);
                    px[i] = (a << 24) | outc;
                }
            using (var o = Write(px, w, h)) o.Save(dst, ImageFormat.Png);
        }
    }

    static int Blend(int a, int b, double k)
    {
        int r = (int)(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int g = (int)(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = (int)((a & 255) * (1 - k) + (b & 255) * k);
        return Rgb(r, g, bl);
    }

    /// <summary>
    /// Emissive layer: lights the darkest grooves of the source (scale seams) plus sparse noise cells, in glowRgb.
    /// Everything else transparent. Used as an eyes-style (full-bright) overlay.
    /// </summary>
    public static void Glow(string src, string dst, int glowRgb, double threshold, double sparkDensity, int seed, int cell)
    {
        using (var bmp = Load(src))
        {
            int w = bmp.Width, h = bmp.Height;
            var px = Read(bmp);
            var outp = new int[px.Length];
            double min = 1, max = 0;
            foreach (var c in px)
            {
                if (((c >> 24) & 255) < 8) continue;
                double l = Lum(c); if (l < min) min = l; if (l > max) max = l;
            }
            double span = Math.Max(0.05, max - min);
            if (cell < 1) cell = Math.Max(1, w / 256);
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                {
                    int i = y * w + x, c = px[i];
                    if (((c >> 24) & 255) < 8) continue;
                    double l = (Lum(c) - min) / span;
                    bool groove = l < threshold;
                    bool spark = Noise(x / cell, y / cell, seed + 7) < sparkDensity;
                    if (groove || spark)
                    {
                        double k = groove ? 1.0 - l / Math.Max(1e-3, threshold) * 0.6 : 0.8;
                        int alpha = (int)(255 * Math.Max(0.35, Math.Min(1, k)));
                        outp[i] = (alpha << 24) | glowRgb;
                    }
                }
            using (var o = Write(outp, w, h)) o.Save(dst, ImageFormat.Png);
        }
    }

    /// <summary>
    /// Tints the grooves between scales (darkest pixels) with a gradient: deepest pixels get deepRgb, groove edges
    /// edgeRgb, blended by strength. No isolated dots: only pixels that are already dark in the art are touched.
    /// </summary>
    public static void GrooveTint(string src, string dst, int deepRgb, int edgeRgb, double threshold, double strength)
    {
        using (var bmp = Load(src))
        {
            int w = bmp.Width, h = bmp.Height;
            var px = Read(bmp);
            double min = 1, max = 0;
            foreach (var c in px)
            {
                if (((c >> 24) & 255) < 8) continue;
                double l = Lum(c); if (l < min) min = l; if (l > max) max = l;
            }
            double span = Math.Max(0.05, max - min);
            for (int i = 0; i < px.Length; i++)
            {
                int c = px[i], a = (c >> 24) & 255;
                if (a < 8) continue;
                double l = (Lum(c) - min) / span;
                if (l >= threshold) continue;
                double depth = 1 - l / threshold;                   // 1 at the bottom of the groove, 0 at its edge
                int tint = Blend(edgeRgb, deepRgb, depth);
                px[i] = (a << 24) | Blend(c & 0xFFFFFF, tint, strength * (0.35 + 0.65 * Math.Sqrt(1 - depth * 0.5)));
            }
            using (var o = Write(px, w, h)) o.Save(dst, ImageFormat.Png);
        }
    }

    /// <summary>
    /// Grows a vanilla sprite (moss) over the upward faces of the model's cubes in a box-UV texture.
    /// cubes: 5 ints per cube (u, v, dx, dy, dz) in UV units of a texture srcUvW wide. coverage 0..1.
    /// Top faces fill first, side faces grow downward from their top edge with ragged drips. Writes the composite
    /// (dst) and, when maskDst is given, the moss-only layer (transparent elsewhere) for runtime growth stages.
    /// </summary>
    public static void MossOverlay(string src, string dst, string maskDst, int srcUvW, int[] cubes, string spritePath, double coverage, int seed)
    {
        using (var bmp = Load(src))
        using (var spr = Load(spritePath))
        {
            int w = bmp.Width, h = bmp.Height;
            double ppu = w / (double)srcUvW;
            var px = Read(bmp);
            var mask = new int[px.Length];
            var sp = Read(spr);
            int sw = spr.Width, sh = Math.Min(spr.Height, spr.Width);
            for (int c = 0; c + 4 < cubes.Length; c += 5)
            {
                int u = cubes[c], v = cubes[c + 1], dx = cubes[c + 2], dy = cubes[c + 3], dz = cubes[c + 4];
                var faces = Faces(u, v, dx, dy, dz);
                for (int f = 0; f < 6; f++)
                {
                    if (f == 1) continue; // bottom face stays bare
                    int fx0 = (int)Math.Round(faces[f][0] * ppu), fy0 = (int)Math.Round(faces[f][1] * ppu);
                    int fw = (int)Math.Round(faces[f][2] * ppu), fh = (int)Math.Round(faces[f][3] * ppu);
                    for (int y = 0; y < fh; y++)
                        for (int x = 0; x < fw; x++)
                        {
                            int X = fx0 + x, Y = fy0 + y;
                            if (X < 0 || Y < 0 || X >= w || Y >= h) continue;
                            int i = Y * w + X;
                            if (((px[i] >> 24) & 255) < 8) continue;
                            double reach;
                            if (f == 0) reach = coverage * 1.6;                      // top: almost fully covered
                            else
                            {
                                // sides: moss hangs from the top edge; ragged per column (2px cells)
                                double col = Noise((X / 2), c, seed + 5);
                                double depth = y / (double)Math.Max(1, fh);
                                reach = coverage * (0.9 + col * 0.9) - depth * 1.4;
                            }
                            double n = Noise(X / 2, Y / 2, seed + 11) * 0.5 + Noise(X, Y, seed + 12) * 0.5;
                            if (n < reach)
                            {
                                int s = sp[(Y % sh) * sw + (X % sw)];
                                px[i] = (255 << 24) | (s & 0xFFFFFF);
                                mask[i] = (255 << 24) | (s & 0xFFFFFF);
                            }
                        }
                }
            }
            using (var o = Write(px, w, h)) o.Save(dst, ImageFormat.Png);
            if (!string.IsNullOrEmpty(maskDst)) using (var m = Write(mask, w, h)) m.Save(maskDst, ImageFormat.Png);
        }
    }

    /// <summary>
    /// Re-lays a box-UV texture for a model whose cubes were resized ("inflated") and re-packed.
    /// cubes: 10 ints per cube (oldU, oldV, odx, ody, odz, newU, newV, ndx, ndy, ndz) in UV units.
    /// Each of the six faces of the new cube is filled from the matching face of the old cube with nearest-neighbour
    /// scaling, so the original hand-painted scales are kept, just stretched to the new proportions.
    /// The pixel density (texture pixels per UV unit) of the source is kept.
    /// </summary>
    public static void RemapInflated(string src, string dst, int srcUvW, int[] cubes, int newUvW, int newUvH)
    {
        using (var bmp = Load(src))
        {
            int sw = bmp.Width, sh = bmp.Height;
            double ppu = sw / (double)srcUvW;
            var spx = Read(bmp);
            int dw = (int)Math.Round(newUvW * ppu), dh = (int)Math.Round(newUvH * ppu);
            var dpx = new int[dw * dh];
            for (int c = 0; c + 9 < cubes.Length; c += 10)
            {
                int ou = cubes[c], ov = cubes[c + 1], ox = cubes[c + 2], oy = cubes[c + 3], oz = cubes[c + 4];
                int nu = cubes[c + 5], nv = cubes[c + 6], nx = cubes[c + 7], ny = cubes[c + 8], nz = cubes[c + 9];
                // faces: (u offset, v offset, width, height) for top, bottom, east, north, west, south
                int[][] of = Faces(ou, ov, ox, oy, oz), nf = Faces(nu, nv, nx, ny, nz);
                for (int f = 0; f < 6; f++)
                {
                    double sx0 = of[f][0] * ppu, sy0 = of[f][1] * ppu, sW = of[f][2] * ppu, sH = of[f][3] * ppu;
                    int dx0 = (int)Math.Round(nf[f][0] * ppu), dy0 = (int)Math.Round(nf[f][1] * ppu);
                    int dW = (int)Math.Round(nf[f][2] * ppu), dH = (int)Math.Round(nf[f][3] * ppu);
                    if (dW <= 0 || dH <= 0 || sW <= 0 || sH <= 0) continue;
                    for (int y = 0; y < dH; y++)
                        for (int x = 0; x < dW; x++)
                        {
                            int sx = (int)(sx0 + Math.Min(sW - 1, (x + 0.5) * sW / dW));
                            int sy = (int)(sy0 + Math.Min(sH - 1, (y + 0.5) * sH / dH));
                            int X = dx0 + x, Y = dy0 + y;
                            if (sx < 0 || sy < 0 || sx >= sw || sy >= sh || X < 0 || Y < 0 || X >= dw || Y >= dh) continue;
                            dpx[Y * dw + X] = spx[sy * sw + sx];
                        }
                }
            }
            using (var o = Write(dpx, dw, dh)) o.Save(dst, ImageFormat.Png);
        }
    }

    static int[][] Faces(int u, int v, int dx, int dy, int dz)
    {
        return new[]
        {
            new[] { u + dz, v, dx, dz },               // top
            new[] { u + dz + dx, v, dx, dz },          // bottom
            new[] { u, v + dz, dz, dy },               // east
            new[] { u + dz, v + dz, dx, dy },          // north
            new[] { u + dz + dx, v + dz, dz, dy },     // west
            new[] { u + 2 * dz + dx, v + dz, dx, dy }  // south
        };
    }

    /// <summary>
    /// Paints each add-on cube's box-UV layout by material so faces read correctly on the model.
    /// boxes: 6 ints per cube (u, v, dx, dy, dz, mode). Modes: 0 skin (dark back, light belly, scale rows),
    /// 1 leaf (midrib + veins), 2 horn (dark base to pale tip along Z), 3 rock (noise + optional glowing veins).
    /// Box-UV layout: row 0 (height dz): top at u+dz, bottom at u+dz+dx; row 1 (height dy): east u, north u+dz,
    /// west u+dz+dx, south u+2dz+dx.
    /// </summary>
    public static void PaintBoxes(string dst, string glowDst, int size, int[] boxes, Stop[] skin, Stop[] leaf, Stop[] horn, Stop[] rock,
                                  int veinRgb, double veinDensity, int seed)
    {
        var px = new int[size * size];
        var glow = new int[size * size];
        for (int b = 0; b + 8 < boxes.Length; b += 9)
        {
            int u = boxes[b], v = boxes[b + 1], dx = boxes[b + 2], dy = boxes[b + 3], dz = boxes[b + 4], mode = boxes[b + 5], tint = boxes[b + 6];
            // Gradient range (percent) for stacked segments: base segment 0..55, tip segment 55..100, etc.
            double g0 = boxes[b + 7] / 100.0, g1 = boxes[b + 8] / 100.0;
            int w = 2 * (dx + dz), h = dz + dy;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                {
                    int X = u + x, Y = v + y;
                    if (X < 0 || Y < 0 || X >= size || Y >= size) continue;
                    // Which face, and the coordinates inside it.
                    double fy; bool top = false, bottom = false; double along = 0;
                    if (y < dz)
                    {
                        if (x < dz || x >= dz + 2 * dx) continue;
                        top = x < dz + dx; bottom = !top;
                        fy = top ? 0.0 : 1.0;
                        along = y / Math.Max(1.0, dz - 1.0);
                    }
                    else
                    {
                        fy = (y - dz + 0.5) / Math.Max(1.0, dy);
                        int fx = x;
                        if (fx < dz) along = fx / Math.Max(1.0, dz - 1.0);
                        else if (fx >= dz + dx && fx < 2 * dz + dx) along = 1 - (fx - dz - dx) / Math.Max(1.0, dz - 1.0);
                        else along = 0.5;
                    }
                    double n = Noise(X, Y, seed);
                    int c;
                    switch (mode)
                    {
                        case 1: // leaf: lighter midrib along the long axis, darker edges, diagonal veins
                        {
                            double edge = Math.Abs(fy - 0.5) * 2;
                            double rib = (y >= dz && Math.Abs(fy - 0.5) < 0.12) ? 0.25 : 0;
                            double veinK = Math.Abs(Math.Sin((x + y * 0.8) * 1.3)) < 0.18 ? 0.12 : 0;
                            c = Grad(leaf, Math.Max(0, Math.Min(1, 0.65 - edge * 0.35 + rib + veinK + (n - 0.5) * 0.15)));
                            break;
                        }
                        case 2: // horn / antler: dark at the root, pale at the tip, ring marks
                        {
                            double ring = (Y % 3 == 0) ? -0.08 : 0;
                            c = Grad(horn, Math.Max(0, Math.Min(1, along * 0.8 + 0.1 + ring + (n - 0.5) * 0.1)));
                            break;
                        }
                        case 3: // rock
                        {
                            double t = Math.Max(0, Math.Min(1, 0.7 * n + 0.3 * (1 - fy)));
                            c = Grad(rock, t);
                            bool vein = veinDensity > 0 && Math.Abs(Math.Sin((X + Noise(X / 3, Y / 3, seed + 3) * 6) * 0.9 + Y * 0.35)) < veinDensity;
                            if (vein) { c = Blend(c, veinRgb, 0.7); glow[Y * size + X] = (230 << 24) | veinRgb; }
                            break;
                        }
                        case 4: // flower: petal colour (tint) with a warm centre on the top face, darker sepal sides
                        {
                            if (top)
                            {
                                int fx = x - dz, fz = y;
                                bool centre = Math.Abs(fx - (dx - 1) / 2.0) <= 0.6 && Math.Abs(fz - (dz - 1) / 2.0) <= 0.6;
                                c = centre ? Rgb(250, 214, 70) : Blend(tint, 0xFFFFFF, n * 0.25);
                            }
                            else if (bottom) c = Rgb(46, 92, 38);
                            else c = Blend(tint, 0x000000, 0.15 + fy * 0.35);
                            break;
                        }
                        case 6: // spine: skin-dark at the root, crystal-bright at the tip; glow alpha rises toward the tip
                        {
                            // Side faces: fy 0 = cube's top (the tip for upward spines). Top face = tip, bottom face = root.
                            double h01 = top ? 1.0 : bottom ? 0.0 : 1.0 - fy;
                            double g = g0 + (g1 - g0) * h01;          // position along the whole stacked spine
                            c = Grad(horn, Math.Max(0, Math.Min(1, g + (n - 0.5) * 0.06)));
                            double a = Math.Pow(Math.Max(0, Math.Min(1, (g - 0.15) / 0.85)), 1.6);
                            if (a > 0.02)
                            {
                                int glowC = Blend(tint, 0xFFFFFF, Math.Max(0, (g - 0.7) / 0.3) * 0.75);   // tip turns almost white
                                glow[Y * size + X] = ((int)(255 * a) << 24) | glowC;
                            }
                            break;
                        }
                        case 5: // moss: lumpy greens, lighter on top
                        {
                            double t = top ? 0.75 : bottom ? 0.2 : 0.65 - fy * 0.45;
                            c = Grad(leaf, Math.Max(0, Math.Min(1, t + (Noise(X / 2, Y / 2, seed + 9) - 0.5) * 0.35)));
                            break;
                        }
                        default: // skin: back (top) dark -> belly (bottom) light, staggered scale rows
                        {
                            double t = top ? 0.18 : bottom ? 0.92 : 0.2 + fy * 0.7;
                            bool scaleEdge = ((Y + ((X / 2) % 2)) % 3) == 0;
                            if (scaleEdge) t -= 0.07;
                            c = Grad(skin, Math.Max(0, Math.Min(1, t + (n - 0.5) * 0.08)));
                            break;
                        }
                    }
                    px[Y * size + X] = (255 << 24) | c;
                }
        }
        using (var o = Write(px, size, size)) o.Save(dst, ImageFormat.Png);
        if (!string.IsNullOrEmpty(glowDst))
            using (var g = Write(glow, size, size)) g.Save(glowDst, ImageFormat.Png);
    }

    /// <summary>
    /// Procedural texture for the add-on cubes (rock plates, crystals, horns...). Gradient by vertical position within
    /// each 8px band plus noise; optional glowing veins written to a second file.
    /// </summary>
    public static void AddonSheet(string dst, string glowDst, int w, int h, Stop[] stops, int veinRgb, double veinDensity, int seed)
    {
        var px = new int[w * h];
        var glow = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
            {
                double n = Noise(x, y, seed) * 0.35 + Noise(x / 2, y / 2, seed + 1) * 0.35 + Noise(x / 4, y / 4, seed + 2) * 0.3;
                double band = (y % 8) / 7.0;
                double t = Math.Max(0, Math.Min(1, 0.65 * n + 0.35 * (1 - band)));
                px[y * w + x] = (255 << 24) | Grad(stops, t);
                bool vein = veinDensity > 0 && (Math.Abs(Math.Sin((x + Noise(x / 3, y / 3, seed + 3) * 6) * 0.9 + y * 0.35)) < veinDensity);
                if (vein)
                {
                    px[y * w + x] = (255 << 24) | Blend(px[y * w + x], veinRgb, 0.7);
                    glow[y * w + x] = (230 << 24) | veinRgb;
                }
            }
        using (var o = Write(px, w, h)) o.Save(dst, ImageFormat.Png);
        if (!string.IsNullOrEmpty(glowDst))
            using (var g = Write(glow, w, h)) g.Save(glowDst, ImageFormat.Png);
    }
}
