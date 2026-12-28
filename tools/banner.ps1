# Makes the launcher banner and the square icon from the owner's own picture, Kinopolka.png.
# The launcher keeps a picture by its number: when the picture changes, give the file a new name, or the old one stays on the screen.
Add-Type -AssemblyName System.Drawing
$res = (Resolve-Path (Join-Path $PSScriptRoot '..\app\src\main\res\drawable-nodpi')).Path
$src = [Drawing.Image]::FromFile((Join-Path $PSScriptRoot 'Kinopolka.png'))
function Save-Part($name,$w,$h,$x,$y,$sw,$sh) {
    $b = New-Object Drawing.Bitmap $w,$h
    $g = [Drawing.Graphics]::FromImage($b); $g.InterpolationMode='HighQualityBicubic'; $g.PixelOffsetMode='HighQuality'
    $a = New-Object Drawing.Imaging.ImageAttributes; $a.SetWrapMode('TileFlipXY')
    $g.DrawImage($src,(New-Object Drawing.Rectangle 0,0,$w,$h),$x,$y,$sw,$sh,[Drawing.GraphicsUnit]::Pixel,$a)
    $b.Save("$res\$name",[Drawing.Imaging.ImageFormat]::Png)
}
Save-Part 'tile_reel.png' 640 360 0 0 $src.Width $src.Height
# The reel alone.
Save-Part 'tile_square.png' 432 432 558 0 546 546
