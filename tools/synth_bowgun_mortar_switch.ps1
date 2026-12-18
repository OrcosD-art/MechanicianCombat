$ErrorActionPreference = 'Stop'
$rtPath = 'neoforge-port\src\main\resources\assets\mechaniciancombat\animations\entity\bowgun_rig.animation.json'
$rt = Get-Content -Raw -Encoding UTF8 -LiteralPath $rtPath | ConvertFrom-Json

function K($m) {
    $o = [ordered]@{}
    foreach ($k in $m.Keys) {
        $o[$k] = [ordered]@{ vector = $m[$k] }
    }
    return $o
}
function C($v) { K ([ordered]@{ '0.0' = $v }) }

# Shared kneeling base (exact match to Focus_hold & Mortar_hold)
$legL  = [ordered]@{ rotation = (C @(-66.92267, -31.96388, 5.00579)); position = (C @(1.48, 4.29923, -1.65541)) }
$legR  = [ordered]@{ rotation = (C @(74.04753, 52.76941, -10.79633)); position = (C @(-5.42, -1.40481, -3.55365)) }
$body  = [ordered]@{ rotation = (C @(10, 0, 0)); position = (C @(0, -8, 0)) }
$chest = [ordered]@{ rotation = (C @(0, 0, 0)); position = (C @(0, 0, 0)) }
$hide0 = [ordered]@{ scale = (C @(0, 0, 0)) }

# Focus_to_Mortar (0.35 s = 7 ticks):
# Beat 1 (0.0 -> 0.175): lift cannon & reposition arms while kneeling base stays locked
# Beat 2 (0.125 -> 0.35): flip barrel 0 -> 157.5 deg and slide-lock change2/change3/change5
$f2m = [ordered]@{
    body      = $body
    chest     = $chest
    leg_left  = $legL
    leg_right = $legR
    head      = [ordered]@{ rotation = (K ([ordered]@{ '0.0' = @(-7.32872, 0, 0); '0.2' = @(-10, 0, 0); '0.35' = @(-10, 0, 0) })) }
    arm_left  = [ordered]@{
        rotation = (K ([ordered]@{ '0.0' = @(-97.10015, 58.53038, -7.26486); '0.175' = @(-118.0, 55.5, -24.0); '0.35' = @(-129.6393, 53.14, -33.5375) }))
        position = (K ([ordered]@{ '0.0' = @(0.9763, -0.03758, 0.21315); '0.175' = @(-0.6, -0.02, -1.7); '0.35' = @(-1.57971, -0.00089, -2.87259) }))
    }
    arm_right = [ordered]@{
        rotation = (K ([ordered]@{ '0.0' = @(5, 0, 10); '0.175' = @(-40.0, 1.5, 4.0); '0.35' = @(-64.0549, 2.1616, 0.4514) }))
        position = (K ([ordered]@{ '0.0' = @(0, 0, 0); '0.175' = @(-0.25, -0.28, -0.32); '0.35' = @(-0.42497, -0.4547, -0.54383) }))
    }
    gun       = [ordered]@{
        rotation = (K ([ordered]@{ '0.0' = @(-10, 0, 0); '0.175' = @(-68.0, 0, 0); '0.35' = @(-78.2358, 0, 0) }))
        position = (K ([ordered]@{ '0.0' = @(-3.79014, 10.14738, -9.61417); '0.175' = @(-4.9, 15.2, -13.4); '0.35' = @(-5.46, 17.44777, -15.23201) }))
    }
    barrel    = [ordered]@{
        rotation = (K ([ordered]@{ '0.0' = @(0, 0, 0); '0.125' = @(0, 0, 0); '0.275' = @(145, 0, 0); '0.35' = @(157.5, 0, 0) }))
        position = (C @(0, 0, 0))
    }
    case      = [ordered]@{ rotation = (C @(0, 0, 0)) }
    change1   = [ordered]@{ rotation = (C @(0, 0, 0)) }
    '1-1'     = [ordered]@{ rotation = (C @(0, 0, 0)); position = (C @(0, 0, 0)) }
    change2   = [ordered]@{
        rotation = (K ([ordered]@{ '0.0' = @(0, 0, 0); '0.175' = @(22.5, 0, 0); '0.35' = @(22.5, 0, 0) }))
        position = (K ([ordered]@{ '0.0' = @(0, 2.67878, 6.46716); '0.225' = @(0, 0, 0); '0.35' = @(0, 0, -5) }))
    }
    change3   = [ordered]@{
        rotation = (C @(0, 0, 0))
        position = (C @(-1, 0, 0))
        scale    = (K ([ordered]@{ '0.0' = @(1, 1, 1); '0.175' = @(0, 1, 1); '0.35' = @(0, 1, 1) }))
    }
    change4   = [ordered]@{ position = (C @(0, 0, -8)) }
    change5   = [ordered]@{
        position = (K ([ordered]@{ '0.0' = @(0.02568, -0.03342, -7.99989); '0.35' = @(0, 0, 1) }))
        scale    = (K ([ordered]@{ '0.0' = @(0, 0, 0); '0.175' = @(1, 1, 1); '0.35' = @(1, 1, 1) }))
    }
    fire      = [ordered]@{ scale = (C @(1, 0, 0)) }
    smoke     = [ordered]@{ scale = (C @(1, 0, 1)) }
    shells    = $hide0
    step_1    = $hide0
    step_2    = $hide0
    step_3    = $hide0
    step_4    = $hide0
}

