# Hiro dragon variants: UV packing, texture generation and Blockbench preview.
#   . .\tools\hiro-variants.ps1
#   Update-VariantUV magma          # assigns box-UV offsets to the add-ons (writes back into tools/variants/magma.json)
#   New-VariantTextures magma       # writes all textures into the mod resources
#   Show-VariantPreview magma 4     # imports into Blockbench (needs Blockbench open) and saves a screenshot
$ErrorActionPreference = 'Stop'
$script:Root = Split-Path $PSScriptRoot -Parent
$script:Res = Join-Path $script:Root 'common\src\main\resources\assets\iceandfire'
[Threading.Thread]::CurrentThread.CurrentCulture = [Globalization.CultureInfo]::InvariantCulture
if (-not ('HiroTextureTool' -as [type])) { Add-Type -Path (Join-Path $PSScriptRoot 'HiroTextureTool.cs') -ReferencedAssemblies System.Drawing }
. (Join-Path $PSScriptRoot 'bb-mcp.ps1')

function Get-VariantSpec([string]$Id) {
    return Get-Content (Join-Path $PSScriptRoot "variants\$Id.json") -Raw -Encoding UTF8 | ConvertFrom-Json
}

function Save-VariantSpec($Spec) {
    $json = $Spec | ConvertTo-Json -Depth 20
    [IO.File]::WriteAllText((Join-Path $PSScriptRoot "variants\$($Spec.id).json"), $json, (New-Object Text.UTF8Encoding($false)))
}

function ConvertTo-Stops($Palette) {
    return [HiroTextureTool+Stop[]]@($Palette | ForEach-Object { [HiroTextureTool+Stop]::new([double]$_[0], [int]$_[1], [int]$_[2], [int]$_[3]) })
}

function Update-VariantUV([string]$Id) {
    # Shelf packer for box-UV regions: width 2*(dx+dz), height dz+dy.
    $spec = Get-VariantSpec $Id
    $size = 64
    while ($true) {
        $x = 0; $y = 0; $row = 0; $ok = $true
        foreach ($a in $spec.addons) {
            $dx = [Math]::Ceiling([double]$a.dim[0]); $dy = [Math]::Ceiling([double]$a.dim[1]); $dz = [Math]::Ceiling([double]$a.dim[2])
            $w = 2 * ($dx + $dz); $h = $dz + $dy
            if ($x + $w -gt $size) { $x = 0; $y += $row; $row = 0 }
            if ($y + $h -gt $size) { $ok = $false; break }
            $a | Add-Member -NotePropertyName uv -NotePropertyValue @([int]$x, [int]$y) -Force
            $x += $w; if ($h -gt $row) { $row = $h }
        }
        if ($ok) { break }
        $size *= 2
    }
    $spec | Add-Member -NotePropertyName addonTextureSize -NotePropertyValue $size -Force
    Save-VariantSpec $spec
    return $size
}

function Get-BaseTypeFolder($Spec) { return "$($Spec.base)dragon" }

