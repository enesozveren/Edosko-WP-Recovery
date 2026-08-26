# Edosko WP legacy launcher PNG uretici (Android 7.x icin)

$ErrorActionPreference = "Stop"
$ResRoot = Join-Path (Split-Path -Parent $MyInvocation.MyCommand.Path) "app\src\main\res"

Add-Type -AssemblyName System.Drawing

function Draw-Icon {
    param([int]$Size)
    $bmp = New-Object System.Drawing.Bitmap $Size, $Size
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.Clear([System.Drawing.Color]::FromArgb(255, 7, 94, 84))

    $scale = $Size / 108.0
    $g.ScaleTransform($scale, $scale)

    $bubble = New-Object System.Drawing.Drawing2D.GraphicsPath
    $bubble.AddBezier(54,26, 39,26, 27,38, 27,53)
    $bubble.AddBezier(27,53, 27,57.8, 28.3,62.2, 30.5,66)
    $bubble.AddLine(30.5,66, 25,78)
    $bubble.AddLine(25,78, 37.5,73.2)
    $bubble.AddBezier(37.5,73.2, 42,75.2, 47.5,76.5, 53,76.5)
    $bubble.AddBezier(53,76.5, 68,76.5, 80,64.5, 80,49.5)
    $bubble.AddBezier(80,49.5, 80,35.5, 68,26, 54,26)
    $bubble.CloseFigure()

    $g.FillPath([System.Drawing.SolidBrush]::new([System.Drawing.Color]::FromArgb(255, 37, 211, 102)), $bubble)
    $g.DrawPath([System.Drawing.Pen]::new([System.Drawing.Color]::White, 2.2), $bubble)

    $cloud = New-Object System.Drawing.Drawing2D.GraphicsPath
    $cloud.AddEllipse(36.5, 50.8, 35, 15)
    $g.FillPath([System.Drawing.Brushes]::White, $cloud)
    $g.FillEllipse([System.Drawing.Brushes]::White, 43, 45, 22, 18)

    $g.Dispose()
    return $bmp
}

$densities = @{
    "mipmap-mdpi"    = 48
    "mipmap-hdpi"    = 72
    "mipmap-xhdpi"   = 96
    "mipmap-xxhdpi"  = 144
    "mipmap-xxxhdpi" = 192
}

foreach ($folder in $densities.Keys) {
    $px = $densities[$folder]
    $dir = Join-Path $ResRoot $folder
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
    $bmp = Draw-Icon $px
    $out = Join-Path $dir "ic_launcher.png"
    $round = Join-Path $dir "ic_launcher_round.png"
    $bmp.Save($out, [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Save($round, [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()
    Write-Host "OK $folder ($px px)"
}

$nodpi = Join-Path $ResRoot "drawable-nodpi\ic_launcher_photo.png"
if (Test-Path $nodpi) { Remove-Item $nodpi -Force; Write-Host "Silindi: ic_launcher_photo.png" }

Write-Host "Launcher PNG guncellendi."
