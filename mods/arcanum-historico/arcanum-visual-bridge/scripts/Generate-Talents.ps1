$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$resourceRoot = Join-Path $projectRoot 'src/main/resources'
$ns = 'arcanum_visual_bridge'
$skillsPath = Join-Path $resourceRoot "data/$ns/skills"
$treesPath = Join-Path $resourceRoot "data/$ns/skill_trees"
$nodes = [ordered]@{}
$trees = [ordered]@{}
$translations = @{pt_br=@{};en_us=@{}}
$magicRequirement = @{type='skilltree:numeric_value';required_value=1;logic='AT_LEAST';value_provider=@{type='skilltree:attribute_value';attribute="${ns}:mana_access"}}
# Capture the original persisted bonuses before changing layouts or generating additions.
$legacyNames = [Collections.Generic.List[string]]::new()
$legacyNames.Add('core_root'); $legacyNames.Add('schools_root')
foreach($branch in @('mana','regeneration','efficiency','vitality','strength','agility','wind_power','wind_duration')) {
    foreach($rank in 1..5) {$legacyNames.Add("core_${branch}_$rank")}
}
$elements = @(
    @('fire','Fogo','Fire','item/fire_charge','E57357'),@('ice','Gelo','Ice','block/blue_ice','83CFF3'),
    @('nature','Natureza','Nature','item/wheat_seeds','88BD70'),@('wind','Vento','Wind','item/feather','D7E6EF'),
    @('water','Água','Water','item/water_bucket','64ACDD'),@('holy','Sagrado','Holy','item/golden_apple','E4CF77'),
    @('void','Vazio','Void','item/ender_pearl','B994DD'),@('lightning','Eletricidade','Lightning','item/trident','E5DC6D'),
    @('earth','Terra','Earth','item/clay_ball','BD9671'),@('gravity','Gravidade','Gravity','item/black_dye','9F9BAD'),
    @('summoning','Invocação','Summoning','item/egg','A5D19C'),@('necromancy','Necromancia','Necromancy','item/bone','C4C2B1'),
    @('arcane','Arcano','Arcane','item/enchanted_book','B7A1EA')
)
foreach($element in $elements) {foreach($rank in 1..3) {$legacyNames.Add("school_$($element[0])_$rank")}}
$previous = @{}
foreach($name in $legacyNames) {
    $path=Join-Path $skillsPath "$name.json"
    if(Test-Path -LiteralPath $path) {$previous[$name]=(Get-Content -LiteralPath $path -Raw | ConvertFrom-Json -AsHashtable).bonuses}
}
# Temporal is new: it has no legacy node to migrate. Its attribute is consumed by the
# temporal spell service; discovery tier 1 may contain no glyph in the current catalog.
$elements += ,@('time','Temporal','Temporal','item/clock_00','DABCF1')
function Save-Json($path,$value) {
    [IO.File]::WriteAllText($path,($value | ConvertTo-Json -Depth 40)+[Environment]::NewLine,[Text.UTF8Encoding]::new($false))
}
function Add-Translation($key,$pt,$en) {$translations.pt_br[$key]=$pt;$translations.en_us[$key]=$en}
function Attribute-Bonus($name,$attribute,$amount,$operation=0) {
    return @{type='skilltree:attribute';attribute=$attribute;id="${ns}:$name";amount=$amount;operation=$operation}
}
function New-Node($name,$parent,$x,$y,$bonuses,$icon,$pt,$en,$magic,$root=$false,$notable=$false,$color='B7A1EA',$ptDescription='',$enDescription='',$extraTags=@()) {
    if($nodes.Contains($name)) {throw "Duplicate skill $name"}
    $id="${ns}:$name"; $size=if($root){24}elseif($notable){20}else{16}; $frame=if($root){'class'}elseif($notable){'notable'}else{'lesser'}
    $requirements=@(); $connections=@(); $tags=@($extraTags)
    if($magic){$requirements=@($magicRequirement);$tags+=@('arcanum_mana_required')}
    if($parent){$connections=@("${ns}:$parent")}
    $node=[ordered]@{id=$id;bonuses=@($bonuses);requirements=$requirements;directConnections=$connections;longConnections=@();oneWayConnections=@();tags=$tags;
        backgroundTexture="skilltree:textures/icons/background/$frame.png";iconTexture="minecraft:textures/$icon.png";
        borderTexture='skilltree:textures/tooltip/lesser.png';positionX=$x;positionY=$y;buttonSize=$size;titleColor=$color;isStartingPoint=$root;isAlwaysStartingPoint=$false}
    if($magic) {
        $ptDescription=($ptDescription+' Exige nascer com mana.').Trim()
        $enDescription=($enDescription+' Requires an innate mana reserve.').Trim()
    }
    if($ptDescription) {$node.description=@(@{translate="$id.description"});Add-Translation "$id.description" $ptDescription $enDescription}
    $nodes[$name]=$node; Add-Translation "skill.$ns.$name.name" $pt $en
    return $id
}
function New-Tree($name,$pt,$en) {
    $trees[$name]=[ordered]@{id="${ns}:$name";skillIds=[Collections.Generic.List[string]]::new();skillLimitations=@{}}
    Add-Translation "${ns}:$name" $pt $en
}
function Add-ToTree($tree,$node) {$trees[$tree].skillIds.Add($node)}
function Position([int]$rank,[double]$angle) {
    $radius=56+42*($rank-1);$radians=$angle*[Math]::PI/180
    return @([Math]::Round([Math]::Cos($radians)*$radius,2),[Math]::Round([Math]::Sin($radians)*$radius,2))
}
function Attribute-Branch($tree,$prefix,$root,$count,$angle,$attribute,$amount,$operation,$icon,$pt,$en,$magic,$color) {
    $parent=$root
    foreach($rank in 1..$count) {
        $name="${prefix}_$rank";$pos=Position $rank $angle
        Add-ToTree $tree (New-Node $name $parent $pos[0] $pos[1] (Attribute-Bonus $name $attribute $amount $operation) $icon "$pt $rank" "$en $rank" $magic $false ($rank -eq $count) $color)
        $parent=$name
    }
}
# Life and defence retain the original core tree identity and health root.
New-Tree 'arcanum_core' 'Arcanum — Vida e defesa' 'Arcanum — Life and Defence'
Add-ToTree 'arcanum_core' (New-Node 'core_root' '' 0 0 (Attribute-Bonus 'core_root' 'minecraft:generic.max_health' .5) 'item/apple' 'Vitalidade de Arcanum' 'Arcanum Vitality' $false $true $false 'DB8F94')
Attribute-Branch 'arcanum_core' 'core_vitality' 'core_root' 5 -170 'minecraft:generic.max_health' 1 0 'item/apple' 'Vitalidade' 'Vitality' $false 'DB8F94'
Attribute-Branch 'arcanum_core' 'defence_health_percent' 'core_root' 5 -130 'minecraft:generic.max_health' .01 1 'item/golden_apple' 'Reserva vital' 'Vital Reserve' $false 'DB8F94'
Attribute-Branch 'arcanum_core' 'defence_armor' 'core_root' 5 -90 'minecraft:generic.armor' .25 0 'item/iron_chestplate' 'Pele resistente' 'Resilient Skin' $false 'DB8F94'
Attribute-Branch 'arcanum_core' 'defence_toughness' 'core_root' 5 -50 'minecraft:generic.armor_toughness' .10 0 'item/turtle_helmet' 'Resistência natural' 'Natural Toughness' $false 'DB8F94'
$parent='core_root'
foreach($rank in 1..5) {
    $name="defence_regeneration_$rank";$pos=Position $rank -10
    $bonus=@{type='skilltree:healing';chance=1;amount=.05;percentage_healing=$false;event_listener=@{type='skilltree:ticking';cooldown=40}}
    Add-ToTree 'arcanum_core' (New-Node $name $parent $pos[0] $pos[1] $bonus 'item/golden_carrot' "Recuperação natural $rank" "Natural Recovery $rank" $false $false ($rank -eq 5) 'DB8F94' 'Restaura 0,05 de vida a cada 2 segundos enquanto estiver ferido; usa a exaustão alimentar nativa.' 'Restores 0.05 health every 2 seconds while injured; uses native food exhaustion.')
    $parent=$name
}
New-Tree 'arcanum_agility' 'Arcanum — Agilidade' 'Arcanum — Agility'
Add-ToTree 'arcanum_agility' (New-Node 'agility_root' '' 0 0 (Attribute-Bonus 'agility_root' 'minecraft:generic.movement_speed' .005 1) 'item/feather' 'Movimento livre' 'Free Movement' $false $true $false 'C9C77E')
Attribute-Branch 'arcanum_agility' 'core_agility' 'agility_root' 5 -150 'minecraft:generic.movement_speed' .02 1 'item/leather_boots' 'Agilidade' 'Agility' $false 'C9C77E'
foreach($branch in @('jump','landing')) {
    $parent='agility_root';$angle=if($branch -eq 'jump'){-90}else{-30}
    foreach($rank in 1..5) {
        $name="agility_${branch}_$rank";$pos=Position $rank $angle
        if($branch -eq 'jump') {$bonus=@{type='skilltree:jump_height';multiplier=.01};$icon='item/rabbit_foot';$pt='Salto leve';$en='Light Jump'}
        else {$bonus=@{type='skilltree:damage_taken';amount=-.02;operation=1;damage_condition=@{type='skilltree:fall'}};$icon='item/leather_boots';$pt='Pouso suave';$en='Soft Landing'}
        Add-ToTree 'arcanum_agility' (New-Node $name $parent $pos[0] $pos[1] $bonus $icon "$pt $rank" "$en $rank" $false $false ($rank -eq 5) 'C9C77E');$parent=$name
    }
}
New-Tree 'arcanum_weapons' 'Arcanum — Armas' 'Arcanum — Weapons'
Add-ToTree 'arcanum_weapons' (New-Node 'weapons_root' '' 0 0 (Attribute-Bonus 'weapons_root' 'minecraft:generic.attack_damage' .25) 'item/iron_sword' 'Disciplina de armas' 'Weapon Discipline' $false $true $false 'DCA979')
Attribute-Branch 'arcanum_weapons' 'core_strength' 'weapons_root' 5 -90 'minecraft:generic.attack_damage' .5 0 'item/iron_sword' 'Força física' 'Physical Strength' $false 'DCA979'
foreach($weapon in @(@('sword',-170,'item/diamond_sword','Espadas','Swords'),@('axe',-130,'item/iron_axe','Machados','Axes'),@('trident',-50,'item/trident','Tridentes','Tridents'),@('bow',-10,'item/bow','Arcos','Bows'))) {
    $parent='weapons_root'
    foreach($rank in 1..5) {
        $name="weapon_$($weapon[0])_$rank";$pos=Position $rank $weapon[1];$damageType=if($weapon[0] -eq 'bow'){'projectile'}else{'melee'}
        $bonus=@{type='skilltree:damage';amount=.02;operation=1;damage_condition=@{type="skilltree:$damageType"};player_condition=@{type='skilltree:has_item_in_hand';item_condition=@{type='skilltree:equipment_type';equipment_type=$weapon[0]}}}
        Add-ToTree 'arcanum_weapons' (New-Node $name $parent $pos[0] $pos[1] $bonus $weapon[2] "$($weapon[3]) $rank" "$($weapon[4]) $rank" $false $false ($rank -eq 5) 'DCA979' 'Bônus de dano enquanto segura esse tipo de arma em uma das mãos, conforme a condição nativa do PST.' 'Damage bonus while holding this weapon type in either hand, using the native PST condition.');$parent=$name
    }
}
# The old schools root and mana bonuses keep their exact saved IDs and operations.
New-Tree 'arcanum_schools' 'Arcanum — Mana e conjuração' 'Arcanum — Mana and Casting'
Add-ToTree 'arcanum_schools' (New-Node 'schools_root' '' 0 0 (Attribute-Bonus 'schools_root' 'ars_nouveau:ars_nouveau.perk.max_mana' 10) 'item/enchanted_book' 'Estudos de mana' 'Mana Studies' $true $true $false '9CABEB')
Attribute-Branch 'arcanum_schools' 'core_mana' 'schools_root' 5 -150 'ars_nouveau:ars_nouveau.perk.max_mana' 15 0 'item/amethyst_shard' 'Reserva de mana' 'Mana Reserve' $true '9CABEB'
Attribute-Branch 'arcanum_schools' 'core_regeneration' 'schools_root' 5 -90 'ars_nouveau:ars_nouveau.perk.mana_regen' .3 0 'item/experience_bottle' 'Fluxo de mana' 'Mana Flow' $true '9CABEB'
Attribute-Branch 'arcanum_schools' 'core_efficiency' 'schools_root' 5 -30 "${ns}:mana_efficiency" .02 0 'item/paper' 'Eficiência mágica' 'Mana Efficiency' $true '9CABEB'
New-Tree 'arcanum_wind_control' 'Arcanum — Controle do vento' 'Arcanum — Wind Control'
Add-ToTree 'arcanum_wind_control' (New-Node 'wind_control_root' '' 0 0 (Attribute-Bonus 'wind_control_root' "${ns}:wind_power" .01) 'item/feather' 'Controle do vento' 'Wind Control' $true $true $false 'BDE0E4')
foreach($branch in @(@('power',-130,'item/feather','Domínio do vento','Wind Control'),@('duration',-50,'item/clock','Persistência do vento','Lasting Wind'))) {
    $parent='wind_control_root'
    foreach($rank in 1..10) {
        $name=if($rank -le 5){"core_wind_$($branch[0])_$rank"}else{"wind_$($branch[0])_$rank"};$amount=if($rank -le 5){.05}else{.01};$pos=Position $rank $branch[1]
        Add-ToTree 'arcanum_wind_control' (New-Node $name $parent $pos[0] $pos[1] (Attribute-Bonus $name "${ns}:wind_$($branch[0])" $amount) $branch[2] "$($branch[3]) $rank" "$($branch[4]) $rank" $true $false ($rank -in @(5,10)) 'BDE0E4');$parent=$name
    }
}
foreach($element in $elements) {
    $school=$element[0];$tree="arcanum_element_$school";$root="school_${school}_root"
    New-Tree $tree "Arcanum — $($element[1])" "Arcanum — $($element[2])"
    Add-Translation "arcanum.school.$school" $element[1] $element[2]
    Add-Translation "attribute.$ns.${school}_efficiency" "Eficiência: $($element[1])" "$($element[2]) Efficiency"
    Add-ToTree $tree (New-Node $root '' 0 0 (Attribute-Bonus $root "${ns}:${school}_efficiency" .005) $element[3] "Estudos de $($element[1])" "$($element[2]) Studies" $true $true $false $element[4])
    $parent=$root
    foreach($rank in 1..10) {
        $name="school_${school}_$rank";$amount=if($school -ne 'time' -and $rank -le 3){@(0.02,0.03,0.05)[$rank-1]}else{.005};$x=if($rank%2 -eq 0){22}else{-22};$y=-56-42*($rank-1)
        Add-ToTree $tree (New-Node $name $parent $x $y (Attribute-Bonus $name "${ns}:${school}_efficiency" $amount) $element[3] "Eficiência de $($element[1]) $rank" "$($element[2]) Efficiency $rank" $true $false ($rank -in @(3,6,9,10)) $element[4]);$parent=$name
        if($rank -in @(3,6,9)) {
            $tier=[int]($rank/3);$discovery="school_${school}_discovery_$tier"
            $ptDiscovery='Nó de descoberta de glifos, após os estudos percentuais desta escola.'
            $enDiscovery='Glyph discovery node, following the percentage studies of this school.'
            if($school -eq 'time' -and $tier -ne 2) {
                $ptDiscovery='Melhora a eficiência temporal. O catálogo atual não contém um novo glifo temporal deste nível.'
                $enDiscovery='Improves temporal efficiency. The current catalog has no new temporal glyph of this tier.'
            }
            Add-ToTree $tree (New-Node $discovery $name 94 $y (Attribute-Bonus $discovery "${ns}:${school}_efficiency" .01) 'item/enchanted_book' "Descoberta de $($element[1]) $tier" "$($element[2]) Discovery $tier" $true $false $true $element[4] $ptDiscovery $enDiscovery @("arcanum_glyph_discovery_$tier"))
        }
    }
}
# Validate native schema, backwards compatibility and complete per-tree graphs before writing.
if($trees.Count -ne 19 -or $nodes.Count -ne 301){throw "Unexpected counts: trees=$($trees.Count), nodes=$($nodes.Count)"}
if($legacyNames.Count -ne 81){throw 'Incorrect legacy compatibility list'}
foreach($name in $legacyNames) {
    if(-not $nodes.Contains($name)){throw "Lost legacy skill $name"}
    if($previous.ContainsKey($name)) {
        foreach($field in @('type','attribute','id','amount','operation')) {
            if($nodes[$name].bonuses[0][$field] -ne $previous[$name][0][$field]){throw "Changed persisted bonus $name.$field"}
        }
    }
}
$assigned=[Collections.Generic.HashSet[string]]::new()
foreach($treeName in $trees.Keys) {
    $tree=$trees[$treeName];$members=[Collections.Generic.HashSet[string]]::new([string[]]$tree.skillIds)
    $roots=@($tree.skillIds | Where-Object {$nodes[$_.Split(':')[1]].isStartingPoint})
    if($roots.Count -ne 1){throw "Tree $treeName needs exactly one root"}
    foreach($id in $tree.skillIds) {
        if(-not $assigned.Add($id)){throw "Duplicate tree membership $id"}
        $node=$nodes[$id.Split(':')[1]]
        foreach($field in @('bonuses','requirements','directConnections','longConnections','oneWayConnections','tags')) {
            if($node[$field] -isnot [Collections.IList]){throw "$id.$field must be an array"}
        }
        if($node.bonuses.Count -eq 0 -or $node.buttonSize -notin @(16,20,24)){throw "Invalid native node $id"}
        foreach($coord in @($node.positionX,$node.positionY)) {
            if([double]::IsNaN($coord) -or [double]::IsInfinity($coord) -or [Math]::Abs($coord) -gt 640){throw "Out of bounds $id"}
        }
        if($node.tags -contains 'arcanum_mana_required') {
            if($node.requirements.Count -ne 1 -or $node.requirements[0].value_provider.attribute -ne "${ns}:mana_access"){throw "Missing innate mana requirement $id"}
        }
        if(-not $node.isStartingPoint -and $node.directConnections.Count -ne 1){throw "Missing prerequisite $id"}
        $visited=[Collections.Generic.HashSet[string]]::new();$current=$id
        while($current -ne $roots[0]) {
            if(-not $visited.Add($current)){throw "Cycle in $treeName at $current"}
            $currentNode=$nodes[$current.Split(':')[1]]
            if($currentNode.directConnections.Count -ne 1){throw "Disconnected $current"}
            $current=$currentNode.directConnections[0]
            if(-not $members.Contains($current)){throw "Prerequisite crosses trees: $id -> $current"}
        }
    }
    for($i=0;$i -lt $tree.skillIds.Count;$i++) {
        for($j=$i+1;$j -lt $tree.skillIds.Count;$j++) {
            $a=$nodes[$tree.skillIds[$i].Split(':')[1]];$b=$nodes[$tree.skillIds[$j].Split(':')[1]]
            $distance=[Math]::Sqrt([Math]::Pow($a.positionX-$b.positionX,2)+[Math]::Pow($a.positionY-$b.positionY,2))
            if($distance -lt (($a.buttonSize+$b.buttonSize)/2+6)){throw "Overlapping nodes $($a.id) and $($b.id)"}
        }
    }
}
if($assigned.Count -ne $nodes.Count){throw 'Unassigned skills'}
New-Item -ItemType Directory -Path $skillsPath,$treesPath -Force | Out-Null
foreach($name in $nodes.Keys){Save-Json (Join-Path $skillsPath "$name.json") $nodes[$name]}
foreach($name in $trees.Keys) {
    $tree=$trees[$name];Save-Json (Join-Path $treesPath "$name.json") @{id=$tree.id;skillIds=@($tree.skillIds);skillLimitations=$tree.skillLimitations}
}
# Re-read languages at the final merge, retaining all unrelated strings from other work.
foreach($locale in @('pt_br','en_us')) {
    $path=Join-Path $resourceRoot "assets/$ns/lang/$locale.json"
    $language=Get-Content -LiteralPath $path -Raw | ConvertFrom-Json -AsHashtable
    foreach($key in $translations[$locale].Keys){$language[$key]=$translations[$locale][$key]}
    Save-Json $path $language
}
foreach($name in $nodes.Keys) {
    $node=Get-Content -LiteralPath (Join-Path $skillsPath "$name.json") -Raw | ConvertFrom-Json -AsHashtable
    foreach($field in @('bonuses','requirements','directConnections','longConnections','oneWayConnections','tags')) {
        if($node[$field] -isnot [Collections.IList]){throw "JSON roundtrip collapsed $name.$field"}
    }
}
Write-Output "Native PST: $($trees.Count) individual trees, $($nodes.Count) real nodes, 81 legacy IDs and bonuses preserved, 42 discovery nodes. Graphs, arrays, bounds, overlaps and innate mana requirements validated."