function Get-InflatedModel($Spec) {
    # Resizes cubes listed in spec.inflate ({cube: {s:[sx,sy,sz], a:[ax,ay,az]}}; anchor 0 = keep min side, 1 = keep max side),
    # re-packs every cube's box UV and returns the new model JSON plus the old->new UV mapping for RemapInflated.
    $json = Get-TabulaModelJson (Get-BaseTypeFolder $Spec) 'ground'
    $model = $json | ConvertFrom-Json
    $all = New-Object System.Collections.Generic.List[object]
    function Add-Cubes($list) { foreach ($c in $list) { $all.Add($c); if ($c.children) { Add-Cubes $c.children } } }
    Add-Cubes $model.cubes
    $map = New-Object System.Collections.Generic.List[int]
    $items = @()
    foreach ($c in $all) {
        $od = @([int][Math]::Round([double]$c.dimensions[0]), [int][Math]::Round([double]$c.dimensions[1]), [int][Math]::Round([double]$c.dimensions[2]))
        $nd = $od.Clone()
        $inf = if ($Spec.inflate) { $Spec.inflate.($c.name) } else { $null }
        if ($inf) {
            $anchor = if ($inf.a) { $inf.a } else { @(0.5, 0.5, 0.5) }
            $newOff = @()
            for ($i = 0; $i -lt 3; $i++) {
                $nd[$i] = [int][Math]::Max(1, [Math]::Round($od[$i] * [double]$inf.s[$i]))
                if ($od[$i] -eq 0) { $nd[$i] = 0 }
                $newOff += [double]$c.offset[$i] + ($od[$i] - $nd[$i]) * [double]$anchor[$i]
            }
            $c.offset = $newOff
            $c.dimensions = @($nd[0], $nd[1], $nd[2])
        }
        $items += [pscustomobject]@{ cube = $c; od = $od; nd = $nd; w = 2 * ($nd[0] + $nd[2]); h = $nd[2] + $nd[1] }
    }
    $W = [int]$model.textureWidth
    $x = 0; $y = 0; $row = 0
    foreach ($it in ($items | Sort-Object -Property h -Descending)) {
        if ($x + $it.w -gt $W) { $x = 0; $y += $row; $row = 0 }
        $old = $it.cube.txOffset
        $map.AddRange([int[]]@([int]$old[0], [int]$old[1], $it.od[0], $it.od[1], $it.od[2], $x, $y, $it.nd[0], $it.nd[1], $it.nd[2]))
        $it.cube.txOffset = @($x, $y)
        $x += $it.w; if ($it.h -gt $row) { $row = $it.h }
    }
    $H = 128; while ($H -lt $y + $row) { $H *= 2 }
    $srcW = $W
    $model.textureHeight = $H
    $out = $model | ConvertTo-Json -Depth 64 -Compress
    return [pscustomobject]@{ json = $out; map = $map.ToArray(); srcUvW = $srcW; uvW = $W; uvH = $H }
}

function Get-ModelCubeUVs([string]$ModelJson) {
    $model = $ModelJson | ConvertFrom-Json
    $list = New-Object System.Collections.Generic.List[int]
    function Add-UV($cubes) { foreach ($c in $cubes) { $list.AddRange([int[]]@([int]$c.txOffset[0], [int]$c.txOffset[1], [int][Math]::Round([double]$c.dimensions[0]), [int][Math]::Round([double]$c.dimensions[1]), [int][Math]::Round([double]$c.dimensions[2]))); if ($c.children) { Add-UV $c.children } } }
    Add-UV $model.cubes
    return $list.ToArray()
}

function Get-VariantSourceTexture($Spec, [string]$SrcPath, $Inflated, [string]$TmpDir) {
    # With inflate, every base texture is first re-laid onto the new UV layout.
    if (-not $Inflated) { return $SrcPath }
    $dst = Join-Path $TmpDir ("remap_" + [IO.Path]::GetFileName($SrcPath))
    [HiroTextureTool]::RemapInflated($SrcPath, $dst, $Inflated.srcUvW, $Inflated.map, $Inflated.uvW, $Inflated.uvH)
    return $dst
}

