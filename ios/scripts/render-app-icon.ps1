# Renders the iOS app icon from the Android launcher icon's vector (app/src/main/res/drawable/ic_launcher_foreground.xml
# on the @color/ic_launcher_background color), so both apps show the same guitar. Run from the repo root on Windows:
#   powershell -ExecutionPolicy Bypass -File ios/scripts/render-app-icon.ps1
# It writes the light, dark and tinted 1024 px PNGs into the AppIcon set of the asset catalog, and the Apple TV app's icon
# (the guitar on a layer in front of the color, which tvOS moves apart) and top shelf images into its own.

$ErrorActionPreference = 'Stop'
$root = Resolve-Path (Join-Path $PSScriptRoot '..\..')
[xml]$vector = Get-Content (Join-Path $root 'app\src\main\res\drawable\ic_launcher_foreground.xml')
[xml]$colors = Get-Content (Join-Path $root 'app\src\main\res\values\ic_launcher_background.xml')
$android = 'http://schemas.android.com/apk/res/android'
$group = $vector.vector.group
$pathData = $group.path.GetAttribute('pathData', $android)
$translateX = [double]$group.GetAttribute('translateX', $android)
$translateY = [double]$group.GetAttribute('translateY', $android)
$background = $colors.resources.color.'#text'
$out = Join-Path $root 'ios\TabsLite\Resources\Assets.xcassets\AppIcon.appiconset'

Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @'
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.Globalization;
using System.Text.RegularExpressions;

public static class IconRenderer {
    // Parses the SVG path commands the vector uses (M L C Z, absolute and relative) into a GraphicsPath
    public static GraphicsPath Parse(string data, float dx, float dy) {
        var path = new GraphicsPath(FillMode.Winding);
        var tokens = new List<string>();
        foreach (Match m in Regex.Matches(data, @"[MmLlCcZzHhVv]|-?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")) tokens.Add(m.Value);
        int i = 0;
        char cmd = 'M';
        PointF current = new PointF(0, 0), start = current;
        Func<float> num = () => float.Parse(tokens[i++], CultureInfo.InvariantCulture);
        while (i < tokens.Count) {
            if (char.IsLetter(tokens[i][0])) cmd = tokens[i++][0];
            bool rel = char.IsLower(cmd);
            switch (char.ToUpper(cmd)) {
                case 'M': {
                    float x = num(), y = num();
                    current = rel ? new PointF(current.X + x, current.Y + y) : new PointF(x, y);
                    path.StartFigure();
                    start = current;
                    cmd = rel ? 'l' : 'L'; // further pairs are lines
                    break;
                }
                case 'L': {
                    float x = num(), y = num();
                    var next = rel ? new PointF(current.X + x, current.Y + y) : new PointF(x, y);
                    path.AddLine(current, next);
                    current = next;
                    break;
                }
                case 'H': { float x = num(); var next = new PointF(rel ? current.X + x : x, current.Y); path.AddLine(current, next); current = next; break; }
                case 'V': { float y = num(); var next = new PointF(current.X, rel ? current.Y + y : y); path.AddLine(current, next); current = next; break; }
                case 'C': {
                    float x1 = num(), y1 = num(), x2 = num(), y2 = num(), x = num(), y = num();
                    PointF o = rel ? current : new PointF(0, 0);
                    var c1 = new PointF(o.X + x1, o.Y + y1);
                    var c2 = new PointF(o.X + x2, o.Y + y2);
                    var end = new PointF(o.X + x, o.Y + y);
                    path.AddBezier(current, c1, c2, end);
                    current = end;
                    break;
                }
                case 'Z':
                    path.CloseFigure();
                    current = start;
                    break;
                default: throw new Exception("Unsupported path command " + cmd);
            }
        }
        var move = new Matrix();
        move.Translate(dx, dy);
        path.Transform(move);
        return path;
    }

    // Draws the guitar centered, its longest side `fill` of the icon
    public static void Render(string data, float dx, float dy, Color background, Color foreground, double fill, string file) {
        Render(data, dx, dy, background, foreground, fill, 1024, 1024, file);
    }

    // As above, `fill` being the part of the image's height
    public static void Render(string data, float dx, float dy, Color background, Color foreground, double fill, int width, int height, string file) {
        using (var path = Parse(data, dx, dy))
        using (var bitmap = new Bitmap(width, height, PixelFormat.Format32bppArgb))
        using (var g = Graphics.FromImage(bitmap)) {
            g.SmoothingMode = SmoothingMode.HighQuality;
            g.PixelOffsetMode = PixelOffsetMode.HighQuality;
            g.Clear(background);
            RectangleF bounds = path.GetBounds();
            float scale = (float)(height * fill / Math.Max(bounds.Width, bounds.Height));
            var fit = new Matrix();
            fit.Translate(width / 2f, height / 2f);
            fit.Scale(scale, scale);
            fit.Translate(-(bounds.Left + bounds.Width / 2), -(bounds.Top + bounds.Height / 2));
            path.Transform(fit);
            using (var brush = new SolidBrush(foreground)) g.FillPath(brush, path);
            bitmap.Save(file, ImageFormat.Png);
        }
    }
}
'@

$yellow = [System.Drawing.ColorTranslator]::FromHtml($background)
$fill = 0.72
# light: the Android launcher icon
[IconRenderer]::Render($pathData, $translateX, $translateY, $yellow, [System.Drawing.Color]::Black, $fill, (Join-Path $out 'AppIcon.png'))
# dark: the guitar in the launcher's yellow, on the dark background iOS draws behind it
[IconRenderer]::Render($pathData, $translateX, $translateY, [System.Drawing.Color]::Transparent, $yellow, $fill, (Join-Path $out 'AppIcon-Dark.png'))
# tinted: a white guitar, which iOS tints
[IconRenderer]::Render($pathData, $translateX, $translateY, [System.Drawing.Color]::Black, [System.Drawing.Color]::White, $fill, (Join-Path $out 'AppIcon-Tinted.png'))
Write-Output "Wrote the app icons to $out"

$tv = Join-Path $root 'ios\TabsLiteTV\Assets.xcassets\AppIcon.brandassets'
$clear = [System.Drawing.Color]::Transparent
$black = [System.Drawing.Color]::Black
foreach ($icon in @(@('App Icon - App Store', 1280, 768, 1), @('App Icon', 400, 240, 1), @('App Icon', 400, 240, 2))) {
    $name, $width, $height, $scale = $icon
    $front = Join-Path $tv "$name.imagestack\Front.imagestacklayer\Content.imageset\Front@${scale}x.png"
    $back = Join-Path $tv "$name.imagestack\Back.imagestacklayer\Content.imageset\Back@${scale}x.png"
    [IconRenderer]::Render($pathData, $translateX, $translateY, $clear, $black, $fill, $width * $scale, $height * $scale, $front)
    [IconRenderer]::Render($pathData, $translateX, $translateY, $yellow, $yellow, $fill, $width * $scale, $height * $scale, $back)
}
foreach ($shelf in @(@('Top Shelf Image Wide', 2320), @('Top Shelf Image', 1920))) {
    foreach ($scale in 1, 2) {
        $file = Join-Path $tv "$($shelf[0]).imageset\Shelf@${scale}x.png"
        [IconRenderer]::Render($pathData, $translateX, $translateY, $yellow, $black, 0.6, $shelf[1] * $scale, 720 * $scale, $file)
    }
}
Write-Output "Wrote the Apple TV icons to $tv"
