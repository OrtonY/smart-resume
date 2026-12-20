$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Drawing
$pageCount=[int](Get-Content backend/target/native-print-count.txt)
$paperFiles=@(for ($i=1; $i -le $pageCount; $i++) {Get-Item "backend/target/native-print-$i.png"})
if (-not $paperFiles.Count) { throw 'Run print_file.py first' }
$job=New-Object Drawing.Printing.PrintDocument
try {
    $job.PrinterSettings.PrinterName='Microsoft Print to PDF'
    if (-not $job.PrinterSettings.IsValid) { throw 'Microsoft Print to PDF is unavailable' }
    $job.PrinterSettings.PrintToFile=$true
    $job.PrinterSettings.PrintFileName=Join-Path $PSScriptRoot 'modules/windows-print.pdf'
    $job.PrintController=New-Object Drawing.Printing.StandardPrintController
    $a4=$job.PrinterSettings.PaperSizes | Where-Object Kind -eq 'A4' | Select-Object -First 1
    if (-not $a4) { throw 'Printer does not advertise A4' }
    $job.DefaultPageSettings.PaperSize=$a4
    $job.DefaultPageSettings.Margins=New-Object Drawing.Printing.Margins(0,0,0,0)
    $script:pageIndex=0
    $job.add_PrintPage({
        param($sender,$e)
        $img=[Drawing.Image]::FromFile($paperFiles[$script:pageIndex].FullName)
        try {
            $e.Graphics.TranslateTransform(-$e.PageSettings.HardMarginX,-$e.PageSettings.HardMarginY)
            $e.Graphics.DrawImage($img,$e.PageBounds)
        } finally { $img.Dispose() }
        $script:pageIndex++
        $e.HasMorePages=$script:pageIndex -lt $paperFiles.Count
    })
    $job.Print()
} finally { $job.Dispose() }
Get-Item (Join-Path $PSScriptRoot 'modules/windows-print.pdf') | Select-Object Name,Length