function New-VariantTextures([string]$Id, [int[]]$Stages = @(1, 2, 3, 4, 5), [string]$OutDir) {
    $spec = Get-VariantSpec $Id
    $folder = Get-BaseTypeFolder $spec
    $srcDir = Join-Path $script:Res "textures\entity\$folder"
    if (-not $OutDir) { $OutDir = $srcDir }
    $stops = ConvertTo-Stops $spec.palette
    $speckle = [Convert]::ToInt32($spec.speckle, 16)
    $seed = [Math]::Abs($Id.GetHashCode()) % 100000
    $base = $spec.baseColor
    $inflated = if ($spec.inflate) { Get-InflatedModel $spec } else { $null }
    $tmp = Join-Path $env:TEMP "hiro_variant_remap_$Id"; New-Item -ItemType Directory -Force $tmp | Out-Null
    if ($inflated) {
        $outModel = Join-Path $PSScriptRoot "variants\out"; New-Item -ItemType Directory -Force $outModel | Out-Null
        [IO.File]::WriteAllText((Join-Path $outModel "$Id.model.json"), $inflated.json, (New-Object Text.UTF8Encoding($false)))
    }
    foreach ($s in $Stages) {
        foreach ($suffix in @('', '_sleeping')) {
            $src = Get-VariantSourceTexture $spec (Join-Path $srcDir "$base`_$s$suffix.png") $inflated $tmp
            $dstTex = Join-Path $OutDir "$Id`_$s$suffix.png"
            [HiroTextureTool]::Recolor($src, $dstTex, $stops, [double]$spec.contrast, $speckle, [double]$spec.speckleDensity, $seed, $true, 0)
            if ($spec.groove) {
                [HiroTextureTool]::GrooveTint($dstTex, $dstTex, [Convert]::ToInt32($spec.groove.deep, 16), [Convert]::ToInt32($spec.groove.edge, 16), [double]$spec.groove.threshold, [double]$spec.groove.strength)
            }
            if ($spec.mossOverlay) {
                $modelJson = if ($inflated) { $inflated.json } else { Get-TabulaModelJson $folder 'ground' }
                $cubeArr = Get-ModelCubeUVs $modelJson
                $sprite = Join-Path "$env:TEMP\hiro_vanilla_sprites" "$($spec.mossOverlay.sprite).png"
                $uvW = ($modelJson | ConvertFrom-Json).textureWidth
                [HiroTextureTool]::MossOverlay($dstTex, $dstTex, $null, [int]$uvW, $cubeArr, $sprite, [double]$spec.mossOverlay.coverage, $seed)
            }
        }
        # Eyes keep their own colour from the base (or the variant's eye colour when given).
        $eyesSrc = Get-VariantSourceTexture $spec (Join-Path $srcDir "$base`_$s`_eyes.png") $inflated $tmp
        if ($spec.eyes) {
            $eyeStops = ConvertTo-Stops $spec.eyes
            [HiroTextureTool]::Recolor($eyesSrc, (Join-Path $OutDir "$Id`_$s`_eyes.png"), $eyeStops, 1.0, 0, 0, $seed, $false, 0)
        } else { Copy-Item $eyesSrc (Join-Path $OutDir "$Id`_$s`_eyes.png") -Force }
        if ($spec.glow) {
            $glowSrc = Get-VariantSourceTexture $spec (Join-Path $srcDir "$base`_$s.png") $inflated $tmp
            [HiroTextureTool]::Glow($glowSrc, (Join-Path $OutDir "$Id`_$s`_glow.png"), [Convert]::ToInt32($spec.glow.rgb, 16), [double]$spec.glow.threshold, [double]$spec.glow.spark, $seed, 0)
        }
    }
    $male = Join-Path $srcDir "male_$base.png"
    if (Test-Path $male) { [HiroTextureTool]::Recolor((Get-VariantSourceTexture $spec $male $inflated $tmp), (Join-Path $OutDir "male_$Id.png"), $stops, [double]$spec.contrast, 0, 0, $seed, $true, 0) }
    $egg = Join-Path $srcDir "egg_$base.png"
    if (Test-Path $egg) { [HiroTextureTool]::Recolor($egg, (Join-Path $OutDir "egg_$Id.png"), $stops, [double]$spec.contrast, $speckle, [double]$spec.speckleDensity, $seed, $false, 0) }
    # Add-on sheet
    $addonDir = Join-Path $script:Res 'textures\entity\hiro_variants'
    if ($OutDir -ne $srcDir) { $addonDir = $OutDir }
    New-Item -ItemType Directory -Force $addonDir | Out-Null
    $size = if ($spec.addonTextureSize) { [int]$spec.addonTextureSize } else { 64 }
    $vein = if ($spec.addonVein) { [Convert]::ToInt32($spec.addonVein.rgb, 16) } else { 0 }
    $density = if ($spec.addonVein) { [double]$spec.addonVein.density } else { 0 }
    $hasSpines = @($spec.addons | Where-Object { $_.paint -eq 'spine' }).Count -gt 0
    $glowPath = if (($spec.addonVein -and $spec.addonVein.glow -ne $false) -or $hasSpines) { Join-Path $addonDir "$Id`_addons_glow.png" } else { $null }
    # Per-cube painting by material ("paint": skin | leaf | horn | rock; default rock).
    $modes = @{ skin = 0; leaf = 1; horn = 2; rock = 3; flower = 4; moss = 5; spine = 6 }
    $boxes = New-Object System.Collections.Generic.List[int]
    foreach ($a in $spec.addons) {
        $paint = if ($a.paint) { $a.paint } else { 'rock' }
        $tint = if ($a.color) { [Convert]::ToInt32($a.color, 16) } else { 0 }
        $grad = if ($a.grad) { @([int](100 * [double]$a.grad[0]), [int](100 * [double]$a.grad[1])) } else { @(0, 100) }
        $boxes.AddRange([int[]]@($a.uv[0], $a.uv[1], [Math]::Max(1, [Math]::Ceiling([double]$a.dim[0])), [Math]::Max(1, [Math]::Ceiling([double]$a.dim[1])), [Math]::Max(1, [Math]::Ceiling([double]$a.dim[2])), $modes[$paint], $tint, $grad[0], $grad[1]))
    }
    $skin = if ($spec.skinPalette) { ConvertTo-Stops $spec.skinPalette } else { $stops }
    $leaf = if ($spec.leafPalette) { ConvertTo-Stops $spec.leafPalette } else { ConvertTo-Stops $spec.addonPalette }
    $horn = if ($spec.hornPalette) { ConvertTo-Stops $spec.hornPalette } else { ConvertTo-Stops @(@(0, 60, 48, 36), @(1, 220, 210, 186)) }
    $rock = ConvertTo-Stops $spec.addonPalette
    [HiroTextureTool]::PaintBoxes((Join-Path $addonDir "$Id`_addons.png"), $glowPath, $size, $boxes.ToArray(), $skin, $leaf, $horn, $rock, $vein, $density, $seed)
}