# Mortar_to_Focus (0.35 s = 7 ticks):
# Beat 1 (0.0 -> 0.20): unlock & flip barrel back 157.5 -> 0 deg, slide change2 forward
# Beat 2 (0.10 -> 0.35): lower cannon to horizontal firing line matching Focus_hold
$m2f = [ordered]@{
    body      = $body
    chest     = $chest
    leg_left  = $legL
    leg_right = $legR
    head      = [ordered]@{ rotation = (K ([ordered]@{ '0.0' = @(-10, 0, 0); '0.35' = @(-7.32872, 0, 0) })) }
    arm_left  = [ordered]@{
        rotation = (K ([ordered]@{ '0.0' = @(-129.6393, 53.14, -33.5375); '0.175' = @(-112.0, 56.0, -18.0); '0.35' = @(-97.10015, 58.53038, -7.26486) }))
        position = (K ([ordered]@{ '0.0' = @(-1.57971, -0.00089, -2.87259); '0.175' = @(-0.3, -0.02, -1.3); '0.35' = @(0.9763, -0.03758, 0.21315) }))
    }
    arm_right = [ordered]@{
        rotation = (K ([ordered]@{ '0.0' = @(-64.0549, 2.1616, 0.4514); '0.175' = @(-28.0, 1.0, 5.5); '0.35' = @(5, 0, 10) }))
        position = (K ([ordered]@{ '0.0' = @(-0.42497, -0.4547, -0.54383); '0.175' = @(-0.2, -0.22, -0.26); '0.35' = @(0, 0, 0) }))
    }
    gun       = [ordered]@{
        rotation = (K ([ordered]@{ '0.0' = @(-78.2358, 0, 0); '0.15' = @(-55.0, 0, 0); '0.35' = @(-10, 0, 0) }))
        position = (K ([ordered]@{ '0.0' = @(-5.46, 17.44777, -15.23201); '0.175' = @(-4.6, 13.8, -12.2); '0.35' = @(-3.79014, 10.14738, -9.61417) }))
    }
    barrel    = [ordered]@{
        rotation = (K ([ordered]@{ '0.0' = @(157.5, 0, 0); '0.175' = @(12, 0, 0); '0.25' = @(0, 0, 0); '0.35' = @(0, 0, 0) }))
        position = (C @(0, 0, 0))
    }
    case      = [ordered]@{ rotation = (C @(0, 0, 0)) }
    change1   = [ordered]@{ rotation = (C @(0, 0, 0)) }
    '1-1'     = [ordered]@{ rotation = (C @(0, 0, 0)); position = (C @(0, 0, 0)) }
    change2   = [ordered]@{
        rotation = (K ([ordered]@{ '0.0' = @(22.5, 0, 0); '0.25' = @(0, 0, 0); '0.35' = @(0, 0, 0) }))
        position = (K ([ordered]@{ '0.0' = @(0, 0, -5); '0.15' = @(0, 0, 0); '0.3' = @(0, 2.67878, 6.46716); '0.35' = @(0, 2.67878, 6.46716) }))
    }
    change3   = [ordered]@{
        rotation = (C @(0, 0, 0))
        position = (C @(-1, 0, 0))
        scale    = (K ([ordered]@{ '0.0' = @(0, 1, 1); '0.2' = @(1, 1, 1); '0.35' = @(1, 1, 1) }))
    }
    change4   = [ordered]@{ position = (C @(0, 0, -8)) }
    change5   = [ordered]@{
        position = (K ([ordered]@{ '0.0' = @(0, 0, 1); '0.35' = @(0.02568, -0.03342, -7.99989) }))
        scale    = (K ([ordered]@{ '0.0' = @(1, 1, 1); '0.2' = @(0, 0, 0); '0.35' = @(0, 0, 0) }))
    }
    fire      = [ordered]@{ scale = (C @(1, 0, 0)) }
    smoke     = [ordered]@{ scale = (C @(1, 0, 1)) }
    shells    = $hide0
    step_1    = $hide0
    step_2    = $hide0
    step_3    = $hide0
    step_4    = $hide0
}

$rt.animations | Add-Member -MemberType NoteProperty -Name 'Focus_to_Mortar' -Value ([ordered]@{ loop = 'hold_on_last_frame'; animation_length = 0.35; bones = $f2m }) -Force
$rt.animations | Add-Member -MemberType NoteProperty -Name 'Mortar_to_Focus' -Value ([ordered]@{ loop = 'hold_on_last_frame'; animation_length = 0.35; bones = $m2f }) -Force
[IO.File]::WriteAllText((Resolve-Path $rtPath), ($rt | ConvertTo-Json -Depth 16 -Compress), [Text.UTF8Encoding]::new($false))

$ck = Get-Content -Raw -Encoding UTF8 -LiteralPath $rtPath | ConvertFrom-Json
foreach ($n in @('Focus_to_Mortar', 'Mortar_to_Focus')) {
    $a = $ck.animations.$n
    Write-Output "OK $n len=$($a.animation_length) loop=$($a.loop) bones=$($a.bones.PSObject.Properties.Name.Count)"
}
