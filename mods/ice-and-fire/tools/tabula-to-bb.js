(function (MODEL, TEXTURE_URL, NAME, ADDONS, ADDON_TEX_URL, HIDE, BONESCALE, ROOTDROP, SPRITES) {
    /* Builds a Blockbench "free" project from an Ice and Fire Tabula model.json.
       Tabula/MC model space is rotated 180 degrees around Z to Blockbench (x -> -x, y -> -y): rotation (rx, ry, rz) -> (-rx, -ry, rz).
       Child rotation points are relative to the parent's rotation point; Blockbench nests groups so rest-frame sums are correct.
       BONESCALE {bone: s}: uniform scale of a bone and its subtree around the bone pivot (same as AdvancedModelBox scale).
       ROOTDROP: pixels the whole model is lowered (short legs keep the feet on the ground).
       ADDONS: [{parent, name, pos, off, dim, rot, uv, mirror}] in Tabula space; parent may be a bone or an earlier add-on. */
    newProject(Formats.free);
    Project.name = NAME;
    Project.texture_width = MODEL.textureWidth;
    Project.texture_height = MODEL.textureHeight;
    const tex = new Texture({ name: NAME + '.png' }).fromDataURL(TEXTURE_URL).add(false);
    let addonTex = null;
    if (ADDON_TEX_URL) addonTex = new Texture({ name: NAME + '_addons.png' }).fromDataURL(ADDON_TEX_URL).add(false);
    const groups = {};
    const scales = BONESCALE || {};

    function conv(c, parentGroup, parentOrigin, texture, kParent) {
        const p = c.position, o = c.offset, d = c.dimensions, r = c.rotation;
        const k = kParent * (scales[c.name] || 1);
        const origin = [parentOrigin[0] - p[0] * kParent, parentOrigin[1] - p[1] * kParent, parentOrigin[2] + p[2] * kParent];
        const g = new Group({ name: c.name, origin: origin, rotation: [-r[0], -r[1], r[2]] });
        g.addTo(parentGroup || undefined).init();
        groups[c.name] = { group: g, origin: origin, k: k };
        if (d[0] > 0 || d[1] > 0 || d[2] > 0) {
            const from = [origin[0] - (o[0] + d[0]) * k, origin[1] - (o[1] + d[1]) * k, origin[2] + o[2] * k];
            const to = [from[0] + d[0] * k, from[1] + d[1] * k, from[2] + d[2] * k];
            const cube = new Cube({ name: c.name, from: from, to: to, origin: origin, box_uv: true, uv_offset: c.txOffset.slice(), mirror_uv: !!c.txMirror });
            cube.addTo(g).init();
            cube.applyTexture(texture || tex, true);
        }
        (c.children || []).forEach(ch => conv(ch, g, origin, texture, k));
    }
    MODEL.cubes.forEach(c => conv(c, null, [0, 24 - (ROOTDROP || 0), 0], tex, 1));
    const spriteTex = {};
    Object.keys(SPRITES || {}).forEach(n => {
        const st = new Texture({ name: n + '.png' }).fromDataURL(SPRITES[n]).add(false);
        st.uv_width = 16; st.uv_height = 16;
        spriteTex[n] = st;
    });
    (ADDONS || []).forEach(a => {
        const parent = groups[a.parent];
        if (!parent) return;
        if (a.sprite && spriteTex[a.sprite]) {
            const k = parent.k, p = a.pos, o = a.off, d = a.dim, r = a.rot;
            const origin = [parent.origin[0] - p[0] * k, parent.origin[1] - p[1] * k, parent.origin[2] + p[2] * k];
            const g = new Group({ name: a.name, origin: origin, rotation: [-r[0], -r[1], r[2]] }).addTo(parent.group).init();
            groups[a.name] = { group: g, origin: origin, k: k };
            const from = [origin[0] - (o[0] + d[0]) * k, origin[1] - (o[1] + d[1]) * k, origin[2] + o[2] * k];
            const to = [from[0] + d[0] * k, from[1] + d[1] * k, from[2] + d[2] * k];
            const cube = new Cube({ name: a.name, from: from, to: to, origin: origin, box_uv: false }).addTo(g).init();
            const t = spriteTex[a.sprite];
            const sz = { north: [d[0], d[1]], south: [d[0], d[1]], east: [d[2], d[1]], west: [d[2], d[1]], up: [d[0], d[2]], down: [d[0], d[2]] };
            Object.keys(cube.faces).forEach(f => {
                const s = sz[f];
                if (!s || s[0] <= 0 || s[1] <= 0) { cube.faces[f].texture = null; return; }
                const w = Math.min(16, s[0] * 4), h = Math.min(16, s[1] * 4);
                cube.faces[f].texture = t.uuid;
                cube.faces[f].uv = [0, 0, w, h];
            });
            return;
        }
        conv({ name: a.name, position: a.pos, offset: a.off, dimensions: a.dim, rotation: a.rot, txOffset: a.uv, txMirror: a.mirror, children: [] },
            parent.group, parent.origin, addonTex || tex, parent.k);
    });
    (HIDE || []).forEach(n => { const g = groups[n]; if (g) { g.group.visibility = false; g.group.forEachChild(ch => { ch.visibility = false; }, undefined, true); } });
    Canvas.updateAll();
    return { groups: Object.keys(groups).length, cubes: Cube.all.length };
})