function Get-TabulaModelJson([string]$TypeFolder, [string]$Pose = 'ground') {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $path = Join-Path $script:Res "models\tabula\$TypeFolder\$TypeFolder`_$Pose.tbl"
    $z = [IO.Compression.ZipFile]::OpenRead($path)
    try { $e = $z.Entries | Where-Object Name -eq 'model.json'; $txt = (New-Object IO.StreamReader($e.Open())).ReadToEnd() } finally { $z.Dispose() }
    $txt = [regex]::Replace($txt, '"(parentIdentifier|identifier)"\s*:\s*"(?:[^"\\]|\\.)*"\s*,?', '')
    return [regex]::Replace($txt, ',\s*}', '}')
}

function ConvertTo-SafeDataUrl([string]$Path) {
    $b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($Path)).Replace('/', '_')
    return "'data:image/png;base64,' + '$b64'.replace(/_/g, String.fromCharCode(47))"
}

function Show-VariantPreview([string]$Id, [int]$Stage = 4, [string]$Pose = 'ground', [string]$Shot) {
    $spec = Get-VariantSpec $Id
    $tmp = Join-Path $env:TEMP "hiro_variant_preview"; New-Item -ItemType Directory -Force $tmp | Out-Null
    New-VariantTextures $Id @($Stage) $tmp
    $model = if ($spec.inflate) { [IO.File]::ReadAllText((Join-Path $PSScriptRoot "variants\out\$Id.model.json")) } else { Get-TabulaModelJson (Get-BaseTypeFolder $spec) $Pose }
    $js = [regex]::Replace([IO.File]::ReadAllText((Join-Path $PSScriptRoot 'tabula-to-bb.js')), '/\*[\s\S]*?\*/', '')
    $addons = @($spec.addons | ForEach-Object { @{ name = $_.name; parent = $_.parent; pos = $_.pos; off = $_.off; dim = $_.dim; rot = $_.rot; uv = $_.uv; mirror = [bool]$_.mirror; sprite = $_.sprite } }) | ConvertTo-Json -Depth 6 -Compress
    if (-not $addons) { $addons = '[]' }
    if (-not $addons.StartsWith('[')) { $addons = "[$addons]" }
    $hideList = @($spec.hide | Where-Object { $_ }); $hide = if ($hideList.Count -eq 0) { '[]' } else { ConvertTo-Json -InputObject $hideList -Compress }
    $boneScale = if ($spec.boneScale) { $spec.boneScale | ConvertTo-Json -Compress } else { '{}' }
    $drop = if ($spec.rootDrop) { [double]$spec.rootDrop } else { 0 }
    $spriteNames = @($spec.addons | Where-Object { $_.sprite } | ForEach-Object { $_.sprite } | Select-Object -Unique)
    $spriteParts = @($spriteNames | ForEach-Object { "'$_': " + (ConvertTo-SafeDataUrl (Join-Path "$env:TEMP\hiro_vanilla_sprites" "$_.png")) })
    $sprites = '{' + ($spriteParts -join ', ') + '}'
    $code = "$js($model, $(ConvertTo-SafeDataUrl (Join-Path $tmp "$Id`_$Stage.png")), 'hiro_$Id', $addons, $(ConvertTo-SafeDataUrl (Join-Path $tmp "$Id`_addons.png")), $hide, $boneScale, $drop, $sprites)"
    Invoke-BBTool 'risky_eval' @{ code = "(async function(){ for (const p of ModelProject.all.slice()) { if (p.name === 'hiro_$Id' || p.name.startsWith('hiro_') || p.name === 'firedragon_red_base') { p.saved = true; await p.close(true); } } return ModelProject.all.length; })()" } | Out-Null
    $r = Invoke-BBTool 'risky_eval' @{ code = $code }
    $r.result.content | ForEach-Object { $_.text }
    $cam = "(function(){ const p = ModelProject.all.filter(x => x.name === 'hiro_$Id'); p[p.length-1].select(); const pv = Preview.selected || Preview.all[0]; pv.camera.position.set(-62,40,-58); pv.controls.target.set(0,12,0); pv.controls.update(); return 1; })()"
    Invoke-BBTool 'risky_eval' @{ code = $cam } | Out-Null
    Start-Sleep -Milliseconds 800
    if ($Shot) {
        $s = Invoke-BBTool 'capture_app_screenshot' @{ max_size = 1400; format = 'png' }
        $img = $s.result.content | Where-Object type -eq 'image' | Select-Object -First 1
        [IO.File]::WriteAllBytes($Shot, [Convert]::FromBase64String($img.data))
    }
}

