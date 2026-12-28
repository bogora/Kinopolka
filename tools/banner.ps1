# Draws the launcher banner (with the app name from strings.xml) and the square icon: a cinema reel on a light background.
Add-Type -AssemblyName System.Drawing
$res = (Resolve-Path (Join-Path $PSScriptRoot '..\app\src\main\res')).Path
$xml = New-Object Xml.XmlDocument; $xml.Load("$res\values\strings.xml")
$name = ($xml.resources.string | Where-Object { $_.name -eq 'app_name' }).InnerText
function Brush($r,$g,$b) { New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb($r,$g,$b)) }
$dark = Brush 43 33 88; $accent = Brush 124 92 255; $white = Brush 255 255 255; $pale = Brush 226 219 255

function New-Canvas($w,$h) {
    $script:b = New-Object Drawing.Bitmap $w,$h
    $script:g = [Drawing.Graphics]::FromImage($b); $g.SmoothingMode='AntiAlias'; $g.TextRenderingHint='AntiAlias'; $g.PixelOffsetMode='HighQuality'
    $r = New-Object Drawing.Rectangle 0,0,$w,$h
    $g.FillRectangle((New-Object Drawing.Drawing2D.LinearGradientBrush $r,([Drawing.Color]::FromArgb(255,250,240)),([Drawing.Color]::FromArgb(201,188,255)),35), $r)
}
function Add-Disc($brush,$x,$y,$r) { $g.FillEllipse($brush,[single]($x-$r),[single]($y-$r),[single](2*$r),[single](2*$r)) }
# The reel: film wound under a metal disc with five round windows.
function Add-Reel($x,$y,$r) {
    Add-Disc $dark $x $y $r; Add-Disc $accent $x $y ($r*0.93)
    for ($i=0; $i -lt 5; $i++) { $a=-[Math]::PI/2+$i*2*[Math]::PI/5; Add-Disc $dark ($x+$r*0.56*[Math]::Cos($a)) ($y+$r*0.56*[Math]::Sin($a)) ($r*0.25) }
    Add-Disc $white $x $y ($r*0.17); Add-Disc $dark $x $y ($r*0.07)
}
function Add-Strip($top,$height,$w,$hole) {
    $g.FillRectangle($dark,0,$top,$w,$height)
    for ($x=$hole*0.5; $x -lt $w; $x+=$hole*1.9) { foreach ($y in ($top+$hole*0.35),($top+$height-$hole*1.05)) { $g.FillRectangle($pale,[single]$x,[single]$y,[single]$hole,[single]($hole*0.7)) } }
}

New-Canvas 640 360
Add-Reel 320 98 88
Add-Strip 186 160 640 20
$size=120; do { $f = New-Object Drawing.Font 'Segoe UI',([single]$size),([Drawing.FontStyle]::Bold),([Drawing.GraphicsUnit]::Pixel); $w=$g.MeasureString($name,$f).Width; $size-=2 } while ($w -gt 600 -or $size -gt 100)
$s = New-Object Drawing.StringFormat; $s.Alignment='Center'; $s.LineAlignment='Center'
$g.DrawString($name,$f,$white,(New-Object Drawing.RectangleF 0,186,640,156),$s)
$b.Save("$res\drawable-nodpi\banner.png",[Drawing.Imaging.ImageFormat]::Png)

New-Canvas 432 432
Add-Reel 216 190 112
Add-Strip 300 44 432 14
$b.Save("$res\drawable-nodpi\icon.png",[Drawing.Imaging.ImageFormat]::Png)