function Get-VariantReview([string]$Id, [string]$OutPng) {
    # 2x2 contact sheet (3/4 front, side, top, front) of the current Blockbench project, light background, viewport only.
    Add-Type -AssemblyName System.Drawing
    $views = @(
        @{ n = '3/4'; p = @(-46, 30, -46); t = @(0, 10, 0) },
        @{ n = 'lado'; p = @(-70, 14, 0); t = @(0, 10, 0) },
        @{ n = 'cima'; p = @(-2, 80, 0.5); t = @(0, 8, 0) },
        @{ n = 'peito (baixo)'; p = @(-26, 4, -26); t = @(0, 9, -2) }
    )
    $tiles = @()
    foreach ($v in $views) {
        $js = "(function(){ const pv = Preview.selected; scene.background = new THREE.Color(0xb9cfe0); pv.camera.position.set($($v.p -join ',')); pv.controls.target.set($($v.t -join ',')); pv.controls.update(); pv.render(); const r = pv.canvas.getBoundingClientRect(); return [r.left, r.top, r.width, r.height, window.devicePixelRatio, window.innerWidth]; })()"
        $rect = (Invoke-BBTool 'risky_eval' @{ code = $js }).result.content.text | ConvertFrom-Json
        Start-Sleep -Milliseconds 1500
        Invoke-BBTool 'risky_eval' @{ code = '(function(){ Preview.selected.render(); return 1; })()' } | Out-Null
        Start-Sleep -Milliseconds 500
        # The capture returns the previously presented frame: take one to flush, then the real one.
        Invoke-BBTool 'capture_app_screenshot' @{ max_size = 64; format = 'png' } | Out-Null
        Start-Sleep -Milliseconds 400
        $s = Invoke-BBTool 'capture_app_screenshot' @{ format = 'png' }
        $img = $s.result.content | Where-Object type -eq 'image' | Select-Object -First 1
        $bytes = [Convert]::FromBase64String($img.data)
        $ms = New-Object IO.MemoryStream(, $bytes); $full = [Drawing.Bitmap]::FromStream($ms)
        $k = $full.Width / [double]$rect[5]
        $crop = New-Object Drawing.Rectangle ([int]($rect[0] * $k)), ([int]($rect[1] * $k)), ([int]($rect[2] * $k)), ([int]($rect[3] * $k))
        $tile = $full.Clone($crop, $full.PixelFormat); $full.Dispose()
        $tiles += @{ img = $tile; n = $v.n }
    }
    $tw = 640; $th = [int](640 * $tiles[0].img.Height / $tiles[0].img.Width)
    $sheet = New-Object Drawing.Bitmap ($tw * 2), ($th * 2)
    $g = [Drawing.Graphics]::FromImage($sheet); $g.InterpolationMode = 'HighQualityBicubic'
    $font = New-Object Drawing.Font 'Segoe UI', 14
    for ($i = 0; $i -lt 4; $i++) {
        $x = ($i % 2) * $tw; $y = [Math]::Floor($i / 2) * $th
        $g.DrawImage($tiles[$i].img, $x, $y, $tw, $th); $g.DrawString($tiles[$i].n, $font, [Drawing.Brushes]::Black, $x + 8, $y + 6)
        $tiles[$i].img.Dispose()
    }
    $g.Dispose(); $sheet.Save($OutPng, [Drawing.Imaging.ImageFormat]::Png); $sheet.Dispose()
}
